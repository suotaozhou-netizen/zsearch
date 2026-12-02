import asyncio
import json
import time
from pathlib import Path

from fastapi.testclient import TestClient

from app.llm.base import LlmResult
from app.llm.fake import FakeLlmClient
from app.main import create_app

FIXTURE = Path(__file__).parent / "fixtures" / "simple_report_request.sample.json"


class SlowFakeLlmClient(FakeLlmClient):
    def __init__(self, delay: float = 0.3) -> None:
        self.delay = delay

    async def generate_text(self, **kwargs) -> LlmResult:
        await asyncio.sleep(self.delay)
        return await super().generate_text(**kwargs)


def _payload() -> dict:
    return json.loads(FIXTURE.read_text(encoding="utf-8"))


def _wait(client: TestClient, task_id: str) -> dict:
    for _ in range(100):
        body = client.get(f"/v1/reports/{task_id}").json()
        if body["status"] in ("SUCCEEDED", "FAILED"):
            return body
        time.sleep(0.02)
    raise AssertionError("task did not finish in time")


def test_submit_and_poll(repo) -> None:
    app = create_app(repo=repo, llm=FakeLlmClient())

    with TestClient(app) as client:
        response = client.post("/v1/reports", json=_payload())
        assert response.status_code == 202
        body = response.json()
        assert body["created"] is True
        assert body["taskId"] == "job-article-001"
        assert body["reportType"] == "简报"

        result = _wait(client, body["taskId"])

    assert result["status"] == "SUCCEEDED"
    assert result["document"]["title"] == "某小区电梯故障引发居民投诉"
    assert "## 一、基本信息" in result["document"]["plainText"]


def test_idempotent_submit(repo) -> None:
    app = create_app(repo=repo, llm=FakeLlmClient())

    with TestClient(app) as client:
        first = client.post("/v1/reports", json=_payload()).json()
        second = client.post("/v1/reports", json=_payload()).json()

    assert first["taskId"] == second["taskId"]
    assert second["created"] is False


def test_flash_report_not_supported(repo) -> None:
    payload = _payload()
    payload["reportType"] = "快报"
    app = create_app(repo=repo, llm=FakeLlmClient())

    with TestClient(app) as client:
        response = client.post("/v1/reports", json=payload)

    assert response.status_code == 400


def test_unknown_task_returns_404(repo) -> None:
    app = create_app(repo=repo, llm=FakeLlmClient())

    with TestClient(app) as client:
        assert client.get("/v1/reports/missing").status_code == 404


def test_list_reports_filters_by_status(repo) -> None:
    app = create_app(repo=repo, llm=SlowFakeLlmClient(delay=1.0))

    with TestClient(app) as client:
        client.post("/v1/reports", json=_payload())
        running = client.get("/v1/reports", params={"status": "RUNNING"}).json()
        for _ in range(100):
            if running["items"]:
                break
            time.sleep(0.02)
            running = client.get("/v1/reports", params={"status": "RUNNING"}).json()
        assert [item["taskId"] for item in running["items"]] == ["job-article-001"]

        empty = client.get("/v1/reports", params={"status": "SUCCEEDED"}).json()
        assert empty["items"] == []

        bad = client.get("/v1/reports", params={"status": "DONE"})
        assert bad.status_code == 400


def test_cancel_running_task(repo) -> None:
    app = create_app(repo=repo, llm=SlowFakeLlmClient(delay=1.0))

    with TestClient(app) as client:
        client.post("/v1/reports", json=_payload())
        response = client.post("/v1/reports/job-article-001/cancel")
        assert response.status_code == 200
        assert response.json()["status"] == "CANCELED"

        time.sleep(0.6)
        polled = client.get("/v1/reports/job-article-001").json()
        assert polled["status"] == "CANCELED"
        assert "document" not in polled

        again = client.post("/v1/reports/job-article-001/cancel")
        assert again.status_code == 409


def test_cancel_unknown_task_returns_404(repo) -> None:
    app = create_app(repo=repo, llm=FakeLlmClient())

    with TestClient(app) as client:
        assert client.post("/v1/reports/missing/cancel").status_code == 404
