import json
import logging

from app.contracts.simple_report_request import ArticleInput, SimpleReportRequest
from app.contracts.report_document import ReportDocument, SectionOutput
from app.llm.base import LlmClient

logger = logging.getLogger(__name__)

TEMPLATE_ID = "article-simple-report/v1"

SITE_NAMES = {
    "1": "抖音",
    "2": "小红书",
    "3": "哔哩哔哩",
    "4": "微博",
    "5": "今日头条",
    "6": "快手",
    "7": "贴吧",
    "8": "知乎",
}

SYSTEM_PROMPT = """你是一名资深舆情分析师。请根据用户提供的一条舆情文章数据，生成一份中文舆情简报。

【输入字段】
source（发布平台）、title（标题）、text（正文）、name（发布账号）、url（原文链接）、createdAt（发布时间）、ocr（图片文字识别内容）、asr（音视频识别内容）、repostCount（转发数）、commentCount（评论数）、likeCount（点赞数）、collectCount（收藏数）、followerCount（账号粉丝数）。以上字段均可能缺失。

【输出模板】
严格按以下 Markdown 结构输出，标题层级和顺序不得改变，不要输出代码块或额外说明：

## 一、基本信息
- 发布平台：<source>
- 发布账号：<name>
- 发布时间：<createdAt>
- 原文链接：<url>

## 二、内容概要
用 2-4 句话客观概括 text 的主要内容；ocr、asr 仅作补充。

## 三、传播情况
（以下为数据采集时的快照）
- 转发：<repostCount> 次
- 评论：<commentCount> 条
- 点赞：<likeCount> 次
- 收藏：<collectCount> 次
- 账号粉丝：<followerCount>

## 四、舆情研判
- 综合研判：结合内容与传播数据，用 2-3 句话给出客观、克制的分析。
- 关注建议：给出 1-2 条进一步核实或持续关注的建议。

【硬性约束】
1. 只使用输入数据中的事实，不得编造、推测或补充外部背景。
2. 所有数值原样使用；字段为空或为 null 时写“未提供”，不得估算。
3. 内容概要不得超出输入信息范围；ocr、asr 为空时忽略。
4. 语言正式、简洁，符合舆情通报风格；不得出现“根据输入”“作为AI”等表述。"""


def _platform_name(site_id: str | None) -> str:
    return SITE_NAMES.get(site_id or "", "未提供")


def _article_input(article: ArticleInput) -> str:
    return json.dumps(
        {
            "source": (article.source or "").strip() or _platform_name(article.site_id),
            "title": article.title,
            "text": article.text,
            "name": article.name,
            "url": article.url,
            "createdAt": article.created_at,
            "ocr": article.ocr,
            "asr": article.asr,
            "repostCount": article.repost_count,
            "commentCount": article.comment_count,
            "likeCount": article.like_count,
            "collectCount": article.collect_count,
            "followerCount": article.follower_count,
        },
        ensure_ascii=False,
    )


async def build_simple_report(payload: SimpleReportRequest, llm: LlmClient) -> ReportDocument:
    if len(payload.data) > 1:
        logger.warning(
            "简报 uses only the first of %s data items", len(payload.data)
        )
    article = payload.data[0] if payload.data else ArticleInput()
    result = await llm.generate_text(
        section_id="simple_report",
        system=SYSTEM_PROMPT,
        user=_article_input(article),
    )
    markdown = str(result.payload.get("text") or "").strip()
    if not markdown:
        raise ValueError("LLM returned empty simple report")

    title = (article.title or "").strip() or f"{_platform_name(article.site_id)}舆情简报"
    return ReportDocument(
        template_id=TEMPLATE_ID,
        title=title,
        sections=[SectionOutput(id="simple_report", heading="舆情简报", markdown=markdown)],
        plain_text=markdown,
        usage=result.usage,
    )
