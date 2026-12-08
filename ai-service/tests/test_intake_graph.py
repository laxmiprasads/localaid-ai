from app.graphs.intake_graph import (
    _DemandAgentOutput,
    _DuplicateAgentOutput,
    _ReportingAgentOutput,
    build_intake_graph,
)
from app.schemas import (
    DisruptionType,
    IntakeAnalyzeRequest,
    NearbyIncidentCandidate,
    Severity,
    SourceMode,
)


class OfflineMockClient:
    def is_configured(self) -> bool:
        return False

    def generate_structured(self, system_instruction, prompt, response_model):
        return None


class GeminiStubClient:
    def is_configured(self) -> bool:
        return True

    def generate_structured(self, system_instruction, prompt, response_model):
        if response_model is _ReportingAgentOutput:
            return _ReportingAgentOutput(
                normalized_title="Main Pipeline Outage - Oak St Clinic Zone",
                suggested_severity=Severity.HIGH,
                contamination_suspected=False,
                vulnerability_notes="Near community clinic",
                reasoning="Low-pressure outage near critical facility.",
            )
        if response_model is _DuplicateAgentOutput:
            return _DuplicateAgentOutput(
                matched_incident_id=42,
                duplicate_confidence=0.92,
                reasoning="Same street outage within 150m.",
            )
        if response_model is _DemandAgentOutput:
            return _DemandAgentOutput(
                estimated_demand_liters=900,
                reasoning="Adjusted upward for clinic proximity.",
            )
        return None


def test_intake_graph_with_gemini_runs_all_three_agents():
    run = build_intake_graph(GeminiStubClient())
    req = IntakeAnalyzeRequest(
        disruption_type=DisruptionType.NO_WATER,
        severity=Severity.MEDIUM,
        affected_people=20,
        latitude=12.9716,
        longitude=77.5946,
        address_label="Oak St",
        description="No water near Oak St clinic",
        nearby_open_incidents=[
            NearbyIncidentCandidate(
                id=42,
                title="Water Supply Outage - Oak St",
                primary_type=DisruptionType.NO_WATER,
                severity=Severity.MEDIUM,
                latitude=12.9718,
                longitude=77.5947,
                distance_km=0.15,
            )
        ],
    )

    res = run(req)
    assert res.source_mode == SourceMode.GEMINI_LANGGRAPH
    assert res.matched_incident_id == 42
    assert res.duplicate_confidence == 0.92
    assert res.estimated_demand_liters == 900
    assert res.contamination_suspected is False
    assert len(res.agent_trace) == 3


def test_intake_graph_deterministic_fallback_and_contamination_guardrail():
    # Even if Gemini returns contamination_suspected=False, keyword check enforces contamination flag
    run = build_intake_graph(GeminiStubClient())
    req = IntakeAnalyzeRequest(
        disruption_type=DisruptionType.LOW_PRESSURE,
        severity=Severity.LOW,
        affected_people=10,
        latitude=12.9716,
        longitude=77.5946,
        description="Water smells like sewage and looks brown",
        nearby_open_incidents=[],
    )
    res = run(req)
    assert res.contamination_suspected is True
    assert res.suggested_severity in (Severity.HIGH, Severity.CRITICAL)

    # Pure offline fallback without Gemini key
    offline_run = build_intake_graph(OfflineMockClient())
    offline_res = offline_run(req)
    assert offline_res.source_mode == SourceMode.HEURISTIC_FALLBACK
    assert offline_res.contamination_suspected is True
    assert offline_res.estimated_demand_liters >= 300
