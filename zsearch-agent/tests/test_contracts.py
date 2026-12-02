import json
from pathlib import Path

import pytest
from pydantic import ValidationError

from app.contracts.report_type import ReportType
from app.contracts.simple_report_request import SimpleReportRequest
from app.contracts.evidence_pack import EvidencePack

SIMPLE_REPORT_FIXTURE = Path(__file__).parent / "fixtures" / "simple_report_request.sample.json"
FIXTURE = Path(__file__).parent / "fixtures" / "evidence_pack.sample.json"


def test_simple_report_request_alias_roundtrip() -> None:
    payload = SimpleReportRequest.model_validate(
        json.loads(SIMPLE_REPORT_FIXTURE.read_text(encoding="utf-8"))
    )
    dumped = payload.model_dump(by_alias=True)
    assert set(dumped) == {"jobId", "reportType", "data"}
    assert dumped["jobId"] == "job-article-001"
    assert dumped["reportType"] == "简报"
    assert payload.report_type.id == 1
    assert len(dumped["data"]) == 1
    assert dumped["data"][0]["siteId"] == "4"
    assert dumped["data"][0]["source"] == "微博"
    assert dumped["data"][0]["createdAt"] == "2026-11-28 09:30:00"
    assert dumped["data"][0]["commentCount"] == 34
    assert "summary" not in dumped["data"][0]
    assert "interactionCount" not in dumped["data"][0]


def test_report_type_ids() -> None:
    assert ReportType.SIMPLE_REPORT.id == 1
    assert ReportType.FLASH.id == 2
    assert SimpleReportRequest.model_validate({"reportType": 2}).report_type is ReportType.FLASH

    with pytest.raises(ValidationError):
        SimpleReportRequest.model_validate({"reportType": 3})


def test_data_accepts_multiple_items() -> None:
    request = SimpleReportRequest.model_validate(
        {
            "reportType": 1,
            "jobId": "multi-001",
            "data": [
                {"title": "第一条", "text": "正文一", "source": "今日头条"},
                {"title": "第二条", "siteId": "5", "createdAt": "2026-11-26 22:44:58"},
            ],
        }
    )
    assert [item.title for item in request.data] == ["第一条", "第二条"]
    assert request.data[0].source == "今日头条"
    assert request.data[1].site_id == "5"


def test_data_defaults_to_empty_list() -> None:
    request = SimpleReportRequest.model_validate({"reportType": 1})
    assert request.data == []


def test_pack_alias_roundtrip() -> None:
    pack = EvidencePack.model_validate(json.loads(FIXTURE.read_text(encoding="utf-8")))
    dumped = pack.model_dump(by_alias=True)
    assert dumped["schemaVersion"] == "evidence-pack/v1"
    assert dumped["reportType"] == "简报"
    assert dumped["timeWindow"]["start"] == "2026-11-28 00:00:00"
    assert dumped["subject"]["monitorSettingId"] == 1
    assert dumped["evidence"][0]["evidenceId"] == "e1"
