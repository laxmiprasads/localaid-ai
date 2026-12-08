import { CommonModule } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { ApiService } from '../../core/api.service';
import { formatLabel, percentOf } from '../../core/formatters';
import {
  AllocationView,
  CoordinationPlan,
  DispatchStatus,
  IncidentSummary,
  RecommendationView,
  Severity,
  VerificationStatus,
  WaterResource,
} from '../../core/models';
import { MapLine, MapMarker, MapViewComponent } from '../../shared/map-view.component';

const SEVERITY_RANK: Record<Severity, number> = {
  LOW: 1,
  MEDIUM: 2,
  HIGH: 3,
  CRITICAL: 4,
};

@Component({
  selector: 'app-admin-dashboard',
  standalone: true,
  imports: [CommonModule, MapViewComponent],
  template: `
    <div class="page-container stack-md">
      <div class="page-header">
        <div>
          <h1 class="page-title">Administrator Operations Console</h1>
          <p class="page-subtitle">
            Prioritize critical outages, enforce safety holds, and approve scarce water dispatches.
          </p>
        </div>
        <div class="chip-row">
          <button
            type="button"
            class="btn btn-primary btn-sm"
            (click)="generateAiPlan()"
            [disabled]="generatingPlan()"
          >
            {{ generatingPlan() ? 'Running Multi-Agent Planner...' : 'Generate AI Allocation Plan' }}
          </button>
          <button type="button" class="btn btn-secondary btn-sm" (click)="refreshAll()">Refresh Operations</button>
        </div>
      </div>

      @if (errorMessage()) {
        <div class="alert alert-error">{{ errorMessage() }}</div>
      }
      @if (successMessage()) {
        <div class="alert alert-success">{{ successMessage() }}</div>
      }

      <div class="kpi-grid">
        <div class="kpi-card">
          <div class="kpi-label">Active Incidents</div>
          <div class="kpi-value">{{ openIncidentCount() }}</div>
          <div class="kpi-meta">{{ totalDemandRemaining() | number }} L remaining demand</div>
        </div>
        <div class="kpi-card kpi-card-danger">
          <div class="kpi-label">Safety Holds</div>
          <div class="kpi-value">{{ safetyHoldCount() }}</div>
          <div class="kpi-meta">Requires human verification</div>
        </div>
        <div class="kpi-card kpi-card-warning">
          <div class="kpi-label">Pending Proposals</div>
          <div class="kpi-value">{{ pendingProposalCount() }}</div>
          <div class="kpi-meta">{{ allocations().length }} approved dispatches</div>
        </div>
        <div class="kpi-card kpi-card-success">
          <div class="kpi-label">Available Supply</div>
          <div class="kpi-value">{{ totalAvailableSupply() | number }} L</div>
          <div class="kpi-meta">Across {{ resources().length }} registered sources</div>
        </div>
      </div>

      <div class="card stack-sm">
        <div class="row-between">
          <h2 class="card-title" style="margin: 0;">Live Utility &amp; Allocation Map</h2>
          <div class="legend-row">
            <span class="legend-item"><span class="legend-dot" style="background: #dc2626;"></span>Critical / Safety Hold</span>
            <span class="legend-item"><span class="legend-dot" style="background: #ea580c;"></span>High / Open Incident</span>
            <span class="legend-item"><span class="legend-dot" style="background: #0b6e99;"></span>Water Supply</span>
            <span class="legend-item"><span class="legend-dot" style="background: #d97706;"></span>Proposed Route</span>
            <span class="legend-item"><span class="legend-dot" style="background: #16a34a;"></span>Approved Dispatch</span>
          </div>
        </div>
        <app-map-view [markers]="mapMarkers()" [lines]="mapLines()" height="400px" />
      </div>

      <div class="admin-grid-2">
        <div class="stack-md">
          @if (plan(); as currentPlan) {
            <div class="card stack-sm">
              <div class="row-between">
                <h2 class="card-title" style="margin: 0;">AI Coordination Brief &amp; Recommendations</h2>
                @if (currentPlan.batchId) {
                  <span
                    class="badge"
                    [class.badge-info]="currentPlan.sourceMode === 'GEMINI_LANGGRAPH'"
                    [class.badge-warning]="currentPlan.sourceMode === 'HEURISTIC_FALLBACK'"
                  >
                    {{ formatLabel(currentPlan.sourceMode) }}
                  </span>
                }
              </div>

              <p style="margin: 0; font-size: 0.94rem;">{{ currentPlan.executiveSummary }}</p>

              @if (currentPlan.agentTrace.length > 0) {
                <div class="chip-row">
                  @for (step of currentPlan.agentTrace; track step) {
                    <span class="pipeline-chip">{{ step }}</span>
                  }
                </div>
              }

              @for (notice of currentPlan.safetyNotices; track notice) {
                <div class="alert alert-warning">{{ notice }}</div>
              }
              @for (alert of currentPlan.shortfallAlerts; track alert) {
                <div class="alert alert-error">{{ alert }}</div>
              }

              @if (sortedRecommendations().length > 0) {
                <div class="stack-sm">
                  @for (rec of sortedRecommendations(); track rec.id) {
                    <div
                      class="list-item stack-sm"
                      [ngClass]="priorityCardClass(effectiveRecSeverity(rec))"
                    >
                      <div class="row-between">
                        <div>
                          <strong>{{ rec.resourceName }} &rarr; #{{ rec.incidentId }} {{ rec.incidentTitle }}</strong>
                          <div class="muted">
                            Proposed: <strong>{{ rec.recommendedLiters | number }} L</strong> &bull;
                            {{ rec.distanceKm | number: '1.1-2' }} km &bull;
                            Priority {{ rec.priorityScore }} &bull;
                            Stock: {{ rec.resourceAvailableLiters | number }} L
                          </div>
                        </div>
                        <div class="chip-row">
                          <span class="badge" [ngClass]="priorityBadgeClass(effectiveRecSeverity(rec))">
                            {{ formatLabel(effectiveRecSeverity(rec)) }} Priority
                          </span>
                          @if (rec.safetyFlags) {
                            <span class="badge badge-danger">{{ formatLabel(rec.safetyFlags) }}</span>
                          }
                          <span
                            class="badge"
                            [class.badge-warning]="rec.status === 'PENDING'"
                            [class.badge-success]="rec.status === 'APPROVED'"
                            [class.badge-danger]="rec.status === 'REJECTED' || rec.status === 'SUPERSEDED'"
                          >
                            {{ formatLabel(rec.status) }}
                          </span>
                        </div>
                      </div>

                      <div style="font-size: 0.86rem; color: var(--text-secondary);">
                        {{ rec.aiReasoning }}
                      </div>

                      @if (blockedByHigherPriority(rec); as blocker) {
                        <div class="alert alert-warning" style="padding: 0.45rem 0.7rem; font-size: 0.82rem;">
                          Limited water supply: approve or reject higher-priority Incident #{{ blocker.incidentId }} first.
                        </div>
                      }

                      @if (rec.status === 'PENDING') {
                        <div class="chip-row">
                          <button
                            type="button"
                            class="btn btn-primary btn-sm"
                            (click)="approve(rec)"
                            [disabled]="
                              rec.incidentRequiresHumanVerification ||
                              !!blockedByHigherPriority(rec) ||
                              actingRecId() === rec.id
                            "
                          >
                            @if (rec.incidentRequiresHumanVerification) {
                              Blocked: Verify Incident Safety First
                            } @else if (blockedByHigherPriority(rec)) {
                              Approve Higher Priority First
                            } @else {
                              Approve &amp; Lock Capacity
                            }
                          </button>
                          <button
                            type="button"
                            class="btn btn-secondary btn-sm"
                            (click)="reject(rec)"
                            [disabled]="actingRecId() === rec.id"
                          >
                            Reject
                          </button>
                        </div>
                      }
                    </div>
                  }
                </div>
              }
            </div>
          }

          <div class="card stack-sm">
            <h2 class="card-title" style="margin: 0;">Approved Dispatches ({{ allocations().length }})</h2>
            @if (allocations().length === 0) {
              <p class="muted" style="margin: 0;">No allocations approved yet.</p>
            } @else {
              @for (alloc of allocations(); track alloc.id) {
                <div class="list-item list-item-success row-between">
                  <div>
                    <strong>{{ alloc.resourceName }} &rarr; #{{ alloc.incidentId }} {{ alloc.incidentTitle }}</strong>
                    <div class="muted">
                      {{ alloc.allocatedLiters | number }} L &bull; Approved by {{ alloc.approvedByName }}
                    </div>
                  </div>
                  <div class="chip-row">
                    <span class="badge badge-success">{{ formatLabel(alloc.dispatchStatus) }}</span>
                    @if (alloc.dispatchStatus === 'APPROVED') {
                      <button type="button" class="btn btn-secondary btn-sm" (click)="setDispatch(alloc, 'IN_TRANSIT')">
                        Mark In Transit
                      </button>
                    }
                    @if (alloc.dispatchStatus === 'IN_TRANSIT' || alloc.dispatchStatus === 'APPROVED') {
                      <button type="button" class="btn btn-primary btn-sm" (click)="setDispatch(alloc, 'DELIVERED')">
                        Mark Delivered
                      </button>
                    }
                  </div>
                </div>
              }
            }
          </div>
        </div>

        <div class="stack-md">
          <div class="card stack-sm">
            <h2 class="card-title" style="margin: 0;">Active Incidents ({{ sortedIncidents().length }})</h2>
            @if (sortedIncidents().length === 0) {
              <p class="muted" style="margin: 0;">No incidents recorded yet.</p>
            } @else {
              @for (inc of sortedIncidents(); track inc.id) {
                <div
                  class="list-item stack-sm"
                  [ngClass]="
                    inc.status === 'RESOLVED' || inc.status === 'ALLOCATED'
                      ? 'list-item-success'
                      : priorityCardClass(inc.severity)
                  "
                >
                  <div class="row-between">
                    <div>
                      <strong>#{{ inc.id }} {{ inc.title }}</strong>
                      <div class="muted">
                        {{ formatLabel(inc.primaryType) }} &bull;
                        Reports: {{ inc.reportCount }} &bull; Affected: {{ inc.estimatedAffectedPeople }}
                      </div>
                    </div>
                    <div class="chip-row">
                      <span class="badge" [ngClass]="priorityBadgeClass(inc.severity)">
                        {{ formatLabel(inc.severity) }} Priority
                      </span>
                      @if (inc.requiresHumanVerification) {
                        <span class="badge badge-danger">Human Safety Verification Required</span>
                      }
                      <span
                        class="badge"
                        [class.badge-success]="inc.verificationStatus === 'VERIFIED'"
                        [class.badge-danger]="inc.verificationStatus === 'FLAGGED_SAFETY_HOLD'"
                        [class.badge-warning]="inc.verificationStatus === 'UNVERIFIED'"
                        [class.badge-neutral]="inc.verificationStatus === 'DISMISSED'"
                      >
                        {{ formatLabel(inc.verificationStatus) }}
                      </span>
                      <span class="badge badge-info">{{ formatLabel(inc.status) }}</span>
                    </div>
                  </div>

                  <div>
                    <div class="row-between muted" style="font-size: 0.78rem; margin-bottom: 0.25rem;">
                      <span>Fulfillment: {{ inc.allocatedLiters | number }} / {{ inc.estimatedDemandLiters | number }} L</span>
                      <span>{{ percentOf(inc.allocatedLiters, inc.estimatedDemandLiters) }}%</span>
                    </div>
                    <div class="progress-track">
                      <div
                        class="progress-fill progress-fill-success"
                        [style.width.%]="percentOf(inc.allocatedLiters, inc.estimatedDemandLiters)"
                      ></div>
                    </div>
                  </div>

                  <div class="chip-row">
                    @if (inc.verificationStatus !== 'VERIFIED') {
                      <button type="button" class="btn btn-primary btn-sm" (click)="verify(inc, 'VERIFIED')">
                        {{ inc.requiresHumanVerification ? 'Confirm Human Safety Check &amp; Verify' : 'Mark Verified' }}
                      </button>
                    }
                    @if (inc.verificationStatus !== 'DISMISSED') {
                      <button type="button" class="btn btn-secondary btn-sm" (click)="verify(inc, 'DISMISSED')">
                        Dismiss Incident
                      </button>
                    }
                  </div>
                </div>
              }
            }
          </div>

          <div class="card stack-sm">
            <h2 class="card-title" style="margin: 0;">Registered Water Supply ({{ resources().length }})</h2>
            @if (resources().length === 0) {
              <p class="muted" style="margin: 0;">No water resources registered yet.</p>
            } @else {
              @for (res of resources(); track res.id) {
                <div class="list-item list-item-info stack-sm">
                  <div class="row-between">
                    <div>
                      <strong>{{ res.name }}</strong>
                      <div class="muted">
                        {{ res.providerName }} &bull; {{ formatLabel(res.resourceType) }} &bull;
                        {{ res.availableLiters | number }} / {{ res.totalCapacityLiters | number }} L
                      </div>
                    </div>
                    <div class="chip-row">
                      <span class="badge" [class.badge-success]="res.safetyVerified" [class.badge-warning]="!res.safetyVerified">
                        {{ res.safetyVerified ? 'Potable' : 'Unverified' }}
                      </span>
                      <span class="badge badge-info">{{ formatLabel(res.status) }}</span>
                    </div>
                  </div>
                  <div class="progress-track">
                    <div
                      class="progress-fill"
                      [style.width.%]="percentOf(res.availableLiters, res.totalCapacityLiters)"
                    ></div>
                  </div>
                </div>
              }
            }
          </div>
        </div>
      </div>
    </div>
  `,
})
export class AdminDashboardComponent implements OnInit {
  private readonly api = inject(ApiService);
  readonly formatLabel = formatLabel;
  readonly percentOf = percentOf;

