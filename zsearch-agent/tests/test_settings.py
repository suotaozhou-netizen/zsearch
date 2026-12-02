import pytest
from pydantic import ValidationError

from app.settings import Settings

_DB = {
    "db_host": "db",
    "db_name": "agent",
    "db_user": "user",
    "db_password": "pwd",
}


def test_dev_allows_empty_connections() -> None:
    settings = Settings(_env_file=None, env="dev", llm_provider="fake")

    assert settings.host == "127.0.0.1"
    assert settings.port == 8889
    assert settings.db_name == ""
    assert settings.db_user == ""


def test_prod_requires_db_settings() -> None:
    with pytest.raises(ValidationError):
        Settings(env="prod", llm_provider="openai", llm_api_key="key", **{**_DB, "db_name": ""})


def test_prod_requires_llm_key_for_openai() -> None:
    with pytest.raises(ValidationError):
        Settings(env="prod", llm_provider="openai", llm_api_key="", **_DB)


def test_prod_rejects_fake_llm() -> None:
    with pytest.raises(ValidationError):
        Settings(env="prod", llm_provider="fake", **_DB)


def test_prod_accepts_complete_config() -> None:
    settings = Settings(env="prod", llm_provider="openai", llm_api_key="key", **_DB)

    assert settings.db_name == "agent"
