from urllib.parse import parse_qsl, urlencode
from starlette.types import ASGIApp, Receive, Scope, Send
from app.main import app


class _VercelRewritePathMiddleware:
    """Restores original request path when Vercel rewrites traffic to /api/index.py."""

    def __init__(self, asgi_app: ASGIApp) -> None:
        self.asgi_app = asgi_app

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] == "http":
            raw_qs = scope.get("query_string", b"").decode("latin-1")
            if raw_qs:
                pairs = parse_qsl(raw_qs, keep_blank_values=True)
                restored_path = None
                filtered_pairs: list[tuple[str, str]] = []
                for key, value in pairs:
                    if key == "__vpath" and restored_path is None:
                        restored_path = value if value.startswith("/") else f"/{value}"
                    else:
                        filtered_pairs.append((key, value))

                if restored_path is not None and scope.get("path") in (
                    "/api/index",
                    "/api/index.py",
                ):
                    scope["path"] = restored_path
                    scope["raw_path"] = restored_path.encode("utf-8")
                    scope["query_string"] = urlencode(filtered_pairs).encode("latin-1")

        await self.asgi_app(scope, receive, send)


app.add_middleware(_VercelRewritePathMiddleware)
