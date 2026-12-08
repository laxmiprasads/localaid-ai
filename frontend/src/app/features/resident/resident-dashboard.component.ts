import { CommonModule } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../../core/api.service';
import { formatLabel } from '../../core/formatters';
import { DisruptionType, NearbyResource, ResidentReport, Severity } from '../../core/models';
import { GeolocationService, LocationSearchResult } from '../../core/geolocation.service';
import { LocationPickerComponent } from '../../shared/location-picker.component';
import { MapMarker, MapViewComponent } from '../../shared/map-view.component';

@Component({
  selector: 'app-resident-dashboard',
  standalone: true,
  imports: [CommonModule, FormsModule, MapViewComponent, LocationPickerComponent],
  template: `
    <div class="page-container stack-md">
      <div class="page-header">
        <div>
          <h1 class="page-title">Resident Water Disruption Portal</h1>
          <p class="page-subtitle">
            Report water outages using your current location and find nearby verified safe water points.
          </p>
        </div>
        <button type="button" class="btn btn-secondary btn-sm" (click)="refreshAll()">Refresh Data</button>
      </div>

      @if (errorMessage()) {
        <div class="alert alert-error">{{ errorMessage() }}</div>
      }
      @if (successMessage()) {
        <div class="alert alert-success">{{ successMessage() }}</div>
      }

      <div class="kpi-grid-3">
        <div class="kpi-card">
          <div class="kpi-label">My Reports</div>
          <div class="kpi-value">{{ myReports().length }}</div>
          <div class="kpi-meta">Preserved &amp; tracked</div>
        </div>
        <div class="kpi-card kpi-card-warning">
          <div class="kpi-label">Safety Holds</div>
          <div class="kpi-value">{{ safetyHoldReportsCount() }}</div>
          <div class="kpi-meta">Under admin verification</div>
        </div>
        <div class="kpi-card kpi-card-success">
          <div class="kpi-label">Nearby Safe Sources</div>
          <div class="kpi-value">{{ nearbyResources().length }}</div>
          <div class="kpi-meta">Within 15 km radius</div>
        </div>
      </div>

      <div class="workspace-grid">
        <div class="card stack-sm">
          <h2 class="card-title" style="margin: 0;">Report a Water Disruption</h2>

          <form class="stack-sm" (ngSubmit)="submitReport()">
            <app-location-picker
              [locating]="locating()"
              [selectedLabel]="selectedLocationLabel()"
              [badgeText]="locationBadgeText()"
              (useCurrentRequested)="useCurrentLocation(false)"
              (locationSelected)="onSearchLocationSelected($event)"
            />

            <div class="form-field">
              <label for="addressLabel">Street / Landmark</label>
              <input id="addressLabel" name="addressLabel" type="text" [(ngModel)]="addressLabel" placeholder="e.g. Oak St & 4th Ave" />
            </div>

            <div class="form-row-2">
              <div class="form-field">
                <label for="disruptionType">Disruption Type</label>
                <select id="disruptionType" name="disruptionType" [(ngModel)]="disruptionType">
                  <option value="NO_WATER">No Water</option>
                  <option value="LOW_PRESSURE">Low Pressure</option>
                  <option value="PIPE_BURST">Pipe Burst</option>
                  <option value="CONTAMINATION">Contamination</option>
                </select>
              </div>
              <div class="form-field">
                <label for="severity">Severity</label>
                <select id="severity" name="severity" [(ngModel)]="severity">
                  <option value="LOW">Low</option>
                  <option value="MEDIUM">Medium</option>
                  <option value="HIGH">High</option>
                  <option value="CRITICAL">Critical</option>
                </select>
              </div>
            </div>

            <div class="form-field">
              <label for="affectedPeople">Estimated Affected People</label>
              <input id="affectedPeople" name="affectedPeople" type="number" min="1" required [(ngModel)]="affectedPeople" />
            </div>

            <div class="form-field">
              <label for="description">Details (optional)</label>
              <textarea id="description" name="description" rows="3" [(ngModel)]="description"
                placeholder="Describe outage duration, smell/color issues, or vulnerable facilities nearby"></textarea>
            </div>

            @if (disruptionType === 'CONTAMINATION') {
              <div class="alert alert-warning">
                Contamination reports are automatically placed on human safety verification hold before dispatch.
              </div>
            }

            <button class="btn btn-primary" type="submit" [disabled]="submitting()">
              {{ submitting() ? 'Submitting...' : 'Submit Disruption Report' }}
            </button>
          </form>
        </div>

        <div class="stack-md">
          <div class="card stack-sm">
            <div class="row-between">
              <h2 class="card-title" style="margin: 0;">Area Map</h2>
              <div class="legend-row">
                <span class="legend-item"><span class="legend-dot" style="background: #ea580c;"></span>Your Reports</span>
                <span class="legend-item"><span class="legend-dot" style="background: #dc2626;"></span>Safety Hold</span>
                <span class="legend-item"><span class="legend-dot" style="background: #0b6e99;"></span>Safe Water Sources</span>
              </div>
            </div>
            <app-map-view
              [selectable]="true"
              [centerLat]="mapCenterLat()"
              [centerLon]="mapCenterLon()"
              [selectedLat]="latitude"
              [selectedLon]="longitude"
              [markers]="mapMarkers()"
              (locationPicked)="onMapPicked($event)"
            />
          </div>

          <div class="card stack-sm">
            <h2 class="card-title" style="margin: 0;">My Submitted Reports ({{ myReports().length }})</h2>
            @if (myReports().length === 0) {
              <p class="muted" style="margin: 0;">No reports submitted yet.</p>
            } @else {
              @for (rep of myReports(); track rep.id) {
                <div
                  class="list-item stack-sm"
                  [class.list-item-danger]="rep.requiresHumanVerification"
                  [class.list-item-warning]="!rep.requiresHumanVerification"
                >
                  <div class="row-between">
                    <strong>{{ rep.incidentTitle || formatLabel(rep.disruptionType) }}</strong>
                    <div class="chip-row">
                      @if (rep.duplicate) {
                        <span class="badge badge-info">Linked to Incident #{{ rep.incidentId }}</span>
                      }
                      @if (rep.requiresHumanVerification) {
                        <span class="badge badge-danger">Safety Verification Hold</span>
                      }
                      <span class="badge badge-warning">{{ formatLabel(rep.incidentStatus || rep.status) }}</span>
                    </div>
                  </div>
                  <div class="muted">
                    {{ formatLabel(rep.disruptionType) }} &bull; Severity: {{ formatLabel(rep.severity) }} &bull; Affected: {{ rep.affectedPeople }}
                    @if (rep.addressLabel) { &bull; {{ rep.addressLabel }} }
                  </div>
                  @if (rep.description) {
                    <div style="font-size: 0.88rem;">{{ rep.description }}</div>
                  }
                </div>
              }
            }
          </div>

          <div class="card stack-sm">
            <h2 class="card-title" style="margin: 0;">Nearby Verified Safe Water Sources ({{ nearbyResources().length }})</h2>
            @if (nearbyResources().length === 0) {
              <p class="muted" style="margin: 0;">No verified safe water sources within 15 km right now.</p>
            } @else {
              @for (res of nearbyResources(); track res.id) {
                <div class="list-item list-item-success row-between">
                  <div>
                    <strong>{{ res.name }}</strong>
                    <div class="muted">
                      {{ formatLabel(res.resourceType) }} &bull; {{ res.availableLiters | number }} L available
                      @if (res.distanceKm !== null && res.distanceKm !== undefined) {
                        &bull; {{ res.distanceKm | number: '1.1-2' }} km away
                      }
                    </div>
                  </div>
                  <span class="badge badge-success">{{ formatLabel(res.status) }}</span>
                </div>
              }
            }
          </div>
        </div>
      </div>
    </div>
  `,
})
export class ResidentDashboardComponent implements OnInit {
  private readonly api = inject(ApiService);
  private readonly geolocation = inject(GeolocationService);
  readonly formatLabel = formatLabel;