  readonly incidents = signal<IncidentSummary[]>([]);
  readonly resources = signal<WaterResource[]>([]);
  readonly plan = signal<CoordinationPlan | null>(null);
  readonly allocations = signal<AllocationView[]>([]);
  readonly generatingPlan = signal(false);
  readonly actingRecId = signal<number | null>(null);
  readonly errorMessage = signal<string | null>(null);
  readonly successMessage = signal<string | null>(null);

  readonly openIncidentCount = computed(
    () => this.incidents().filter((i) => i.status === 'OPEN' || i.status === 'PARTIALLY_ALLOCATED').length
  );
  readonly safetyHoldCount = computed(
    () => this.incidents().filter((i) => i.requiresHumanVerification).length
  );
  readonly totalDemandRemaining = computed(() =>
    this.incidents().reduce((sum, i) => sum + i.remainingDemandLiters, 0)
  );
  readonly pendingProposalCount = computed(
    () => (this.plan()?.recommendations ?? []).filter((r) => r.status === 'PENDING').length
  );
  readonly totalAvailableSupply = computed(() =>
    this.resources()
      .filter((r) => r.status === 'AVAILABLE' || r.status === 'LOW_STOCK')
      .reduce((sum, r) => sum + r.availableLiters, 0)
  );

  readonly sortedIncidents = computed(() =>
    [...this.incidents()].sort((a, b) => {
      const aClosed = a.status === 'RESOLVED' || a.status === 'ALLOCATED' ? 1 : 0;
      const bClosed = b.status === 'RESOLVED' || b.status === 'ALLOCATED' ? 1 : 0;
      if (aClosed !== bClosed) return aClosed - bClosed;
      return SEVERITY_RANK[b.severity] - SEVERITY_RANK[a.severity];
    })
  );

