import asyncio
import json
from pathlib import Path

from app.contracts.simple_report_request import ArticleInput, SimpleReportRequest
from app.llm.fake import FakeLlmClient
from app.simple_report import build_simple_report

FIXTURE = Path(__file__).parent / "fixtures" / "simple_report_request.sample.json"


def test_build_simple_report_with_fake_llm() -> None:
    payload = SimpleReportRequest.model_validate(json.loads(FIXTURE.read_text(encoding="utf-8")))
    document = asyncio.run(build_simple_report(payload, FakeLlmClient()))

    assert document.title == "某小区电梯故障引发居民投诉"
    assert document.template_id == "article-simple-report/v1"
    assert [section.id for section in document.sections] == ["simple_report"]
    assert "## 一、基本信息" in document.plain_text
    assert "发布平台：微博" in document.plain_text
    assert "## 四、舆情研判" in document.plain_text
    assert "信息来源" not in document.plain_text
    assert "信息形式" not in document.plain_text
    assert "互动总量" not in document.plain_text
    assert document.usage.input_tokens > 0
    assert document.usage.output_tokens > 0


def test_source_overrides_site_mapping() -> None:
    payload = SimpleReportRequest(
        data=[ArticleInput(title="标题", text="正文", site_id="1", source="某地论坛")]
    )
    document = asyncio.run(build_simple_report(payload, FakeLlmClient()))

    assert "发布平台：某地论坛" in document.plain_text


def test_missing_fields_render_as_unspecified() -> None:
    payload = SimpleReportRequest(data=[ArticleInput(title="仅有标题")])
    document = asyncio.run(build_simple_report(payload, FakeLlmClient()))

    assert "发布平台：未提供" in document.plain_text
    assert "- 转发：未提供" in document.plain_text


def test_empty_data_still_generates_report() -> None:
    payload = SimpleReportRequest()
    document = asyncio.run(build_simple_report(payload, FakeLlmClient()))

    assert document.title == "未提供舆情简报"
    assert "发布平台：未提供" in document.plain_text
    assert "## 三、传播情况" in document.plain_text


def test_only_first_data_item_is_used() -> None:
    payload = SimpleReportRequest(
        data=[ArticleInput(title="第一条", text="正文一"), ArticleInput(title="第二条")]
    )
    document = asyncio.run(build_simple_report(payload, FakeLlmClient()))

    assert document.title == "第一条"
