import json
from typing import Optional, TypedDict
from langgraph.graph import END, START, StateGraph
from pydantic import BaseModel, Field

from app.geo import (
    build_default_title,
    compute_baseline_demand_liters,
    detect_contamination_keywords,
    max_severity,
)
from app.llm_client import GeminiJsonClient
from app.schemas import (
    DisruptionType,
    IntakeAnalyzeRequest,
    IntakeAnalyzeResponse,
    Severity,
    SourceMode,
)


class _ReportingAgentOutput(BaseModel):
    normalized_title: str
    suggested_severity: Severity
    contamination_suspected: bool
    vulnerability_notes: str
    reasoning: str


class _DuplicateAgentOutput(BaseModel):
    matched_incident_id: Optional[int] = None
    duplicate_confidence: float = Field(ge=0.0, le=1.0)
    reasoning: str


class _DemandAgentOutput(BaseModel):
    estimated_demand_liters: int = Field(ge=100, le=500000)
    reasoning: str


class IntakeState(TypedDict):
    request: IntakeAnalyzeRequest
    normalized_title: str
    suggested_severity: Severity
    contamination_suspected: bool
    vulnerability_notes: str
    matched_incident_id: Optional[int]
    duplicate_confidence: float
    estimated_demand_liters: int
    reasoning_parts: list[str]
    agent_trace: list[str]
    used_llm: bool