  readonly sortedRecommendations = computed(() => {
    const recs = this.plan()?.recommendations ?? [];
    return [...recs].sort((a, b) => {
      const aPending = a.status === 'PENDING' ? 0 : 1;
      const bPending = b.status === 'PENDING' ? 0 : 1;
      if (aPending !== bPending) return aPending - bPending;
      const sevDiff =
        SEVERITY_RANK[this.effectiveRecSeverity(b)] - SEVERITY_RANK[this.effectiveRecSeverity(a)];
      if (sevDiff !== 0) return sevDiff;
      return b.priorityScore - a.priorityScore;
    });
  });

  readonly mapMarkers = computed<MapMarker[]>(() => {
    const incMarkers: MapMarker[] = this.incidents().map((i) => ({
      id: `inc-${i.id}`,
      lat: Number(i.latitude),
      lon: Number(i.longitude),
      color: i.requiresHumanVerification || i.severity === 'CRITICAL' ? '#dc2626' : '#ea580c',
      title: `#${i.id} ${i.title}`,
      subtitle: `${formatLabel(i.severity)} • ${i.remainingDemandLiters} L needed (${i.reportCount} reports)`,
    }));

    const resMarkers: MapMarker[] = this.resources().map((r) => ({
      id: `adm-res-${r.id}`,
      lat: Number(r.latitude),
      lon: Number(r.longitude),
      color: '#0b6e99',
      title: r.name,
      subtitle: `${r.availableLiters} L available • ${formatLabel(r.status)}`,
    }));

    return [...incMarkers, ...resMarkers];
  });

