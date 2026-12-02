import asyncio

from langchain_core.messages import HumanMessage, SystemMessage
from langchain_openai import ChatOpenAI

from app.contracts.report_document import Usage
from app.llm.base import LlmResult
from app.settings import Settings


class OpenAiCompatibleClient:
    def __init__(self, settings: Settings):
        self._settings = settings
        common = dict(
            api_key=settings.llm_api_key.get_secret_value(),
            base_url=settings.llm_base_url or None,
            timeout=settings.llm_timeout_seconds,
            max_retries=0,
            temperature=0.2,
        )
        self._default = ChatOpenAI(
            model=settings.llm_model,
            extra_body={"thinking": {"type": "disabled"}},
            **common,
        )
        self._thinking = ChatOpenAI(
            model=settings.llm_model_thinking or settings.llm_model,
            extra_body={"thinking": {"type": "enabled"}},
            **common,
        )

    @staticmethod
    def _usage(response) -> Usage:
        meta = response.usage_metadata or {}
        return Usage(
            input_tokens=int(meta.get("input_tokens", 0)),
            output_tokens=int(meta.get("output_tokens", 0)),
        )

    async def _invoke(self, llm, section_id: str, messages, parse) -> LlmResult:
        last_error: Exception | None = None
        attempts = self._settings.llm_max_retries + 1
        for attempt in range(1, attempts + 1):
            try:
                response = await llm.ainvoke(messages)
                return parse(response)
            except Exception as exc:  # noqa: BLE001 - retried below
                last_error = exc
                if attempt == attempts:
                    break
                await asyncio.sleep(0.5 * 2 ** (attempt - 1))
        raise RuntimeError(f"LLM call failed for section {section_id}") from last_error

    async def generate_text(
        self,
        *,
        section_id: str,
        system: str,
        user: str,
        thinking: bool = False,
    ) -> LlmResult:
        llm = self._thinking if thinking else self._default
        messages = [SystemMessage(content=system), HumanMessage(content=user)]

        def parse(response) -> LlmResult:
            return LlmResult(
                payload={"text": str(response.content).strip()},
                usage=self._usage(response),
            )

        return await self._invoke(llm, section_id, messages, parse)
