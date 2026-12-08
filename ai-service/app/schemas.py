from enum import Enum
from typing import Optional
from pydantic import BaseModel, Field


class DisruptionType(str, Enum):
    NO_WATER = "NO_WATER"
    LOW_PRESSURE = "LOW_PRESSURE"
    CONTAMINATION = "CONTAMINATION"
    PIPE_BURST = "PIPE_BURST"


class Severity(str, Enum):
    LOW = "LOW"
    MEDIUM = "MEDIUM"
    HIGH = "HIGH"
    CRITICAL = "CRITICAL"


class ResourceType(str, Enum):
    WATER_TANKER = "WATER_TANKER"
    STATIC_TANK = "STATIC_TANK"
    BOTTLED_DEPOT = "BOTTLED_DEPOT"
    BOREHOLE = "BOREHOLE"


class SourceMode(str, Enum):
    GEMINI_LANGGRAPH = "GEMINI_LANGGRAPH"
    HEURISTIC_FALLBACK = "HEURISTIC_FALLBACK"


class NearbyIncidentCandidate(BaseModel):
    id: int
    title: str
    primary_type: DisruptionType
    severity: Severity
    latitude: float
    longitude: float
    distance_km: float


class IntakeAnalyzeRequest(BaseModel):
    disruption_type: DisruptionType
    severity: Severity
    affected_people: int = Field(ge=1, le=100000)
    latitude: float = Field(ge=-90.0, le=90.0)
    longitude: float = Field(ge=-180.0, le=180.0)
    address_label: Optional[str] = None
    description: Optional[str] = None
    nearby_open_incidents: list[NearbyIncidentCandidate] = Field(default_factory=list)


class IntakeAnalyzeResponse(BaseModel):
    normalized_title: str
    suggested_severity: Severity
    contamination_suspected: bool
    matched_incident_id: Optional[int] = None
    duplicate_confidence: float = Field(ge=0.0, le=1.0)
    estimated_demand_liters: int = Field(ge=100, le=500000)
    analysis_summary: str
    agent_trace: list[str]
    source_mode: SourceMode


class IncidentInput(BaseModel):
    id: int
    title: str
    latitude: float
    longitude: float
    primary_type: DisruptionType
    severity: Severity
    estimated_affected_people: int = Field(ge=1)
    remaining_demand_liters: int = Field(ge=0)
    requires_human_verification: bool = False
    verification_status: str = "UNVERIFIED"
    report_count: int = Field(default=1, ge=1)


class ResourceInput(BaseModel):
    id: int
    name: str
    resource_type: ResourceType
    latitude: float
    longitude: float
    available_liters: int = Field(ge=0)
    safety_verified: bool = True
    status: str = "AVAILABLE"


class CoordinationPlanRequest(BaseModel):
    incidents: list[IncidentInput] = Field(default_factory=list)
    resources: list[ResourceInput] = Field(default_factory=list)
    max_radius_km: float = Field(default=50.0, gt=0.0, le=500.0)


class RecommendationProposal(BaseModel):
    incident_id: int
    resource_id: int
    recommended_liters: int = Field(ge=1)
    distance_km: float = Field(ge=0.0)
    priority_score: float = Field(ge=0.0, le=100.0)
    ai_reasoning: str
    safety_flags: Optional[str] = None


class CoordinationPlanResponse(BaseModel):
    recommendations: list[RecommendationProposal]
    executive_summary: str
    dispatch_sequence_notes: list[str]
    shortfall_alerts: list[str]
    safety_notices: list[str]
    agent_trace: list[str]
    source_mode: SourceMode
