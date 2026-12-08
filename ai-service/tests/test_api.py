from fastapi.testclient import TestClient
from app.config import get_settings
from app.main import create_app


class StubOfflineClient:
    def is_configured(self) -> bool:
        return False

    def generate_structured(self, system_instruction, prompt, response_model):
        return None


def test_health_and_internal_key_protection():
    app = create_app(llm_client=StubOfflineClient())
    client = TestClient(app)

    health = client.get("/health")
    assert health.status_code == 200
    assert health.json()["status"] == "UP"

    payload = {
        "disruption_type": "NO_WATER",
        "severity": "MEDIUM",
        "affected_people": 10,
        "latitude": 12.9716,
        "longitude": 77.5946,
    }

    # Missing or wrong internal key must be rejected
    assert client.post("/api/v1/intake/analyze", json=payload).status_code == 401
    assert (
        client.post(
            "/api/v1/intake/analyze",
            json=payload,
            headers={"X-Internal-Key": "wrong-key"},
        ).status_code
        == 401
    )

    # Valid internal key succeeds
    valid_key = get_settings().internal_ai_key
    ok = client.post(
        "/api/v1/intake/analyze",
        json=payload,
        headers={"X-Internal-Key": valid_key},
    )
    assert ok.status_code == 200
    assert ok.json()["estimated_demand_liters"] >= 100


def test_vercel_rewrite_path_restoration():
    from fastapi import FastAPI
    from api.index import app as vercel_app

    assert isinstance(vercel_app, FastAPI)
    client = TestClient(vercel_app)

    assert client.get("/health").status_code == 200
    rewritten = client.get("/api/index.py?__vpath=/health")
    assert rewritten.status_code == 200
    assert rewritten.json()["status"] == "UP"
