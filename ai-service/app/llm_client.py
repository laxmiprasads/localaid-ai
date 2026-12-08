import json
import logging
from typing import TypeVar
from google import genai
from google.genai import types
from pydantic import BaseModel
from app.config import get_settings

logger = logging.getLogger(__name__)

T = TypeVar("T", bound=BaseModel)


class GeminiJsonClient:
    """Thin, timeout-safe wrapper around Google Gemini structured JSON outputs."""

    def is_configured(self) -> bool:
        key = get_settings().gemini_api_key.strip()
        return bool(key and key != "your_gemini_api_key_here")

    def generate_structured(
        self,
        system_instruction: str,
        prompt: str,
        response_model: type[T],
    ) -> T | None:
        if not self.is_configured():
            return None

        settings = get_settings()
        try:
            client = genai.Client(
                api_key=settings.gemini_api_key.strip(),
                http_options=types.HttpOptions(timeout=int(settings.llm_timeout_seconds * 1000)),
            )
            response = client.models.generate_content(
                model=settings.gemini_model,
                contents=prompt,
                config=types.GenerateContentConfig(
                    system_instruction=system_instruction,
                    response_mime_type="application/json",
                    response_schema=response_model,
                    temperature=0.1,
                ),
            )
            if not response.text:
                return None
            payload = json.loads(response.text)
            return response_model.model_validate(payload)
        except Exception as exc:
            logger.warning("Gemini structured call failed, falling back to deterministic logic: %s", exc)
            return None
