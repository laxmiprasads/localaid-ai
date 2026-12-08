import hmac
from fastapi import Header, HTTPException, status
from app.config import get_settings


def verify_internal_key(x_internal_key: str | None = Header(default=None, alias="X-Internal-Key")) -> None:
    expected = get_settings().internal_ai_key
    if not x_internal_key or not hmac.compare_digest(x_internal_key, expected):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or missing internal service key",
        )
