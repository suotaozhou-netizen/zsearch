from pydantic import Field

from app.contracts.evidence_pack import ContractModel
from app.contracts.report_type import ReportType, ReportTypeInput


class ArticleInput(ContractModel):
    title: str | None = None
    text: str | None = None
    name: str | None = None
    url: str | None = None
    source: str | None = None
    site_id: str | None = None
    created_at: str | None = None
    ocr: str | None = None
    asr: str | None = None
    repost_count: int | None = None
    comment_count: int | None = None
    like_count: int | None = None
    collect_count: int | None = None
    follower_count: int | None = None


class SimpleReportRequest(ContractModel):
    """Report-level options live at the root; article payload arrives as `data` list."""

    job_id: str = ""
    report_type: ReportTypeInput = ReportType.SIMPLE_REPORT
    data: list[ArticleInput] = Field(default_factory=list)
