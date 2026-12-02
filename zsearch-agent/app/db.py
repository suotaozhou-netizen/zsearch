import asyncio
from dataclasses import dataclass
from datetime import datetime

import pymysql
from pymysql.cursors import DictCursor

from app.settings import Settings

STATUS_NAMES = {0: "PENDING", 1: "RUNNING", 2: "SUCCEEDED", 3: "FAILED", 4: "CANCELED"}

_SELECT = (
    "SELECT task_id, report_type, status, request_payload, result_document, error_msg "
    "FROM ai_report_task"
)


@dataclass
class TaskRecord:
    task_id: str
    report_type: str
    status: int
    request_payload: str
    result_document: str | None = None
    error_msg: str | None = None


@dataclass
class TaskSummary:
    task_id: str
    report_type: str
    status: int
    error_msg: str | None
    create_time: datetime | None
    update_time: datetime | None


def _to_record(row: dict) -> TaskRecord:
    return TaskRecord(
        task_id=row["task_id"],
        report_type=row["report_type"],
        status=int(row["status"]),
        request_payload=row["request_payload"] or "",
        result_document=row["result_document"],
        error_msg=row["error_msg"],
    )


class MySQLTaskRepository:
    def __init__(self, settings: Settings):
        self._settings = settings

    def _connect(self):
        return pymysql.connect(
            host=self._settings.db_host,
            port=self._settings.db_port,
            user=self._settings.db_user,
            password=self._settings.db_password.get_secret_value(),
            database=self._settings.db_name,
            charset=self._settings.db_charset,
            cursorclass=DictCursor,
            autocommit=True,
            connect_timeout=5,
        )

    async def _run(self, func, *args):
        return await asyncio.to_thread(func, *args)

    async def create_task(
        self, task_id: str, report_type: str, request_payload: str
    ) -> tuple[TaskRecord, bool]:
        return await self._run(self._create_task, task_id, report_type, request_payload)

    def _create_task(self, task_id, report_type, request_payload):
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                cur.execute(f"{_SELECT} WHERE task_id=%s", (task_id,))
                row = cur.fetchone()
                if row:
                    return _to_record(row), False

                created = True
                try:
                    cur.execute(
                        "INSERT INTO ai_report_task "
                        "(task_id, report_type, status, request_payload, "
                        " create_time, update_time, expire_time) "
                        "VALUES (%s, %s, 0, %s, NOW(), NOW(), "
                        "        DATE_ADD(NOW(), INTERVAL 24 HOUR))",
                        (task_id, report_type, request_payload),
                    )
                except pymysql.err.IntegrityError:
                    created = False

                cur.execute(f"{_SELECT} WHERE task_id=%s", (task_id,))
                return _to_record(cur.fetchone()), created
        finally:
            conn.close()

    async def get_task(self, task_id: str) -> TaskRecord | None:
        return await self._run(self._get_task, task_id)

    def _get_task(self, task_id):
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                cur.execute(f"{_SELECT} WHERE task_id=%s", (task_id,))
                row = cur.fetchone()
                return _to_record(row) if row else None
        finally:
            conn.close()

    async def claim_task(self, task_id: str) -> bool:
        return await self._run(self._claim_task, task_id)

    def _claim_task(self, task_id):
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                cur.execute(
                    "UPDATE ai_report_task SET status=1, update_time=NOW() "
                    "WHERE task_id=%s AND status=0",
                    (task_id,),
                )
                return cur.rowcount == 1
        finally:
            conn.close()

    async def complete_task(self, task_id: str, result_document: str) -> None:
        await self._run(self._complete_task, task_id, result_document)

    def _complete_task(self, task_id, result_document):
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                cur.execute(
                    "UPDATE ai_report_task "
                    "SET status=2, result_document=%s, update_time=NOW(), "
                    "    expire_time=DATE_ADD(NOW(), INTERVAL 2 HOUR) "
                    "WHERE task_id=%s AND status=1",
                    (result_document, task_id),
                )
        finally:
            conn.close()

    async def fail_task(self, task_id: str, error_msg: str) -> None:
        await self._run(self._fail_task, task_id, error_msg)

    def _fail_task(self, task_id, error_msg):
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                cur.execute(
                    "UPDATE ai_report_task "
                    "SET status=3, error_msg=%s, update_time=NOW() "
                    "WHERE task_id=%s AND status IN (0, 1)",
                    (error_msg[:2000], task_id),
                )
        finally:
            conn.close()

    async def list_tasks(self, status: int | None = None, limit: int = 50) -> list[TaskSummary]:
        return await self._run(self._list_tasks, status, limit)

    def _list_tasks(self, status, limit):
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                sql = (
                    "SELECT task_id, report_type, status, error_msg, create_time, update_time "
                    "FROM ai_report_task"
                )
                params: list = []
                if status is not None:
                    sql += " WHERE status=%s"
                    params.append(status)
                sql += " ORDER BY create_time DESC LIMIT %s"
                params.append(limit)
                cur.execute(sql, tuple(params))
                return [
                    TaskSummary(
                        task_id=row["task_id"],
                        report_type=row["report_type"],
                        status=int(row["status"]),
                        error_msg=row["error_msg"],
                        create_time=row["create_time"],
                        update_time=row["update_time"],
                    )
                    for row in cur.fetchall()
                ]
        finally:
            conn.close()

    async def cancel_task(self, task_id: str) -> bool:
        return await self._run(self._cancel_task, task_id)

    def _cancel_task(self, task_id):
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                cur.execute(
                    "UPDATE ai_report_task SET status=4, update_time=NOW() "
                    "WHERE task_id=%s AND status IN (0, 1)",
                    (task_id,),
                )
                return cur.rowcount == 1
        finally:
            conn.close()

    async def cleanup_expired(self, limit: int = 500) -> int:
        return await self._run(self._cleanup_expired, limit)

    def _cleanup_expired(self, limit):
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                cur.execute(
                    "DELETE FROM ai_report_task "
                    "WHERE expire_time<NOW() AND status IN (2, 3, 4) LIMIT %s",
                    (limit,),
                )
                return cur.rowcount
        finally:
            conn.close()

    async def requeue_stale(self, minutes: int = 30) -> int:
        return await self._run(self._requeue_stale, minutes)

    def _requeue_stale(self, minutes):
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                cur.execute(
                    "UPDATE ai_report_task SET status=0, update_time=NOW() "
                    "WHERE status=1 AND update_time < DATE_SUB(NOW(), INTERVAL %s MINUTE)",
                    (minutes,),
                )
                return cur.rowcount
        finally:
            conn.close()

    async def list_pending(self, limit: int = 100) -> list[str]:
        return await self._run(self._list_pending, limit)

    def _list_pending(self, limit):
        conn = self._connect()
        try:
            with conn.cursor() as cur:
                cur.execute(
                    "SELECT task_id FROM ai_report_task "
                    "WHERE status=0 AND expire_time>NOW() "
                    "ORDER BY create_time LIMIT %s",
                    (limit,),
                )
                return [row["task_id"] for row in cur.fetchall()]
        finally:
            conn.close()
