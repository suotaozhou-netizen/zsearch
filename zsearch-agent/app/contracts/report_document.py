from typing import Literal

from pydantic import Field

from app.contracts.evidence_pack import ContractModel


class Citation(ContractModel):
    n: int
    evidence_id: str
    url: str = ""


class SectionOutput(ContractModel):
    id: str
    heading: str = ""
    markdown: str = ""
    citations: list[Citation] = Field(default_factory=list)


class Usage(ContractModel):
    input_tokens: int = 0
    output_tokens: int = 0
    cost: float = 0.0


class ReportDocument(ContractModel):
    schema_version: Literal["report-document/v1"] = "report-document/v1"
    template_id: str = ""
    title: str = ""
    sections: list[SectionOutput] = Field(default_factory=list)
    plain_text: str = ""
    html: str | None = None
    warnings: list[str] = Field(default_factory=list)
    usage: Usage = Field(default_factory=Usage)
