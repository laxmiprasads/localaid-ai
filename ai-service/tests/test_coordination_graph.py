from app.graphs.coordination_graph import (
    _CoordinationAgentOutput,
    _DiscoveryNotesOutput,
    _MatchingAgentOutput,
    _MatchItemOutput,
    build_coordination_graph,
)
from app.schemas import (
    CoordinationPlanRequest,
    DisruptionType,
    IncidentInput,
    ResourceInput,
    ResourceType,
    Severity,
    SourceMode,
)


class OfflineMockClient:
    def is_configured(self) -> bool:
        return False

    def generate_structured(self, system_instruction, prompt, response_model):
        return None


class HallucinatingAndOverAllocatingGeminiStub:
    def is_configured(self) -> bool:
        return True

    def generate_structured(self, system_instruction, prompt, response_model):
        if response_model is _DiscoveryNotesOutput:
            return _DiscoveryNotesOutput(
                discovery_notes="Prioritizing verified bottled supply for contamination hold.",
                preferred_pair_keys=["1:10"],
            )
        if response_model is _MatchingAgentOutput:
            return _MatchingAgentOutput(
                allocations=[
                    # Hallucinated incident 999 -> must be dropped
                    _MatchItemOutput(
                        incident_id=999,
                        resource_id=10,
                        recommended_liters=500,
                        priority_score=95.0,
                        ai_reasoning="Invalid id",
                    ),
                    # Unsafe borehole (resource 11) for contamination incident 1 -> must be dropped
                    _MatchItemOutput(
                        incident_id=1,
                        resource_id=11,
                        recommended_liters=500,
                        priority_score=90.0,
                        ai_reasoning="Unsafe borehole",
                    ),
                    # Over-allocating resource 10 (only 800 L available) -> must be clamped to 800
                    _MatchItemOutput(
                        incident_id=1,
                        resource_id=10,
                        recommended_liters=2500,
                        priority_score=92.0,
                        ai_reasoning="Verified bottled water depot near incident #1.",
                    ),
                ]
            )
        if response_model is _CoordinationAgentOutput:
            return _CoordinationAgentOutput(
                executive_summary="Dispatch verified bottled supply to Incident #1 after admin verification.",
                dispatch_sequence_notes=["Verify Incident #1 safety hold, then dispatch Depot #10."],
            )
        return None


def test_coordination_graph_excludes_unverified_borehole_and_clamps_capacity():
    run = build_coordination_graph(HallucinatingAndOverAllocatingGeminiStub())
    req = CoordinationPlanRequest(
        incidents=[
            IncidentInput(
                id=1,
                title="Contamination Alert - Elm Ward",
                latitude=12.9716,
                longitude=77.5946,
                primary_type=DisruptionType.CONTAMINATION,
                severity=Severity.CRITICAL,
                estimated_affected_people=50,
                remaining_demand_liters=1500,
                requires_human_verification=True,
                verification_status="FLAGGED_SAFETY_HOLD",
            )
        ],
        resources=[
            ResourceInput(
                id=10,
                name="Clean Bottled Depot",
                resource_type=ResourceType.BOTTLED_DEPOT,
                latitude=12.9725,
                longitude=77.5955,
                available_liters=800,
                safety_verified=True,
                status="AVAILABLE",
            ),
            ResourceInput(
                id=11,
                name="Unverified Borehole",
                resource_type=ResourceType.BOREHOLE,
                latitude=12.9717,
                longitude=77.5947,
                available_liters=5000,
                safety_verified=False,
                status="AVAILABLE",
            ),
        ],
    )

    res = run(req)
    assert res.source_mode == SourceMode.GEMINI_LANGGRAPH
    assert len(res.recommendations) == 1
    rec = res.recommendations[0]
    assert rec.incident_id == 1
    assert rec.resource_id == 10
    assert rec.recommended_liters == 800
    assert rec.safety_flags == "HUMAN_SAFETY_VERIFICATION_REQUIRED"
    assert len(res.shortfall_alerts) == 1  # 1500 - 800 = 700 shortfall
    assert len(res.safety_notices) == 1
    assert len(res.agent_trace) == 3


