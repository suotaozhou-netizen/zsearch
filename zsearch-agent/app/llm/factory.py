from app.llm.base import LlmClient
from app.llm.fake import FakeLlmClient
from app.llm.openai_compat import OpenAiCompatibleClient
from app.settings import Settings


def create_llm_client(settings: Settings) -> LlmClient:
    if settings.llm_provider == "fake":
        return FakeLlmClient()
    if not settings.llm_api_key.get_secret_value():
        raise RuntimeError("ZSA_LLM_API_KEY is required when ZSA_LLM_PROVIDER=openai")
    return OpenAiCompatibleClient(settings)
