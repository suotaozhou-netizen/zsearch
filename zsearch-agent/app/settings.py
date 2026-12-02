from functools import lru_cache
from pathlib import Path
from typing import Literal

from pydantic import SecretStr, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

BASE_DIR = Path(__file__).resolve().parent.parent


class Settings(BaseSettings):
    app_name: str = "zsearch-agent"
    env: Literal["dev", "test", "prod"] = "dev"
    log_level: str = "INFO"

    host: str = "127.0.0.1"
    port: int = 8889

    llm_provider: Literal["fake", "openai"] = "fake"
    llm_base_url: str = "https://api.deepseek.com"
    llm_api_key: SecretStr = SecretStr("")
    llm_model: str = "deepseek-flash"
    llm_model_thinking: str = ""
    llm_timeout_seconds: float = 120.0
    llm_max_retries: int = 2

    internal_token: str = ""

    concurrency: int = 2

    db_host: str = "localhost"
    db_port: int = 3306
    db_name: str = ""
    db_user: str = ""
    db_password: SecretStr = SecretStr("")
    db_charset: str = "utf8mb4"

    @model_validator(mode="after")
    def validate_prod_requirements(self) -> "Settings":
        if self.env != "prod":
            return self
        if self.llm_provider == "fake":
            raise ValueError("prod 环境不允许 ZSA_LLM_PROVIDER=fake")
        missing = [
            name
            for name, value in (
                ("ZSA_DB_HOST", self.db_host),
                ("ZSA_DB_NAME", self.db_name),
                ("ZSA_DB_USER", self.db_user),
                ("ZSA_DB_PASSWORD", self.db_password.get_secret_value()),
            )
            if not value or not str(value).strip()
        ]
        if self.llm_provider == "openai" and not self.llm_api_key.get_secret_value():
            missing.append("ZSA_LLM_API_KEY")
        if missing:
            raise ValueError("prod 环境缺少必填配置: " + ", ".join(missing))
        return self

    model_config = SettingsConfigDict(
        env_file=BASE_DIR / ".env",
        env_prefix="ZSA_",
        env_file_encoding="utf-8",
        extra="ignore",
    )


@lru_cache
def get_settings() -> Settings:
    return Settings()
