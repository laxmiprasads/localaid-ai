from fastapi import Depends, FastAPI
from app.graphs.coordination_graph import build_coordination_graph
from app.graphs.intake_graph import build_intake_graph
from app.llm_client import GeminiJsonClient
from app.schemas import (
    CoordinationPlanRequest,
    CoordinationPlanResponse,
    IntakeAnalyzeRequest,
    IntakeAnalyzeResponse,
)
from app.security import verify_internal_key


def create_app(llm_client: GeminiJsonClient | None = None) -> FastAPI:
    app = FastAPI(
        title="LocalAid AI Service",
        version="0.1.0",
        description="LangGraph + Gemini multi-agent decision-support service for LocalAid AI",
    )

    client = llm_client or GeminiJsonClient()
    run_intake_graph = build_intake_graph(client)
    run_coordination_graph = build_coordination_graph(client)

    @app.get("/")
    @app.get("/health")
    def health() -> dict[str, str | bool]:
        return {
            "service": "localaid-ai-service",
            "status": "UP",
            "gemini_configured": client.is_configured(),
        }

    @app.post(
        "/api/v1/intake/analyze",
        response_model=IntakeAnalyzeResponse,
        dependencies=[Depends(verify_internal_key)],
    )
    def analyze_intake(request: IntakeAnalyzeRequest) -> IntakeAnalyzeResponse:
        return run_intake_graph(request)

    @app.post(
        "/api/v1/coordination/plan",
        response_model=CoordinationPlanResponse,
        dependencies=[Depends(verify_internal_key)],
    )
    def plan_coordination(request: CoordinationPlanRequest) -> CoordinationPlanResponse:
        return run_coordination_graph(request)

    return app


app = create_app()
