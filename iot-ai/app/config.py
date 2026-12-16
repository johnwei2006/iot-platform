"""应用配置：全部来自环境变量，留空的字符串项按未配置处理。

环境变量前缀为 AI_；数据库连接复用部署已有的 MYSQL_* 变量，避免重复保存密码。
"""
from __future__ import annotations

from functools import lru_cache

from pydantic import Field, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_prefix="AI_", extra="ignore")

    # ---------- 服务 ----------
    port: int = 9010
    auth_base_url: str = "http://127.0.0.1:9003"
    platform_base_url: str = "http://127.0.0.1:9002"
    admin_base_url: str = "http://127.0.0.1:9001"
    http_timeout_seconds: float = 20.0
    auth_cache_seconds: int = 30

    # ---------- 大模型（OpenAI 兼容） ----------
    llm_base_url: str | None = None
    llm_api_key: str | None = None
    llm_model: str | None = None
    embedding_model: str | None = None

    # ---------- 语音识别（OpenAI 兼容 input_audio；默认继承 LLM 配置） ----------
    asr_base_url: str | None = None
    asr_api_key: str | None = None
    asr_model: str | None = None

    # ---------- 向量库 Milvus ----------
    milvus_uri: str | None = None
    milvus_token: str | None = None
    milvus_collection: str = "iot_km_chunk"
    milvus_dim: int = 1024

    # ---------- 知识库 / 智能体 ----------
    upload_max_mb: int = 20
    km_chunk_chars: int = 800
    km_chunk_overlap: int = 120
    km_top_k: int = 5
    agent_max_steps: int = 6
    control_pending_seconds: int = 600

    # ---------- 数据库：沿用部署环境里的 MYSQL_* ----------
    mysql_host: str | None = Field(default=None, validation_alias="MYSQL_HOST")
    mysql_port: int = Field(default=3306, validation_alias="MYSQL_PORT")
    mysql_db: str | None = Field(default=None, validation_alias="MYSQL_DB")
    mysql_user: str | None = Field(default=None, validation_alias="MYSQL_USER")
    mysql_password: str = Field(default="", validation_alias="MYSQL_PASSWORD")

    @model_validator(mode="before")
    @classmethod
    def _blank_means_unset(cls, values: object) -> object:
        """systemd EnvironmentFile 里写 KEY= 会得到空串；空串一律当作未配置，保留默认值。"""
        if isinstance(values, dict):
            return {k: (None if isinstance(v, str) and not v.strip() else v) for k, v in values.items()}
        return values

    @property
    def mysql_url(self) -> str | None:
        if not (self.mysql_host and self.mysql_db and self.mysql_user):
            return None
        from urllib.parse import quote_plus

        return (
            f"mysql+pymysql://{quote_plus(self.mysql_user)}:{quote_plus(self.mysql_password)}"
            f"@{self.mysql_host}:{self.mysql_port}/{self.mysql_db}?charset=utf8mb4"
        )

    @property
    def llm_ready(self) -> bool:
        return bool(self.llm_base_url and self.llm_model)

    @property
    def asr_ready(self) -> bool:
        """未显式配置 ASR 时继承 LLM 的 base_url / key；模型缺省 qwen3-asr-flash。"""
        base = self.asr_base_url or self.llm_base_url
        return bool(base and (self.asr_model or "qwen3-asr-flash"))

    @property
    def km_ready(self) -> bool:
        return bool(self.llm_ready and self.embedding_model and self.milvus_uri and self.mysql_url)


@lru_cache
def get_settings() -> Settings:
    return Settings()
