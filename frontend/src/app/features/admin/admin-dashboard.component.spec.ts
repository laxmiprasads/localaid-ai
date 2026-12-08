import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { ApiService } from '../../core/api.service';
import { AdminDashboardComponent } from './admin-dashboard.component';

describe('AdminDashboardComponent', () => {
  const mockPlan = {
    batchId: 'batch-1',
    executiveSummary: 'Prioritize Maple School contamination hold after verification.',
    dispatchSequenceNotes: ['Verify Incident #2, then dispatch Depot #10.'],
    shortfallAlerts: [],
    safetyNotices: ['Incident #2 requires Administrator human safety verification before dispatch.'],
    agentTrace: ['Resource Discovery Agent', 'Resource Matching Agent', 'Coordination Agent'],
    sourceMode: 'GEMINI_LANGGRAPH' as const,
    createdAt: '2026-12-08T06:00:00Z',
    recommendations: [
      {
        id: 101,
        batchId: 'batch-1',
        incidentId: 2,
        incidentTitle: 'Suspected Water Contamination - Maple School',
        incidentLatitude: 12.9716,
        incidentLongitude: 77.5946,
        incidentRequiresHumanVerification: true,
        resourceId: 10,
        resourceName: 'Central Bottled Depot',
        resourceLatitude: 12.9725,
        resourceLongitude: 77.5955,
        resourceAvailableLiters: 4000,
        recommendedLiters: 1200,
        distanceKm: 0.14,
        priorityScore: 92,
        aiReasoning: 'Verified potable bottled supply close to incident.',
        safetyFlags: 'HUMAN_SAFETY_VERIFICATION_REQUIRED',
        sourceMode: 'GEMINI_LANGGRAPH' as const,
        status: 'PENDING' as const,
        createdAt: '2026-12-08T06:00:00Z',
      },
    ],
  };

  it('loads operations and disables approval while human safety verification is pending', async () => {
    const apiSpy = {
      getAdminIncidents: vi.fn().mockReturnValue(of([])),
      getAdminResources: vi.fn().mockReturnValue(of([])),
      getLatestCoordinationPlan: vi.fn().mockReturnValue(of(mockPlan)),
      getAllocations: vi.fn().mockReturnValue(of([])),
      generateCoordinationPlan: vi.fn().mockReturnValue(of(mockPlan)),
    };

    await TestBed.configureTestingModule({
      imports: [AdminDashboardComponent],
      providers: [{ provide: ApiService, useValue: apiSpy }],
    }).compileComponents();

    const fixture = TestBed.createComponent(AdminDashboardComponent);
    fixture.detectChanges();
    await fixture.whenStable();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Prioritize Maple School contamination hold');
    expect(el.textContent).toContain('Blocked: Verify Incident Safety First');

    const approveBtn = Array.from(el.querySelectorAll('button')).find((b) =>
      b.textContent?.includes('Blocked: Verify Incident Safety First')
    );
    expect(approveBtn?.disabled).toBe(true);
  });

  it('blocks approving low priority task when shared resource supply is scarce', async () => {
    const scarcePlan = {
      ...mockPlan,
      safetyNotices: [],
      recommendations: [
        {
          ...mockPlan.recommendations[0],
          id: 201,
          incidentId: 5,
          incidentTitle: 'High Priority Hospital Outage',
          incidentSeverity: 'HIGH' as const,
          incidentRequiresHumanVerification: false,
          resourceId: 10,
          resourceAvailableLiters: 3200,
          recommendedLiters: 3000,
          priorityScore: 88,
          safetyFlags: null,
        },
        {
          ...mockPlan.recommendations[0],
          id: 202,
          incidentId: 6,
          incidentTitle: 'Low Priority Pressure Drop',
          incidentSeverity: 'LOW' as const,
          incidentRequiresHumanVerification: false,
          resourceId: 10,
          resourceAvailableLiters: 3200,
          recommendedLiters: 1000,
          priorityScore: 45,
          safetyFlags: null,
        },
      ],
    };

    const apiSpy = {
      getAdminIncidents: vi.fn().mockReturnValue(of([])),
      getAdminResources: vi.fn().mockReturnValue(of([])),
      getLatestCoordinationPlan: vi.fn().mockReturnValue(of(scarcePlan)),
      getAllocations: vi.fn().mockReturnValue(of([])),
      generateCoordinationPlan: vi.fn().mockReturnValue(of(scarcePlan)),
    };

    await TestBed.configureTestingModule({
      imports: [AdminDashboardComponent],
      providers: [{ provide: ApiService, useValue: apiSpy }],
    }).compileComponents();

    const fixture = TestBed.createComponent(AdminDashboardComponent);
    fixture.detectChanges();
    await fixture.whenStable();

    const el = fixture.nativeElement as HTMLElement;
    const buttons = Array.from(el.querySelectorAll('button'));
    const highApproveBtn = buttons.find((b) => b.textContent?.includes('Approve & Lock Capacity'));
    const lowBlockedBtn = buttons.find((b) => b.textContent?.includes('Approve Higher Priority First'));

    expect(highApproveBtn?.disabled).toBe(false);
    expect(lowBlockedBtn?.disabled).toBe(true);
  });
});