  latitude = 12.9716;
  longitude = 77.5946;
  addressLabel = '';
  disruptionType: DisruptionType = 'NO_WATER';
  severity: Severity = 'MEDIUM';
  affectedPeople = 12;
  description = '';

  readonly mapCenterLat = signal(12.9716);
  readonly mapCenterLon = signal(77.5946);
  readonly selectedLocationLabel = signal<string | null>('Location pinned on map');
  readonly locationBadgeText = signal('Default / Map Pin');
  readonly locating = signal(false);
  readonly submitting = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly successMessage = signal<string | null>(null);
  readonly myReports = signal<ResidentReport[]>([]);
  readonly nearbyResources = signal<NearbyResource[]>([]);

  readonly safetyHoldReportsCount = computed(
    () => this.myReports().filter((r) => r.requiresHumanVerification).length
  );

  readonly mapMarkers = computed<MapMarker[]>(() => {
    const reportMarkers: MapMarker[] = this.myReports().map((r) => ({
      id: `rep-${r.id}`,
      lat: Number(r.latitude),
      lon: Number(r.longitude),
      color: r.requiresHumanVerification ? '#dc2626' : '#ea580c',
      title: r.incidentTitle || `Report #${r.id}`,
      subtitle: `${formatLabel(r.disruptionType)} (${formatLabel(r.severity)}) • ${formatLabel(r.incidentStatus ?? r.status)}`,
    }));

    const resourceMarkers: MapMarker[] = this.nearbyResources().map((res) => ({
      id: `res-${res.id}`,
      lat: Number(res.latitude),
      lon: Number(res.longitude),
      color: '#0b6e99',
      title: res.name,
      subtitle: `${formatLabel(res.resourceType)} • ${res.availableLiters} L available`,
    }));

    return [...reportMarkers, ...resourceMarkers];
  });

