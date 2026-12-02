import json

from app.contracts.report_document import Usage
from app.llm.base import LlmResult


def _text(value) -> str:
    text = str(value).strip() if value is not None else ""
    return text or "未提供"


def _count(value, unit: str = "") -> str:
    if value is None:
        return "未提供"
    return f"{value} {unit}".strip()


def _overview(data: dict) -> str:
    for key in ("text", "ocr", "asr"):
        text = _text(data.get(key))
        if text != "未提供":
            return f"{text[:120]}…" if len(text) > 120 else text
    return "未提供"


class FakeLlmClient:
    """Deterministic offline client: no network, useful for dev and tests."""

    async def generate_text(
        self,
        *,
        section_id: str,
        system: str,
        user: str,
        thinking: bool = False,
    ) -> LlmResult:
        data = json.loads(user)
        content = "\n".join(
            [
                "## 一、基本信息",
                f"- 发布平台：{_text(data.get('source'))}",
                f"- 发布账号：{_text(data.get('name'))}",
                f"- 发布时间：{_text(data.get('createdAt'))}",
                f"- 原文链接：{_text(data.get('url'))}",
                "",
                "## 二、内容概要",
                _overview(data),
                "",
                "## 三、传播情况",
                "（以下为数据采集时的快照）",
                f"- 转发：{_count(data.get('repostCount'), '次')}",
                f"- 评论：{_count(data.get('commentCount'), '条')}",
                f"- 点赞：{_count(data.get('likeCount'), '次')}",
                f"- 收藏：{_count(data.get('collectCount'), '次')}",
                f"- 账号粉丝：{_count(data.get('followerCount'))}",
                "",
                "## 四、舆情研判",
                "- 综合研判：该信息已获得一定关注，建议结合原文内容进一步核实相关情况。",
                "- 关注建议：持续关注该账号后续发布及评论区反馈。",
            ]
        )
        return LlmResult(
            payload={"text": content},
            usage=Usage(
                input_tokens=len(system + user) // 4,
                output_tokens=len(content) // 4,
                cost=0.0,
            ),
        )
