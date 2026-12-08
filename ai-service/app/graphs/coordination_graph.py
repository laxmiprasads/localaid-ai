import json
from typing import TypedDict
from langgraph.graph import END, START, StateGraph
from pydantic import BaseModel, Field

from app.geo import SEVERITY_RANK, haversine_km
from app.llm_client import GeminiJsonClient
from app.schemas import (
    CoordinationPlanRequest,
    CoordinationPlanResponse,
    DisruptionType,
    IncidentInput,
    RecommendationProposal,
    ResourceInput,
    ResourceType,
    SourceMode,
)


class _DiscoveryNotesOutput(BaseModel):
    discovery_notes: str
    preferred_pair_keys: list[str] = Field(default_factory=list)


class _MatchItemOutput(BaseModel):
    incident_id: int
    resource_id: int
    recommended_liters: int = Field(ge=1)
    priority_score: float = Field(ge=0.0, le=100.0)
    ai_reasoning: str


class _MatchingAgentOutput(BaseModel):
    allocations: list[_MatchItemOutput] = Field(default_factory=list)


class _CoordinationAgentOutput(BaseModel):
    executive_summary: str
    dispatch_sequence_notes: list[str] = Field(default_factory=list)


class CandidatePair(TypedDict):
    key: str
    incident_id: int
    resource_id: int
    distance_km: float
    baseline_priority: float
    max_feasible_liters: int
    safety_flags: str | None


class CoordinationState(TypedDict):
    request: CoordinationPlanRequest
    active_incidents: dict[int, IncidentInput]
    eligible_resources: dict[int, ResourceInput]
    candidate_pairs: list[CandidatePair]
    discovery_notes: str
    proposals: list[RecommendationProposal]
    executive_summary: str
    dispatch_sequence_notes: list[str]
    shortfall_alerts: list[str]
    safety_notices: list[str]
    agent_trace: list[str]
    used_llm: bool


def _is_contamination_sensitive(incident: IncidentInput) -> bool:
    return (
        incident.primary_type == DisruptionType.CONTAMINATION
        or incident.requires_human_verification
        or incident.verification_status == "FLAGGED_SAFETY_HOLD"
    )


def _is_resource_safe_for_incident(incident: IncidentInput, resource: ResourceInput) -> bool:
    if _is_contamination_sensitive(incident):
        if not resource.safety_verified:
            return False
        if resource.resource_type == ResourceType.BOREHOLE:
            return False
    return True


def _compute_priority_score(
    incident: IncidentInput, resource: ResourceInput, distance_km: float
) -> float:
    sev_points = SEVERITY_RANK[incident.severity] * 18.0  # up to 72
    proximity_points = max(0.0, 20.0 - min(distance_km, 20.0))  # up to 20
    supply_bonus = 8.0 if resource.safety_verified else 0.0
    if _is_contamination_sensitive(incident) and resource.resource_type == ResourceType.BOTTLED_DEPOT:
        supply_bonus = 10.0
    return round(min(100.0, sev_points + proximity_points + supply_bonus), 2)


