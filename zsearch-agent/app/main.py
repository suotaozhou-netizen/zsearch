import asyncio
import json
import logging
import uuid
from contextlib import asynccontextmanager

from fastapi import Depends, FastAPI, Header, HTTPException, Request

from app.contracts.simple_report_request import SimpleReportRequest
from app.contracts.report_type import ReportType
from app.db import (
    STATUS_NAMES,
    MySQLTaskRepository,
    TaskRecord,
    TaskSummary,
)
from app.llm import create_llm_client
from app.settings import get_settings
from app.simple_report import build_simple_report

settings = get_settings()
logging.basicConfig(
    level=settings.log_level.upper(),
    format="%(asctime)s %(levelname)s %(name)s %(message)s",
)
logger = logging.getLogger(__name__)

STATUS_CODES = {name: code for code, name in STATUS_NAMES.items()}
CLEANUP_INTERVAL_SECONDS = 3600
KNOWN_ROOT_KEYS = {"jobId", "job_id", "reportType", "report_type", "data"}


def _task_view(record: TaskRecord) -> dict:
    view = {
        "taskId": record.task_id,
        "reportType": record.report_type,
        "status": STATUS_NAMES.get(record.status, str(record.status)),
    }
    if record.status == 2 and record.result_document:
        view["document"] = json.loads(record.result_document)
    if record.status == 3:
        view["error"] = record.error_msg
    return view


def _summary_view(summary: TaskSummary) -> dict:
    return {
        "taskId": summary.task_id,
        "reportType": summary.report_type,
        "status": STATUS_NAMES.get(summary.status, str(summary.status)),
        "error": summary.error_msg,
        "createTime": summary.create_time.isoformat(sep=" ") if summary.create_time else None,
        "updateTime": summary.update_time.isoformat(sep=" ") if summary.update_time else None,
    }


async def _cleanup_loop(repo) -> None:
    while True:
        try:
            removed = await repo.cleanup_expired()
            if removed:
                logger.info("cleaned up %s expired tasks", removed)
        except Exception:  # noqa: BLE001 - cleanup must never kill the loop
            logger.exception("expired task cleanup failed")
        await asyncio.sleep(CLEANUP_INTERVAL_SECONDS)


async def _run_task(repo, llm, semaphore, task_id: str) -> None:
    async with semaphore:
        if not await repo.claim_task(task_id):
            return
        record = await repo.get_task(task_id)
        if record is None:
            return
        try:
            payload = SimpleReportRequest.model_validate_json(record.request_payload)
            document = await build_simple_report(payload, llm)
            await repo.complete_task(task_id, document.model_dump_json(by_alias=True))
        except Exception as exc:  # noqa: BLE001 - failure is persisted
            logger.exception("task %s failed", task_id)
            await repo.fail_task(task_id, str(exc) or exc.__class__.__name__)


def _schedule(app: FastAPI, task_id: str) -> None:
    task = asyncio.create_task(
        _run_task(app.state.repo, app.state.llm, app.state.semaphore, task_id)
    )
    app.state.running.add(task)
    task.add_done_callback(app.state.running.discard)


def create_app(repo=None, llm=None) -> FastAPI:
    if not settings.internal_token:
        logger.warning("ZSA_INTERNAL_TOKEN 未配置，内部接口无鉴权；请确保仅监听 127.0.0.1")

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        app.state.repo = repo or MySQLTaskRepository(settings)
        app.state.llm = llm or create_llm_client(settings)
        app.state.semaphore = asyncio.Semaphore(max(1, settings.concurrency))
        app.state.running = set()
        if repo is None:
            await app.state.repo.requeue_stale()
            for task_id in await app.state.repo.list_pending():
                _schedule(app, task_id)
        cleaner = asyncio.create_task(_cleanup_loop(app.state.repo))
        try:
            yield
        finally:
            cleaner.cancel()

    app = FastAPI(title=settings.app_name, version="0.2.0", lifespan=lifespan)

    async def verify_internal_token(
        x_internal_token: str | None = Header(default=None),
    ) -> None:
        if settings.internal_token and x_internal_token != settings.internal_token:
            raise HTTPException(status_code=401, detail="invalid internal token")

    @app.get("/healthz")
    async def healthz() -> dict:
        return {"status": "ok"}

    @app.post(
        "/v1/reports",
        status_code=202,
        dependencies=[Depends(verify_internal_token)],
    )
    async def submit_report(payload: SimpleReportRequest, request: Request) -> dict:
        raw = await request.json()
        if isinstance(raw, dict):
            unknown = sorted(set(raw) - KNOWN_ROOT_KEYS)
            logger.info("submit keys=%s", sorted(raw.keys()))
            if unknown:
                logger.warning("unknown request keys ignored: %s", unknown)
        if payload.report_type != ReportType.SIMPLE_REPORT:
            raise HTTPException(status_code=400, detail="only 简报 is supported")
        if not any(
            (getattr(payload.data[0], field) or "").strip() if payload.data else ""
            for field in ("title", "text", "ocr", "asr")
        ):
            logger.warning("submitted data has no title/text/ocr/asr content")
        task_id = payload.job_id.strip() or str(uuid.uuid4())
        record, created = await request.app.state.repo.create_task(
            task_id,
            payload.report_type.value,
            payload.model_dump_json(by_alias=True),
        )
        if created:
            _schedule(request.app, record.task_id)
        return {**_task_view(record), "created": created}

    @app.get(
        "/v1/reports",
        dependencies=[Depends(verify_internal_token)],
    )
    async def list_reports(
        request: Request,
        status: str | None = None,
        limit: int = 50,
    ) -> dict:
        if status is not None and status not in STATUS_CODES:
            raise HTTPException(
                status_code=400,
                detail=f"invalid status, expected one of {list(STATUS_CODES)}",
            )
        code = STATUS_CODES[status] if status is not None else None
        summaries = await request.app.state.repo.list_tasks(
            status=code, limit=max(1, min(limit, 200))
        )
        return {"items": [_summary_view(item) for item in summaries]}

    @app.get(
        "/v1/reports/{task_id}",
        dependencies=[Depends(verify_internal_token)],
    )
    async def get_report(task_id: str, request: Request) -> dict:
        record = await request.app.state.repo.get_task(task_id)
        if record is None:
            raise HTTPException(status_code=404, detail="task not found")
        return _task_view(record)

    @app.post(
        "/v1/reports/{task_id}/cancel",
        dependencies=[Depends(verify_internal_token)],
    )
    async def cancel_report(task_id: str, request: Request) -> dict:
        repo = request.app.state.repo
        if await repo.cancel_task(task_id):
            record = await repo.get_task(task_id)
            return _task_view(record)
        record = await repo.get_task(task_id)
        if record is None:
            raise HTTPException(status_code=404, detail="task not found")
        raise HTTPException(
            status_code=409,
            detail=f"task is already {STATUS_NAMES.get(record.status, record.status)}",
        )

    return app


app = create_app()


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(app, host=settings.host, port=settings.port)
