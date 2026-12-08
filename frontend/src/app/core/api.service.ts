import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from './api-config';
import {
  AllocationView,
  CoordinationPlan,
  CreateReportRequest,
  CreateWaterResourceRequest,
  DispatchStatus,
  IncidentSummary,
  NearbyResource,
  RecommendationView,
  ResidentReport,
  UpdateWaterResourceRequest,
  VerificationStatus,
  WaterResource,
} from './models';

@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);

  submitReport(payload: CreateReportRequest): Observable<ResidentReport> {
    return this.http.post<ResidentReport>(`${API_BASE_URL}/resident/reports`, payload);
  }

  getMyReports(): Observable<ResidentReport[]> {
    return this.http.get<ResidentReport[]>(`${API_BASE_URL}/resident/reports`);
  }

  getNearbyResources(lat?: number, lon?: number, radiusKm = 15): Observable<NearbyResource[]> {
    let params = new HttpParams().set('radiusKm', String(radiusKm));
    if (lat !== undefined && lon !== undefined) {
      params = params.set('lat', String(lat)).set('lon', String(lon));
    }
    return this.http.get<NearbyResource[]>(`${API_BASE_URL}/resident/resources/nearby`, { params });
  }

  createResource(payload: CreateWaterResourceRequest): Observable<WaterResource> {
    return this.http.post<WaterResource>(`${API_BASE_URL}/provider/resources`, payload);
  }

  getMyResources(): Observable<WaterResource[]> {
    return this.http.get<WaterResource[]>(`${API_BASE_URL}/provider/resources`);
  }

  updateResource(id: number, payload: UpdateWaterResourceRequest): Observable<WaterResource> {
    return this.http.patch<WaterResource>(`${API_BASE_URL}/provider/resources/${id}`, payload);
  }

  getAdminIncidents(): Observable<IncidentSummary[]> {
    return this.http.get<IncidentSummary[]>(`${API_BASE_URL}/admin/incidents`);
  }

  verifyIncident(
    id: number,
    verificationStatus: VerificationStatus
  ): Observable<IncidentSummary> {
    return this.http.patch<IncidentSummary>(`${API_BASE_URL}/admin/incidents/${id}/verify`, {
      verificationStatus,
    });
  }

  getAdminResources(): Observable<WaterResource[]> {
    return this.http.get<WaterResource[]>(`${API_BASE_URL}/admin/resources`);
  }

  generateCoordinationPlan(): Observable<CoordinationPlan> {
    return this.http.post<CoordinationPlan>(`${API_BASE_URL}/admin/coordination/plan`, {});
  }

  getLatestCoordinationPlan(): Observable<CoordinationPlan> {
    return this.http.get<CoordinationPlan>(`${API_BASE_URL}/admin/coordination/latest`);
  }

  approveRecommendation(id: number, allocatedLiters?: number): Observable<AllocationView> {
    return this.http.post<AllocationView>(
      `${API_BASE_URL}/admin/recommendations/${id}/approve`,
      allocatedLiters ? { allocatedLiters } : {}
    );
  }

  rejectRecommendation(id: number): Observable<RecommendationView> {
    return this.http.post<RecommendationView>(`${API_BASE_URL}/admin/recommendations/${id}/reject`, {});
  }

  getAllocations(): Observable<AllocationView[]> {
    return this.http.get<AllocationView[]>(`${API_BASE_URL}/admin/allocations`);
  }

  updateDispatchStatus(id: number, dispatchStatus: DispatchStatus): Observable<AllocationView> {
    return this.http.patch<AllocationView>(`${API_BASE_URL}/admin/allocations/${id}/status`, {
      dispatchStatus,
    });
  }

  static extractError(err: unknown, fallback = 'Request failed'): string {
    if (err instanceof HttpErrorResponse) {
      const body = err.error as { message?: string; fieldErrors?: Record<string, string> } | null;
      if (body?.fieldErrors) {
        const firstFieldMsg = Object.values(body.fieldErrors)[0];
        if (firstFieldMsg) return firstFieldMsg;
      }
      if (body?.message) return body.message;
      if (err.status === 0) return 'Cannot reach backend API (is Spring Boot running on port 8080?)';
    }
    return fallback;
  }
}

