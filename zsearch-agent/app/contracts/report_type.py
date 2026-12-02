from enum import Enum
from typing import Annotated, Any

from pydantic import BeforeValidator


class ReportType(str, Enum):
    SIMPLE_REPORT = "简报"
    FLASH = "快报"

    @property
    def id(self) -> int:
        return _IDS[self]

    @classmethod
    def from_id(cls, value: int) -> "ReportType":
        for member in cls:
            if member.id == value:
                return member
        raise ValueError(f"invalid reportType id: {value}, expected 1 (简报) or 2 (快报)")


_IDS = {ReportType.SIMPLE_REPORT: 1, ReportType.FLASH: 2}


def _coerce_report_type(value: Any) -> Any:
    if isinstance(value, int) and not isinstance(value, bool):
        return ReportType.from_id(value)
    return value


ReportTypeInput = Annotated[ReportType, BeforeValidator(_coerce_report_type)]
