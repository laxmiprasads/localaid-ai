export type Role = 'RESIDENT' | 'PROVIDER' | 'ADMIN';

export type DisruptionType = 'NO_WATER' | 'LOW_PRESSURE' | 'CONTAMINATION' | 'PIPE_BURST';
export type Severity = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
export type VerificationStatus = 'UNVERIFIED' | 'VERIFIED' | 'FLAGGED_SAFETY_HOLD' | 'DISMISSED';
export type IncidentStatus = 'OPEN' | 'PARTIALLY_ALLOCATED' | 'ALLOCATED' | 'RESOLVED';
export type ReportStatus = 'SUBMITTED' | 'LINKED' | 'RESOLVED' | 'DISMISSED';

export type ResourceType = 'WATER_TANKER' | 'STATIC_TANK' | 'BOTTLED_DEPOT' | 'BOREHOLE';
export type ResourceStatus = 'AVAILABLE' | 'LOW_STOCK' | 'DISPATCHED' | 'UNAVAILABLE';

export interface UserProfile {
  id: number;
  name: string;
  email: string;
  role: Role;
  phone?: string | null;
}

export interface AuthResponse {
  token: string;
  tokenType: string;
  user: UserProfile;
}

export interface CreateReportRequest {
  latitude: number;
  longitude: number;
  addressLabel?: string;
  disruptionType: DisruptionType;
  severity: Severity;
  affectedPeople: number;
  description?: string;
}

export interface ResidentReport {
  id: number;
  residentId: number;
  residentName: string;
  incidentId: number | null;
  incidentTitle: string | null;
  duplicate: boolean;
  latitude: number;
  longitude: number;
  addressLabel?: string | null;
  disruptionType: DisruptionType;
  severity: Severity;
  affectedPeople: number;
  description?: string | null;
  status: ReportStatus;
  incidentStatus: IncidentStatus | null;
  incidentVerificationStatus: VerificationStatus | null;
  requiresHumanVerification: boolean;
  createdAt: string;
}

export interface NearbyResource {
  id: number;
  name: string;
  resourceType: ResourceType;
  latitude: number;
  longitude: number;
  availableLiters: number;
  status: ResourceStatus;
  availableUntil?: string | null;
  distanceKm?: number | null;
}

export interface CreateWaterResourceRequest {
  name: string;
  resourceType: ResourceType;
  latitude: number;
  longitude: number;
  totalCapacityLiters: number;
  availableLiters?: number;
  safetyVerified?: boolean;
  availableUntil?: string | null;
}

export interface UpdateWaterResourceRequest {
  availableLiters?: number;
  status?: ResourceStatus;
  safetyVerified?: boolean;
}

export interface WaterResource {
  id: number;
  providerId: number;
  providerName: string;
  name: string;
  resourceType: ResourceType;
  latitude: number;
  longitude: number;
  totalCapacityLiters: number;
  availableLiters: number;
  safetyVerified: boolean;
  status: ResourceStatus;
  availableUntil?: string | null;
  updatedAt: string;
}

export interface IncidentSummary {
  id: number;
  title: string;
  latitude: number;
  longitude: number;
  primaryType: DisruptionType;
  severity: Severity;
  estimatedAffectedPeople: number;
  estimatedDemandLiters: number;
  allocatedLiters: number;
  remainingDemandLiters: number;
  requiresHumanVerification: boolean;
  verificationStatus: VerificationStatus;
  status: IncidentStatus;
  reportCount: number;
  createdAt: string;
  updatedAt: string;
}

export type RecommendationStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'SUPERSEDED';
export type RecommendationSourceMode = 'GEMINI_LANGGRAPH' | 'HEURISTIC_FALLBACK';
export type DispatchStatus = 'APPROVED' | 'IN_TRANSIT' | 'DELIVERED' | 'CANCELLED';

export interface RecommendationView {
  id: number;
  batchId: string;
  incidentId: number;
  incidentTitle: string;
  incidentSeverity?: Severity;
  incidentLatitude: number;
  incidentLongitude: number;
  incidentRequiresHumanVerification: boolean;
  resourceId: number;
  resourceName: string;
  resourceLatitude: number;
  resourceLongitude: number;
  resourceAvailableLiters: number;
  recommendedLiters: number;
  distanceKm: number;
  priorityScore: number;
  aiReasoning: string;
  safetyFlags?: string | null;
  sourceMode: RecommendationSourceMode;
  status: RecommendationStatus;
  createdAt: string;
  reviewedAt?: string | null;
}

export interface CoordinationPlan {
  batchId: string | null;
  executiveSummary: string;
  dispatchSequenceNotes: string[];
  shortfallAlerts: string[];
  safetyNotices: string[];
  agentTrace: string[];
  sourceMode: RecommendationSourceMode;
  createdAt: string | null;
  recommendations: RecommendationView[];
}

export interface AllocationView {
  id: number;
  recommendationId: number | null;
  incidentId: number;
  incidentTitle: string;
  incidentLatitude: number;
  incidentLongitude: number;
  resourceId: number;
  resourceName: string;
  resourceLatitude: number;
  resourceLongitude: number;
  allocatedLiters: number;
  dispatchStatus: DispatchStatus;
  approvedByName: string;
  createdAt: string;
}