def build_intake_graph(llm_client: GeminiJsonClient):
    def incident_reporting_agent(state: IntakeState) -> dict:
        req = state["request"]
        deterministic_contamination = (
            req.disruption_type == DisruptionType.CONTAMINATION
            or detect_contamination_keywords(req.description)
        )
        fallback_severity = (
            max_severity(req.severity, Severity.HIGH)
            if deterministic_contamination
            else req.severity
        )
        effective_type = (
            DisruptionType.CONTAMINATION if deterministic_contamination else req.disruption_type
        )
        fallback_title = build_default_title(effective_type, req.address_label)

        prompt = (
            "Analyze this resident water disruption report.\n"
            f"Submitted type: {req.disruption_type.value}\n"
            f"Submitted severity: {req.severity.value}\n"
            f"Affected people: {req.affected_people}\n"
            f"Address/landmark: {req.address_label or 'unspecified'}\n"
            f"Description: {req.description or 'none'}\n"
            "Return a concise operational normalized_title (<= 160 chars), suggested_severity, "
            "whether contamination_suspected is true (err on the side of caution), "
            "any vulnerability_notes (clinics/schools/elderly), and brief reasoning."
        )

        llm_out = llm_client.generate_structured(
            system_instruction=(
                "You are the Incident Reporting Agent for LocalAid AI. "
                "Never certify water as safe to drink. Flag any possible contamination cues."
            ),
            prompt=prompt,
            response_model=_ReportingAgentOutput,
        )

        if llm_out is not None:
            contamination = deterministic_contamination or llm_out.contamination_suspected
            severity = max_severity(req.severity, llm_out.suggested_severity)
            if contamination:
                severity = max_severity(severity, Severity.HIGH)
            title = (llm_out.normalized_title.strip() or fallback_title)[:200]
            return {
                "normalized_title": title,
                "suggested_severity": severity,
                "contamination_suspected": contamination,
                "vulnerability_notes": llm_out.vulnerability_notes,
                "reasoning_parts": state["reasoning_parts"] + [f"Reporting: {llm_out.reasoning}"],
                "agent_trace": state["agent_trace"] + ["Incident Reporting Agent (Gemini)"],
                "used_llm": True,
            }

        reason = (
            "Detected contamination indicators; flagged for human safety verification."
            if deterministic_contamination
            else "Normalized report using deterministic intake rules."
        )
        return {
            "normalized_title": fallback_title,
            "suggested_severity": fallback_severity,
            "contamination_suspected": deterministic_contamination,
            "vulnerability_notes": "",
            "reasoning_parts": state["reasoning_parts"] + [f"Reporting: {reason}"],
            "agent_trace": state["agent_trace"] + ["Incident Reporting Agent (Fallback)"],
        }

    def duplicate_detection_agent(state: IntakeState) -> dict:
        req = state["request"]
        close_candidates = [c for c in req.nearby_open_incidents if c.distance_km <= 0.5]
        if not close_candidates:
            return {
                "matched_incident_id": None,
                "duplicate_confidence": 0.0,
                "reasoning_parts": state["reasoning_parts"]
                + ["Duplicate Check: No open incidents within 0.5 km."],
                "agent_trace": state["agent_trace"] + ["Duplicate Detection Agent (No Candidates)"],
            }

        candidate_ids = {c.id for c in close_candidates}
        effective_type = (
            DisruptionType.CONTAMINATION
            if state["contamination_suspected"]
            else req.disruption_type
        )
        same_type_candidates = [
            c
            for c in close_candidates
            if c.primary_type == effective_type or c.primary_type == req.disruption_type
        ]
        closest_fallback = (
            min(same_type_candidates, key=lambda c: c.distance_km) if same_type_candidates else None
        )

        candidates_json = json.dumps([c.model_dump(mode="json") for c in close_candidates])
        prompt = (
            "Determine if the new report describes the same underlying water incident as any nearby candidate.\n"
            f"New report title: {state['normalized_title']}\n"
            f"New report type: {effective_type.value}\n"
            f"New report description: {req.description or 'none'}\n"
            f"Nearby candidates (within 0.5 km): {candidates_json}\n"
            "Set matched_incident_id to the matching candidate id, or null if distinct."
        )

        llm_out = llm_client.generate_structured(
            system_instruction=(
                "You are the Duplicate Detection Agent for LocalAid AI. "
                "Only choose an id from the provided nearby candidates, or null if it is a separate issue."
            ),
            prompt=prompt,
            response_model=_DuplicateAgentOutput,
        )

        if llm_out is not None:
            matched_id = llm_out.matched_incident_id
            if matched_id is not None and matched_id not in candidate_ids:
                matched_id = closest_fallback.id if closest_fallback else None
            confidence = llm_out.duplicate_confidence if matched_id is not None else 0.0
            return {
                "matched_incident_id": matched_id,
                "duplicate_confidence": confidence,
                "reasoning_parts": state["reasoning_parts"] + [f"Duplicate Check: {llm_out.reasoning}"],
                "agent_trace": state["agent_trace"] + ["Duplicate Detection Agent (Gemini)"],
                "used_llm": True,
            }

        if closest_fallback is not None:
            return {
                "matched_incident_id": closest_fallback.id,
                "duplicate_confidence": 0.8,
                "reasoning_parts": state["reasoning_parts"]
                + [
                    f"Duplicate Check: Matched to incident #{closest_fallback.id} "
                    f"({closest_fallback.distance_km} km away)."
                ],
                "agent_trace": state["agent_trace"] + ["Duplicate Detection Agent (Fallback)"],
            }

        return {
            "matched_incident_id": None,
            "duplicate_confidence": 0.0,
            "reasoning_parts": state["reasoning_parts"]
            + ["Duplicate Check: Nearby incidents had incompatible disruption types."],
            "agent_trace": state["agent_trace"] + ["Duplicate Detection Agent (Fallback)"],
        }

    def demand_prediction_agent(state: IntakeState) -> dict:
        req = state["request"]
        severity = state["suggested_severity"]
        baseline = compute_baseline_demand_liters(req.affected_people, severity)

        prompt = (
            "Estimate emergency daily potable water demand in liters (between 100 and 500000).\n"
            f"Incident: {state['normalized_title']}\n"
            f"Severity: {severity.value}\n"
            f"Affected people: {req.affected_people}\n"
            f"Vulnerability notes: {state['vulnerability_notes'] or 'none'}\n"
            f"Baseline WHO-aligned estimate: {baseline} liters."
        )

        llm_out = llm_client.generate_structured(
            system_instruction=(
                "You are the Demand Prediction Agent for LocalAid AI. "
                "Provide realistic daily emergency water demand in liters."
            ),
            prompt=prompt,
            response_model=_DemandAgentOutput,
        )

        if llm_out is not None:
            min_floor = max(100, req.affected_people * 15)
            clamped = max(min_floor, min(500_000, llm_out.estimated_demand_liters))
            return {
                "estimated_demand_liters": clamped,
                "reasoning_parts": state["reasoning_parts"] + [f"Demand: {llm_out.reasoning}"],
                "agent_trace": state["agent_trace"] + ["Demand Prediction Agent (Gemini)"],
                "used_llm": True,
            }

        return {
            "estimated_demand_liters": baseline,
            "reasoning_parts": state["reasoning_parts"]
            + [f"Demand: Baseline {baseline} L for {req.affected_people} people ({severity.value})."],
            "agent_trace": state["agent_trace"] + ["Demand Prediction Agent (Fallback)"],
        }

    graph = StateGraph(IntakeState)
    graph.add_node("incident_reporting_agent", incident_reporting_agent)
    graph.add_node("duplicate_detection_agent", duplicate_detection_agent)
    graph.add_node("demand_prediction_agent", demand_prediction_agent)

    graph.add_edge(START, "incident_reporting_agent")
    graph.add_edge("incident_reporting_agent", "duplicate_detection_agent")
    graph.add_edge("duplicate_detection_agent", "demand_prediction_agent")
    graph.add_edge("demand_prediction_agent", END)

    compiled = graph.compile()

    def run(request: IntakeAnalyzeRequest) -> IntakeAnalyzeResponse:
        initial: IntakeState = {
            "request": request,
            "normalized_title": "",
            "suggested_severity": request.severity,
            "contamination_suspected": False,
            "vulnerability_notes": "",
            "matched_incident_id": None,
            "duplicate_confidence": 0.0,
            "estimated_demand_liters": 500,
            "reasoning_parts": [],
            "agent_trace": [],
            "used_llm": False,
        }
        final_state = compiled.invoke(initial)
        return IntakeAnalyzeResponse(
            normalized_title=final_state["normalized_title"],
            suggested_severity=final_state["suggested_severity"],
            contamination_suspected=final_state["contamination_suspected"],
            matched_incident_id=final_state["matched_incident_id"],
            duplicate_confidence=final_state["duplicate_confidence"],
            estimated_demand_liters=final_state["estimated_demand_liters"],
            analysis_summary=" | ".join(final_state["reasoning_parts"]),
            agent_trace=final_state["agent_trace"],
            source_mode=(
                SourceMode.GEMINI_LANGGRAPH
                if final_state["used_llm"]
                else SourceMode.HEURISTIC_FALLBACK
            ),
        )

    return run