  readonly mapLines = computed<MapLine[]>(() => {
    const pendingLines: MapLine[] = (this.plan()?.recommendations ?? [])
      .filter((r) => r.status === 'PENDING')
      .map((r) => ({
        fromLat: Number(r.resourceLatitude),
        fromLon: Number(r.resourceLongitude),
        toLat: Number(r.incidentLatitude),
        toLon: Number(r.incidentLongitude),
        color: '#d97706',
        dashed: true,
        label: `Proposed: ${r.recommendedLiters} L (${r.resourceName} → #${r.incidentId})`,
      }));

    const approvedLines: MapLine[] = this.allocations()
      .filter((a) => a.dispatchStatus !== 'CANCELLED')
      .map((a) => ({
        fromLat: Number(a.resourceLatitude),
        fromLon: Number(a.resourceLongitude),
        toLat: Number(a.incidentLatitude),
        toLon: Number(a.incidentLongitude),
        color: '#16a34a',
        dashed: false,
        label: `Approved: ${a.allocatedLiters} L (${a.resourceName} → #${a.incidentId})`,
      }));

    return [...pendingLines, ...approvedLines];
  });

  ngOnInit(): void {
    this.refreshAll();
  }

  effectiveRecSeverity(rec: RecommendationView): Severity {
    if (rec.incidentSeverity) return rec.incidentSeverity;
    if (rec.priorityScore >= 90) return 'CRITICAL';
    if (rec.priorityScore >= 70) return 'HIGH';
    if (rec.priorityScore >= 50) return 'MEDIUM';
    return 'LOW';
  }

