from typing import Literal

from pydantic import BaseModel, ConfigDict, Field
from pydantic.alias_generators import to_camel

from app.contracts.report_type import ReportTypeInput


class ContractModel(BaseModel):
    model_config = ConfigDict(
        alias_generator=to_camel,
        populate_by_name=True,
        extra="ignore",
    )


class TimeWindow(ContractModel):
    start: str = ""
    end: str = ""


class Subject(ContractModel):
    monitor_setting_id: int | None = None
    name: str = ""
    keywords: str = ""
    exclude_keywords: str = ""


class Statistics(ContractModel):
    total: int = 0
    site_counts: dict[str, int] = Field(default_factory=dict)
    emotion_counts: dict[str, int] = Field(default_factory=dict)
    interaction_sum: int = 0
    top_authors: list[dict] = Field(default_factory=list)


class Timeline(ContractModel):
    bucket: str = "hour"
    series: dict[str, dict[str, int]] = Field(default_factory=dict)


class EvidenceMetrics(ContractModel):
    repost: int = 0
    comment: int = 0
    like: int = 0
    interaction: int = 0


class EvidenceItem(ContractModel):
    evidence_id: str
    kind: Literal["media", "netizen", "bigV"] = "media"
    title: str = ""
    author: str = ""
    site_id: str = ""
    published_at: str = ""
    url: str = ""
    text: str = ""
    metrics: EvidenceMetrics = Field(default_factory=EvidenceMetrics)


class HotTopic(ContractModel):
    platform: str = ""
    title: str = ""
    rank: int | None = None
    heat: int | None = None
    url: str = ""


class History(ContractModel):
    previous_document: dict | None = None
    previous_claims: list[str] = Field(default_factory=list)


class Constraints(ContractModel):
    max_evidence: int = 120
    max_chars: int = 400_000


class EvidencePack(ContractModel):
    schema_version: Literal["evidence-pack/v1"] = "evidence-pack/v1"
    job_id: str = ""
    report_type: ReportTypeInput
    template_id: str = ""
    time_window: TimeWindow = Field(default_factory=TimeWindow)
    subject: Subject = Field(default_factory=Subject)
    statistics: Statistics = Field(default_factory=Statistics)
    timeline: Timeline = Field(default_factory=Timeline)
    evidence: list[EvidenceItem] = Field(default_factory=list)
    hot_topics: list[HotTopic] = Field(default_factory=list)
    history: History = Field(default_factory=History)
    constraints: Constraints = Field(default_factory=Constraints)
