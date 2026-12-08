import { CommonModule } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../../core/api.service';
import { formatLabel, percentOf } from '../../core/formatters';
import { GeolocationService, LocationSearchResult } from '../../core/geolocation.service';
import { ResourceStatus, ResourceType, WaterResource } from '../../core/models';
import { LocationPickerComponent } from '../../shared/location-picker.component';
import { MapMarker, MapViewComponent } from '../../shared/map-view.component';

@Component({
  selector: 'app-provider-dashboard',
  standalone: true,
  imports: [CommonModule, FormsModule, MapViewComponent, LocationPickerComponent],
  template: `
    <div class="page-container stack-md">
      <div class="page-header">
        <div>
          <h1 class="page-title">Resource Provider Inventory</h1>
          <p class="page-subtitle">
            Register water tankers, static tanks, or depots and keep available capacity current.
          </p>
        </div>
        <button type="button" class="btn btn-secondary btn-sm" (click)="loadResources()">Refresh Inventory</button>
      </div>

      @if (errorMessage()) {
        <div class="alert alert-error">{{ errorMessage() }}</div>
      }
      @if (successMessage()) {
        <div class="alert alert-success">{{ successMessage() }}</div>
      }

      <div class="kpi-grid-3">
        <div class="kpi-card">
          <div class="kpi-label">Registered Assets</div>
          <div class="kpi-value">{{ resources().length }}</div>
          <div class="kpi-meta">{{ activeCount() }} currently available</div>
        </div>
        <div class="kpi-card kpi-card-success">
          <div class="kpi-label">Available Supply</div>
          <div class="kpi-value">{{ totalAvailableLiters() | number }} L</div>
          <div class="kpi-meta">Ready for dispatch</div>
        </div>
        <div class="kpi-card kpi-card-warning">
          <div class="kpi-label">Total Capacity</div>
          <div class="kpi-value">{{ totalCapacityLitersSum() | number }} L</div>
          <div class="kpi-meta">{{ percentOf(totalAvailableLiters(), totalCapacityLitersSum()) }}% remaining</div>
        </div>
      </div>

      <div class="workspace-grid">
        <div class="card stack-sm">
          <h2 class="card-title" style="margin: 0;">Register Water Resource</h2>

          <form class="stack-sm" (ngSubmit)="createResource()">
            <div class="form-field">
              <label for="name">Resource Name</label>
              <input id="name" name="name" type="text" required [(ngModel)]="name" placeholder="e.g. East Ward Tanker #3" />
            </div>

            <div class="form-field">
              <label for="resourceType">Resource Type</label>
              <select id="resourceType" name="resourceType" [(ngModel)]="resourceType">
                <option value="WATER_TANKER">Water Tanker</option>
                <option value="STATIC_TANK">Static Water Tank</option>
                <option value="BOTTLED_DEPOT">Bottled Water Depot</option>
                <option value="BOREHOLE">Borehole</option>
              </select>
            </div>

            <app-location-picker
              [locating]="locating()"
              [selectedLabel]="selectedLocationLabel()"
              [badgeText]="locationBadgeText()"
              (useCurrentRequested)="useCurrentLocation(false)"
              (locationSelected)="onSearchLocationSelected($event)"
            />

            <div class="form-row-2">
              <div class="form-field">
                <label for="totalCapacity">Total Capacity (L)</label>
                <input id="totalCapacity" name="totalCapacity" type="number" min="1" required [(ngModel)]="totalCapacityLiters" />
              </div>
              <div class="form-field">
                <label for="availableLiters">Available Now (L)</label>
                <input id="availableLiters" name="availableLiters" type="number" min="0" required [(ngModel)]="availableLiters" />
              </div>
            </div>

            <label style="display: flex; align-items: center; gap: 0.5rem; font-size: 0.88rem; cursor: pointer;">
              <input type="checkbox" name="safetyVerified" [(ngModel)]="safetyVerified" style="width: auto;" />
              Potable &amp; safety-verified water supply
            </label>

            <button class="btn btn-primary" type="submit" [disabled]="submitting()">
              {{ submitting() ? 'Registering...' : 'Register Water Resource' }}
            </button>
          </form>
        </div>

        <div class="stack-md">
          <div class="card stack-sm">
            <div class="row-between">
              <h2 class="card-title" style="margin: 0;">Resource Locations</h2>
              <div class="legend-row">
                <span class="legend-item"><span class="legend-dot" style="background: #0b6e99;"></span>Available</span>
                <span class="legend-item"><span class="legend-dot" style="background: #64748b;"></span>Unavailable / Dispatched</span>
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
            <h2 class="card-title" style="margin: 0;">Registered Resources ({{ resources().length }})</h2>
            @if (resources().length === 0) {
              <p class="muted" style="margin: 0;">No resources registered yet.</p>
            } @else {
              @for (res of resources(); track res.id) {
                <div class="list-item list-item-info stack-sm">
                  <div class="row-between">
                    <div>
                      <strong>{{ res.name }}</strong>
                      <div class="muted">
                        {{ formatLabel(res.resourceType) }} &bull;
                        {{ res.availableLiters | number }} / {{ res.totalCapacityLiters | number }} L available
                      </div>
                    </div>
                    <div class="chip-row">
                      <span class="badge" [class.badge-success]="res.safetyVerified" [class.badge-warning]="!res.safetyVerified">
                        {{ res.safetyVerified ? 'Potable Verified' : 'Unverified Source' }}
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

                  <div class="chip-row">
                    <button
                      type="button"
                      class="btn btn-secondary btn-sm"
                      (click)="setStatus(res, res.status === 'AVAILABLE' ? 'UNAVAILABLE' : 'AVAILABLE')"
                      [disabled]="res.status !== 'AVAILABLE' && res.availableLiters === 0"
                    >
                      {{ res.status === 'AVAILABLE' ? 'Mark Unavailable' : 'Mark Available' }}
                    </button>
                    <button
                      type="button"
                      class="btn btn-secondary btn-sm"
                      (click)="refillToFull(res)"
                      [disabled]="res.availableLiters === res.totalCapacityLiters"
                    >
                      Refill to {{ res.totalCapacityLiters | number }} L
                    </button>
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
export class ProviderDashboardComponent implements OnInit {
  private readonly api = inject(ApiService);
  private readonly geolocation = inject(GeolocationService);
  readonly formatLabel = formatLabel;
  readonly percentOf = percentOf;

  name = '';
  resourceType: ResourceType = 'WATER_TANKER';
  latitude = 12.974;
  longitude = 77.598;
  totalCapacityLiters = 10000;
  availableLiters = 10000;
  safetyVerified = true;

  readonly mapCenterLat = signal(12.974);
  readonly mapCenterLon = signal(77.598);
  readonly selectedLocationLabel = signal<string | null>('Location pinned on map');
  readonly locationBadgeText = signal('Default / Map Pin');
  readonly locating = signal(false);
  readonly submitting = signal(false);
  readonly errorMessage = signal<string | null>(null);
  readonly successMessage = signal<string | null>(null);
  readonly resources = signal<WaterResource[]>([]);

  readonly activeCount = computed(
    () => this.resources().filter((r) => r.status === 'AVAILABLE' || r.status === 'LOW_STOCK').length
  );
  readonly totalAvailableLiters = computed(() =>
    this.resources().reduce((sum, r) => sum + r.availableLiters, 0)
  );
  readonly totalCapacityLitersSum = computed(() =>
    this.resources().reduce((sum, r) => sum + r.totalCapacityLiters, 0)
  );

  readonly mapMarkers = computed<MapMarker[]>(() =>
    this.resources().map((r) => ({
      id: `prov-res-${r.id}`,
      lat: Number(r.latitude),
      lon: Number(r.longitude),
      color: r.status === 'AVAILABLE' ? '#0b6e99' : '#64748b',
      title: r.name,
      subtitle: `${r.availableLiters} / ${r.totalCapacityLiters} L • ${formatLabel(r.status)}`,
    }))
  );

  ngOnInit(): void {
    this.loadResources();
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
  }

  onMapPicked(coords: { lat: number; lon: number }): void {
    this.latitude = coords.lat;
    this.longitude = coords.lon;
    this.selectedLocationLabel.set('Custom pin selected on map');
    this.locationBadgeText.set('Map Pin');
  }

  loadResources(): void {
    this.api.getMyResources().subscribe({
      next: (rows) => this.resources.set(rows),
      error: (err) => this.errorMessage.set(ApiService.extractError(err, 'Failed to load resources')),
    });
  }

  createResource(): void {
    this.errorMessage.set(null);
    this.successMessage.set(null);
    this.submitting.set(true);

    this.api
      .createResource({
        name: this.name,
        resourceType: this.resourceType,
        latitude: this.latitude,
        longitude: this.longitude,
        totalCapacityLiters: this.totalCapacityLiters,
        availableLiters: this.availableLiters,
        safetyVerified: this.safetyVerified,
      })
      .subscribe({
        next: (created) => {
          this.submitting.set(false);
          this.successMessage.set(`Registered "${created.name}" (${created.availableLiters} L available).`);
          this.name = '';
          this.loadResources();
        },
        error: (err) => {
          this.submitting.set(false);
          this.errorMessage.set(ApiService.extractError(err, 'Failed to register resource'));
        },
      });
  }

  setStatus(resource: WaterResource, status: ResourceStatus): void {
    this.errorMessage.set(null);
    this.api.updateResource(resource.id, { status }).subscribe({
      next: () => this.loadResources(),
      error: (err) => this.errorMessage.set(ApiService.extractError(err, 'Failed to update status')),
    });
  }

  refillToFull(resource: WaterResource): void {
    this.errorMessage.set(null);
    this.api
      .updateResource(resource.id, {
        availableLiters: resource.totalCapacityLiters,
        status: 'AVAILABLE',
      })
      .subscribe({
        next: () => {
          this.successMessage.set(`Refilled "${resource.name}" to ${resource.totalCapacityLiters} L.`);
          this.loadResources();
        },
        error: (err) => this.errorMessage.set(ApiService.extractError(err, 'Failed to refill resource')),
      });
  }
}