  priorityCardClass(severity: Severity): string {
    switch (severity) {
      case 'CRITICAL':
        return 'priority-card-critical';
      case 'HIGH':
        return 'priority-card-high';
      case 'MEDIUM':
        return 'priority-card-medium';
      default:
        return 'priority-card-low';
    }
  }

  priorityBadgeClass(severity: Severity): string {
    switch (severity) {
      case 'CRITICAL':
        return 'badge-critical';
      case 'HIGH':
        return 'badge-high';
      case 'MEDIUM':
        return 'badge-medium';
      default:
        return 'badge-low';
    }
  }

  blockedByHigherPriority(rec: RecommendationView): RecommendationView | null {
    if (rec.status !== 'PENDING') return null;
    const allPendingForResource = (this.plan()?.recommendations ?? []).filter(
      (r) => r.status === 'PENDING' && r.resourceId === rec.resourceId
    );
    const totalPending = allPendingForResource.reduce((sum, r) => sum + r.recommendedLiters, 0);
    if (rec.resourceAvailableLiters >= totalPending) {
      return null;
    }

    const targetSev = SEVERITY_RANK[this.effectiveRecSeverity(rec)];
    return (
      allPendingForResource.find((other) => {
        if (other.id === rec.id || other.incidentRequiresHumanVerification) {
          return false;
        }
        const otherSev = SEVERITY_RANK[this.effectiveRecSeverity(other)];
        return otherSev > targetSev || (otherSev === targetSev && other.priorityScore > rec.priorityScore);
      }) ?? null
    );
  }

