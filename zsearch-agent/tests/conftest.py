
import os
from datetime import datetime

import pytest

os.environ["ZSA_ENV"] = "test"
os.environ["ZSA_LLM_PROVIDER"] = "fake"
os.environ.pop("ZSA_INTERNAL_TOKEN", None)

from app.db import TaskRecord, TaskSummary  # noqa: E402


class InMemoryTaskRepository:
    def __init__(self) -> None:
        self.tasks: dict[str, TaskRecord] = {}
        self.expired_removed = 0

    async def create_task(self, task_id, report_type, request_payload):
        existing = self.tasks.get(task_id)
        if existing:
            return existing, False
        record = TaskRecord(
            task_id=task_id,
            report_type=report_type,
            status=0,
            request_payload=request_payload,
        )
        self.tasks[task_id] = record
        return record, True

    async def get_task(self, task_id):
        return self.tasks.get(task_id)

    async def claim_task(self, task_id):
        record = self.tasks.get(task_id)
        if record is None or record.status != 0:
            return False
        record.status = 1
        return True

    async def complete_task(self, task_id, result_document):
        record = self.tasks.get(task_id)
        if record is None or record.status != 1:
            return
        record.status = 2
        record.result_document = result_document

    async def fail_task(self, task_id, error_msg):
        record = self.tasks.get(task_id)
        if record is None or record.status not in (0, 1):
            return
        record.status = 3
        record.error_msg = error_msg

    async def list_tasks(self, status=None, limit=50):
        rows = [
            record
            for record in self.tasks.values()
            if status is None or record.status == status
        ]
        now = datetime.now()
        return [
            TaskSummary(
                task_id=record.task_id,
                report_type=record.report_type,
                status=record.status,
                error_msg=record.error_msg,
                create_time=now,
                update_time=now,
            )
            for record in rows[:limit]
        ]

    async def cancel_task(self, task_id):
        record = self.tasks.get(task_id)
        if record is None or record.status not in (0, 1):
            return False
        record.status = 4
        return True

    async def cleanup_expired(self, limit=500):
        removed = self.expired_removed
        self.expired_removed = 0
        return removed

    async def list_pending(self, limit=100):
        return [key for key, value in self.tasks.items() if value.status == 0][:limit]


@pytest.fixture
def repo() -> InMemoryTaskRepository:
    return InMemoryTaskRepository()