  ngOnInit(): void {
    this.refreshAll();
    void this.useCurrentLocation(true);
  }

  async useCurrentLocation(silent = false): Promise<void> {
    if (!silent) {
      this.errorMessage.set(null);
      this.successMessage.set(null);
    }
    this.locating.set(true);
    try {
      const coords = await this.geolocation.getCurrentLocation();
      this.latitude = coords.lat;
      this.longitude = coords.lon;
      this.mapCenterLat.set(coords.lat);
      this.mapCenterLon.set(coords.lon);
      this.selectedLocationLabel.set('Current device location');
      this.locationBadgeText.set('Current GPS');
      this.loadNearbyResources();
      if (!silent) {
        this.successMessage.set('Location updated from your current position.');
      }
    } catch (err) {
      if (!silent) {
        this.errorMessage.set(err instanceof Error ? err.message : 'Unable to detect current location.');
      }
    } finally {
      this.locating.set(false);
    }
  }

  onSearchLocationSelected(result: LocationSearchResult): void {
    this.latitude = result.lat;
    this.longitude = result.lon;
    this.mapCenterLat.set(result.lat);
    this.mapCenterLon.set(result.lon);
    const shortName = result.displayName.split(',').slice(0, 2).join(', ').trim();
    this.selectedLocationLabel.set(shortName || result.displayName);
    this.locationBadgeText.set('Searched Location');
    if (!this.addressLabel.trim()) {
      this.addressLabel = shortName;
    }
    this.loadNearbyResources();
  }

  onMapPicked(coords: { lat: number; lon: number }): void {
    this.latitude = coords.lat;
    this.longitude = coords.lon;
    this.selectedLocationLabel.set('Custom pin selected on map');
    this.locationBadgeText.set('Map Pin');
    this.loadNearbyResources();
  }

  refreshAll(): void {
    this.loadMyReports();
    this.loadNearbyResources();
  }

  submitReport(): void {
    this.errorMessage.set(null);
    this.successMessage.set(null);
    this.submitting.set(true);

    this.api
      .submitReport({
        latitude: this.latitude,
        longitude: this.longitude,
        addressLabel: this.addressLabel || undefined,
        disruptionType: this.disruptionType,
        severity: this.severity,
        affectedPeople: this.affectedPeople,
        description: this.description || undefined,
      })
      .subscribe({
        next: (created) => {
          this.submitting.set(false);
          const linkNote = created.duplicate
            ? `Linked as a corroborating report to existing Incident #${created.incidentId}.`
            : `Created new Incident #${created.incidentId}.`;
          const safetyNote = created.requiresHumanVerification
            ? ' Flagged for human safety verification.'
            : '';
          this.successMessage.set(`Report #${created.id} submitted. ${linkNote}${safetyNote}`);
          this.description = '';
          this.refreshAll();
        },
        error: (err) => {
          this.submitting.set(false);
          this.errorMessage.set(ApiService.extractError(err, 'Failed to submit report'));
        },
      });
  }

  private loadMyReports(): void {
    this.api.getMyReports().subscribe({
      next: (rows) => this.myReports.set(rows),
      error: (err) => this.errorMessage.set(ApiService.extractError(err, 'Failed to load reports')),
    });
  }

  private loadNearbyResources(): void {
    this.api.getNearbyResources(this.latitude, this.longitude, 15).subscribe({
      next: (rows) => this.nearbyResources.set(rows),
      error: (err) => this.errorMessage.set(ApiService.extractError(err, 'Failed to load nearby resources')),
    });
  }
}
