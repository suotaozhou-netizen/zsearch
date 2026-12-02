from dataclasses import dataclass, field
from typing import Protocol

from app.contracts.report_document import Usage


@dataclass
class LlmResult:
    payload: dict
    usage: Usage = field(default_factory=Usage)


class LlmClient(Protocol):
    async def generate_text(
        self,
        *,
        section_id: str,
        system: str,
        user: str,
        thinking: bool = False,
    ) -> LlmResult: ...