def test_coordination_graph_offline_fallback_matches_safely():
    run = build_coordination_graph(OfflineMockClient())
    req = CoordinationPlanRequest(
        incidents=[
            IncidentInput(
                id=2,
                title="No Water - North Block",
                latitude=12.9716,
                longitude=77.5946,
                primary_type=DisruptionType.NO_WATER,
                severity=Severity.HIGH,
                estimated_affected_people=40,
                remaining_demand_liters=1200,
                requires_human_verification=False,
                verification_status="VERIFIED",
            )
        ],
        resources=[
            ResourceInput(
                id=20,
                name="North Tanker #1",
                resource_type=ResourceType.WATER_TANKER,
                latitude=12.9750,
                longitude=77.5980,
                available_liters=5000,
                safety_verified=True,
                status="AVAILABLE",
            )
        ],
    )

    res = run(req)
    assert res.source_mode == SourceMode.HEURISTIC_FALLBACK
    assert len(res.recommendations) == 1
    assert res.recommendations[0].recommended_liters == 1200
    assert res.shortfall_alerts == []


def test_coordination_graph_scarce_supply_prioritizes_high_over_low():
    class LowFirstGeminiStub:
        def is_configured(self) -> bool:
            return True

        def generate_structured(self, system_instruction, prompt, response_model):
            if response_model is _DiscoveryNotesOutput:
                return _DiscoveryNotesOutput(discovery_notes="Scarce supply.", preferred_pair_keys=[])
            if response_model is _MatchingAgentOutput:
                return _MatchingAgentOutput(
                    allocations=[
                        # Even if LLM proposes LOW incident first, guardrail must serve HIGH first
                        _MatchItemOutput(
                            incident_id=10,
                            resource_id=1,
                            recommended_liters=500,
                            priority_score=45.0,
                            ai_reasoning="Low priority incident",
                        ),
                        _MatchItemOutput(
                            incident_id=20,
                            resource_id=1,
                            recommended_liters=1000,
                            priority_score=85.0,
                            ai_reasoning="High priority incident",
                        ),
                    ]
                )
            if response_model is _CoordinationAgentOutput:
                return _CoordinationAgentOutput(
                    executive_summary="High priority served first under scarcity.",
                    dispatch_sequence_notes=["Serve Incident #20 first."],
                )
            return None

    run = build_coordination_graph(LowFirstGeminiStub())
    req = CoordinationPlanRequest(
        incidents=[
            IncidentInput(
                id=10,
                title="Minor Low Pressure",
                latitude=12.9716,
                longitude=77.5946,
                primary_type=DisruptionType.LOW_PRESSURE,
                severity=Severity.LOW,
                estimated_affected_people=5,
                remaining_demand_liters=500,
                verification_status="VERIFIED",
            ),
            IncidentInput(
                id=20,
                title="Hospital Area Outage",
                latitude=12.9720,
                longitude=77.5950,
                primary_type=DisruptionType.NO_WATER,
                severity=Severity.HIGH,
                estimated_affected_people=50,
                remaining_demand_liters=1000,
                verification_status="VERIFIED",
            ),
        ],
        resources=[
            ResourceInput(
                id=1,
                name="Scarce Tanker",
                resource_type=ResourceType.WATER_TANKER,
                latitude=12.9722,
                longitude=77.5952,
                available_liters=1000,
                safety_verified=True,
                status="AVAILABLE",
            )
        ],
    )

    res = run(req)
    assert len(res.recommendations) == 1
    assert res.recommendations[0].incident_id == 20
    assert res.recommendations[0].recommended_liters == 1000
    assert any("Incident #10" in alert for alert in res.shortfall_alerts)