  refreshAll(): void {
    this.api.getAdminIncidents().subscribe({
      next: (rows) => this.incidents.set(rows),
      error: (err) => this.errorMessage.set(ApiService.extractError(err, 'Failed to load incidents')),
    });
    this.api.getAdminResources().subscribe({
      next: (rows) => this.resources.set(rows),
      error: (err) => this.errorMessage.set(ApiService.extractError(err, 'Failed to load resources')),
    });
    this.api.getLatestCoordinationPlan().subscribe({
      next: (p) => this.plan.set(p),
      error: (err) => this.errorMessage.set(ApiService.extractError(err, 'Failed to load latest plan')),
    });
    this.api.getAllocations().subscribe({
      next: (rows) => this.allocations.set(rows),
      error: (err) => this.errorMessage.set(ApiService.extractError(err, 'Failed to load allocations')),
    });
  }

  generateAiPlan(): void {
    this.errorMessage.set(null);
    this.successMessage.set(null);
    this.generatingPlan.set(true);

    this.api.generateCoordinationPlan().subscribe({
      next: (p) => {
        this.generatingPlan.set(false);
        this.plan.set(p);
        this.successMessage.set(
          `Generated ${p.recommendations.length} recommendation(s) via ${formatLabel(p.sourceMode)}.`
        );
      },
      error: (err) => {
        this.generatingPlan.set(false);
        this.errorMessage.set(ApiService.extractError(err, 'Failed to generate AI plan'));
      },
    });
  }

  approve(rec: RecommendationView): void {
    this.errorMessage.set(null);
    this.successMessage.set(null);
    this.actingRecId.set(rec.id);

    this.api.approveRecommendation(rec.id).subscribe({
      next: (alloc) => {
        this.actingRecId.set(null);
        this.successMessage.set(
          `Approved ${alloc.allocatedLiters} L from ${alloc.resourceName} to Incident #${alloc.incidentId}.`
        );
        this.refreshAll();
      },
      error: (err) => {
        this.actingRecId.set(null);
        this.errorMessage.set(ApiService.extractError(err, 'Approval failed'));
        this.refreshAll();
      },
    });
  }

  reject(rec: RecommendationView): void {
    this.errorMessage.set(null);
    this.successMessage.set(null);
    this.actingRecId.set(rec.id);

    this.api.rejectRecommendation(rec.id).subscribe({
      next: () => {
        this.actingRecId.set(null);
        this.successMessage.set(`Rejected recommendation #${rec.id}.`);
        this.refreshAll();
      },
      error: (err) => {
        this.actingRecId.set(null);
        this.errorMessage.set(ApiService.extractError(err, 'Rejection failed'));
      },
    });
  }

  verify(incident: IncidentSummary, status: VerificationStatus): void {
    this.errorMessage.set(null);
    this.successMessage.set(null);
    this.api.verifyIncident(incident.id, status).subscribe({
      next: (updated) => {
        this.successMessage.set(
          `Incident #${updated.id} updated to ${formatLabel(updated.verificationStatus)}.`
        );
        this.refreshAll();
      },
      error: (err) => this.errorMessage.set(ApiService.extractError(err, 'Verification update failed')),
    });
  }

  setDispatch(alloc: AllocationView, dispatchStatus: DispatchStatus): void {
    this.errorMessage.set(null);
    this.api.updateDispatchStatus(alloc.id, dispatchStatus).subscribe({
      next: () => {
        this.successMessage.set(`Dispatch #${alloc.id} marked ${formatLabel(dispatchStatus)}.`);
        this.refreshAll();
      },
      error: (err) => this.errorMessage.set(ApiService.extractError(err, 'Failed to update dispatch status')),
    });
  }
}