def build_coordination_graph(llm_client: GeminiJsonClient):
    def resource_discovery_agent(state: CoordinationState) -> dict:
        req = state["request"]
        active_incidents = {
            inc.id: inc
            for inc in req.incidents
            if inc.remaining_demand_liters > 0 and inc.verification_status != "DISMISSED"
        }
        eligible_resources = {
            res.id: res
            for res in req.resources
            if res.available_liters > 0 and res.status in ("AVAILABLE", "LOW_STOCK")
        }

        pairs: list[CandidatePair] = []
        for inc in active_incidents.values():
            sensitive = _is_contamination_sensitive(inc)
            for res in eligible_resources.values():
                if not _is_resource_safe_for_incident(inc, res):
                    continue
                dist = haversine_km(inc.latitude, inc.longitude, res.latitude, res.longitude)
                if dist > req.max_radius_km:
                    continue
                safety_flags = (
                    "HUMAN_SAFETY_VERIFICATION_REQUIRED" if sensitive else None
                )
                pairs.append(
                    {
                        "key": f"{inc.id}:{res.id}",
                        "incident_id": inc.id,
                        "resource_id": res.id,
                        "distance_km": dist,
                        "baseline_priority": _compute_priority_score(inc, res, dist),
                        "max_feasible_liters": min(
                            inc.remaining_demand_liters, res.available_liters
                        ),
                        "safety_flags": safety_flags,
                    }
                )

        pairs.sort(key=lambda p: (-p["baseline_priority"], p["distance_km"]))

        if not pairs:
            return {
                "active_incidents": active_incidents,
                "eligible_resources": eligible_resources,
                "candidate_pairs": [],
                "discovery_notes": "No eligible safe incident-resource pairs within search radius.",
                "agent_trace": state["agent_trace"] + ["Resource Discovery Agent (No Feasible Pairs)"],
            }

        prompt = (
            "Review these pre-filtered safe water incident-to-resource pairs.\n"
            f"Incidents: {json.dumps([i.model_dump(mode='json') for i in active_incidents.values()])}\n"
            f"Eligible resources: {json.dumps([r.model_dump(mode='json') for r in eligible_resources.values()])}\n"
            f"Candidate pairs (top 25): {json.dumps(pairs[:25])}\n"
            "Summarize supply posture and list preferred_pair_keys ('incident_id:resource_id')."
        )
        llm_out = llm_client.generate_structured(
            system_instruction=(
                "You are the Resource Discovery Agent for LocalAid AI. "
                "Prioritize safety-verified potable water for contamination holds."
            ),
            prompt=prompt,
            response_model=_DiscoveryNotesOutput,
        )

        if llm_out is not None:
            return {
                "active_incidents": active_incidents,
                "eligible_resources": eligible_resources,
                "candidate_pairs": pairs,
                "discovery_notes": llm_out.discovery_notes,
                "agent_trace": state["agent_trace"] + ["Resource Discovery Agent (Gemini)"],
                "used_llm": True,
            }

        return {
            "active_incidents": active_incidents,
            "eligible_resources": eligible_resources,
            "candidate_pairs": pairs,
            "discovery_notes": f"Discovered {len(pairs)} safe candidate pairings within {req.max_radius_km} km.",
            "agent_trace": state["agent_trace"] + ["Resource Discovery Agent (Fallback)"],
        }

    def resource_matching_agent(state: CoordinationState) -> dict:
        pairs = state["candidate_pairs"]
        if not pairs:
            return {
                "proposals": [],
                "agent_trace": state["agent_trace"] + ["Resource Matching Agent (Skipped - No Pairs)"],
            }

        active_incidents = state["active_incidents"]
        eligible_resources = state["eligible_resources"]
        pair_map: dict[tuple[int, int], CandidatePair] = {
            (p["incident_id"], p["resource_id"]): p for p in pairs
        }

        prompt = (
            "Create an optimal water resource allocation plan from these verified candidate pairs.\n"
            f"Discovery notes: {state['discovery_notes']}\n"
            f"Incidents: {json.dumps([i.model_dump(mode='json') for i in active_incidents.values()])}\n"
            f"Resources: {json.dumps([r.model_dump(mode='json') for r in eligible_resources.values()])}\n"
            f"Candidate pairs: {json.dumps(pairs[:30])}\n"
            "Rules:\n"
            "1. Only use incident_id and resource_id pairs present in Candidate pairs.\n"
            "2. Never exceed any resource's available_liters across all allocations.\n"
            "3. Never exceed any incident's remaining_demand_liters.\n"
            "4. SCARCITY RULE: When water availability is low, allocate to CRITICAL and HIGH severity incidents first; only allocate to MEDIUM/LOW incidents if surplus capacity remains.\n"
            "5. Include concise ai_reasoning explaining severity, distance, and capacity fit."
        )

        llm_out = llm_client.generate_structured(
            system_instruction=(
                "You are the Resource Matching Agent for LocalAid AI. "
                "Recommend allocations strictly from valid candidate pairs. Always prioritize CRITICAL and HIGH severity tasks first when supply is scarce. Never certify water potability."
            ),
            prompt=prompt,
            response_model=_MatchingAgentOutput,
        )

        remaining_demand = {i.id: i.remaining_demand_liters for i in active_incidents.values()}
        remaining_supply = {r.id: r.available_liters for r in eligible_resources.values()}
        proposals: list[RecommendationProposal] = []
        used_llm_here = False

        if llm_out is not None and llm_out.allocations:
            valid_items = [
                item
                for item in llm_out.allocations
                if (item.incident_id, item.resource_id) in pair_map
            ]
            # Enforce high-priority-first allocation order under scarce water supply
            valid_items.sort(
                key=lambda item: (
                    -SEVERITY_RANK[active_incidents[item.incident_id].severity],
                    -item.priority_score,
                )
            )
            seen_pairs: set[tuple[int, int]] = set()
            for item in valid_items:
                pair_key = (item.incident_id, item.resource_id)
                if pair_key in seen_pairs:
                    continue
                pair = pair_map[pair_key]
                inc_rem = remaining_demand.get(item.incident_id, 0)
                res_rem = remaining_supply.get(item.resource_id, 0)
                clamped = min(item.recommended_liters, inc_rem, res_rem)
                if clamped <= 0:
                    continue

                seen_pairs.add(pair_key)
                remaining_demand[item.incident_id] = inc_rem - clamped
                remaining_supply[item.resource_id] = res_rem - clamped
                proposals.append(
                    RecommendationProposal(
                        incident_id=item.incident_id,
                        resource_id=item.resource_id,
                        recommended_liters=clamped,
                        distance_km=pair["distance_km"],
                        priority_score=round(min(100.0, max(0.0, item.priority_score)), 2),
                        ai_reasoning=item.ai_reasoning.strip()
                        or f"Matched within {pair['distance_km']} km.",
                        safety_flags=pair["safety_flags"],
                    )
                )
            if proposals:
                used_llm_here = True

        # Deterministic greedy fallback if Gemini is off, fails, or yields 0 valid matches
        if not proposals:
            remaining_demand = {i.id: i.remaining_demand_liters for i in active_incidents.values()}
            remaining_supply = {r.id: r.available_liters for r in eligible_resources.values()}
            for pair in pairs:
                inc_id = pair["incident_id"]
                res_id = pair["resource_id"]
                inc_rem = remaining_demand.get(inc_id, 0)
                res_rem = remaining_supply.get(res_id, 0)
                alloc = min(inc_rem, res_rem)
                if alloc <= 0:
                    continue
                remaining_demand[inc_id] = inc_rem - alloc
                remaining_supply[res_id] = res_rem - alloc
                inc = active_incidents[inc_id]
                res = eligible_resources[res_id]
                proposals.append(
                    RecommendationProposal(
                        incident_id=inc_id,
                        resource_id=res_id,
                        recommended_liters=alloc,
                        distance_km=pair["distance_km"],
                        priority_score=pair["baseline_priority"],
                        ai_reasoning=(
                            f"Heuristic match: {res.name} ({res.resource_type.value}) is "
                            f"{pair['distance_km']} km away for {inc.severity.value} incident #{inc_id} "
                            f"covering {alloc} L."
                        ),
                        safety_flags=pair["safety_flags"],
                    )
                )

        proposals.sort(key=lambda p: (-p.priority_score, p.distance_km))
        trace_label = (
            "Resource Matching Agent (Gemini + Guardrails)"
            if used_llm_here
            else "Resource Matching Agent (Heuristic Fallback)"
        )
        return {
            "proposals": proposals,
            "agent_trace": state["agent_trace"] + [trace_label],
            "used_llm": state["used_llm"] or used_llm_here,
        }

    def coordination_agent(state: CoordinationState) -> dict:
        active_incidents = state["active_incidents"]
        proposals = state["proposals"]

        allocated_by_incident: dict[int, int] = {}
        for p in proposals:
            allocated_by_incident[p.incident_id] = (
                allocated_by_incident.get(p.incident_id, 0) + p.recommended_liters
            )

        shortfalls: list[str] = []
        safety_notices: list[str] = []
        for inc_id, inc in active_incidents.items():
            covered = allocated_by_incident.get(inc_id, 0)
            uncovered = inc.remaining_demand_liters - covered
            if uncovered > 0:
                shortfalls.append(
                    f"Incident #{inc_id} ({inc.title}): {uncovered} L shortfall remains."
                )
            if _is_contamination_sensitive(inc):
                safety_notices.append(
                    f"Incident #{inc_id} requires Administrator human safety verification before dispatch; "
                    "AI never certifies water potability."
                )

        default_notes = [
            f"Dispatch {p.recommended_liters} L from Resource #{p.resource_id} to Incident #{p.incident_id} "
            f"({p.distance_km} km, priority {p.priority_score})."
            for p in sorted(proposals, key=lambda x: -x.priority_score)
        ]
        default_summary = (
            f"Generated {len(proposals)} allocation recommendation(s) across "
            f"{len(active_incidents)} active incident(s). "
            + (
                f"{len(shortfalls)} incident(s) still have supply shortfalls."
                if shortfalls
                else "All active incident demand is covered by proposed allocations."
            )
        )

        if proposals or shortfalls:
            prompt = (
                "Synthesize an operational coordination brief for the Administrator.\n"
                f"Proposals: {json.dumps([p.model_dump(mode='json') for p in proposals])}\n"
                f"Shortfalls: {json.dumps(shortfalls)}\n"
                f"Safety notices: {json.dumps(safety_notices)}\n"
                "Provide a concise executive_summary and ordered dispatch_sequence_notes. "
                "Remind that admin approval is required and AI never certifies water safety."
            )
            llm_out = llm_client.generate_structured(
                system_instruction=(
                    "You are the Coordination Agent for LocalAid AI. "
                    "Summarize dispatch priorities clearly for human administrators."
                ),
                prompt=prompt,
                response_model=_CoordinationAgentOutput,
            )
            if llm_out is not None:
                return {
                    "executive_summary": llm_out.executive_summary,
                    "dispatch_sequence_notes": llm_out.dispatch_sequence_notes or default_notes,
                    "shortfall_alerts": shortfalls,
                    "safety_notices": safety_notices,
                    "agent_trace": state["agent_trace"] + ["Coordination Agent (Gemini)"],
                    "used_llm": True,
                }

        return {
            "executive_summary": default_summary,
            "dispatch_sequence_notes": default_notes,
            "shortfall_alerts": shortfalls,
            "safety_notices": safety_notices,
            "agent_trace": state["agent_trace"] + ["Coordination Agent (Fallback)"],
        }

    graph = StateGraph(CoordinationState)
    graph.add_node("resource_discovery_agent", resource_discovery_agent)
    graph.add_node("resource_matching_agent", resource_matching_agent)
    graph.add_node("coordination_agent", coordination_agent)

    graph.add_edge(START, "resource_discovery_agent")
    graph.add_edge("resource_discovery_agent", "resource_matching_agent")
    graph.add_edge("resource_matching_agent", "coordination_agent")
    graph.add_edge("coordination_agent", END)

    compiled = graph.compile()

    def run(request: CoordinationPlanRequest) -> CoordinationPlanResponse:
        initial: CoordinationState = {
            "request": request,
            "active_incidents": {},
            "eligible_resources": {},
            "candidate_pairs": [],
            "discovery_notes": "",
            "proposals": [],
            "executive_summary": "",
            "dispatch_sequence_notes": [],
            "shortfall_alerts": [],
            "safety_notices": [],
            "agent_trace": [],
            "used_llm": False,
        }
        final_state = compiled.invoke(initial)
        return CoordinationPlanResponse(
            recommendations=final_state["proposals"],
            executive_summary=final_state["executive_summary"],
            dispatch_sequence_notes=final_state["dispatch_sequence_notes"],
            shortfall_alerts=final_state["shortfall_alerts"],
            safety_notices=final_state["safety_notices"],
            agent_trace=final_state["agent_trace"],
            source_mode=(
                SourceMode.GEMINI_LANGGRAPH
                if final_state["used_llm"]
                else SourceMode.HEURISTIC_FALLBACK
            ),
        )

    return run
