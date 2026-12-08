import { CommonModule } from '@angular/common';
import { Component, EventEmitter, Input, Output, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { GeolocationService, LocationSearchResult } from '../core/geolocation.service';

@Component({
  selector: 'app-location-picker',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="stack-sm">
      <div class="row-between">
        <label for="locationSearchInput" style="font-size: 0.84rem; font-weight: 600; color: var(--text-secondary);">
          Search Location
        </label>
        <button
          type="button"
          class="btn btn-secondary btn-sm"
          (click)="useCurrentRequested.emit()"
          [disabled]="locating"
        >
          {{ locating ? 'Locating...' : 'Use Current Location' }}
        </button>
      </div>

      <div class="search-row">
        <input
          id="locationSearchInput"
          name="locationSearchInput"
          type="text"
          [(ngModel)]="query"
          (keydown.enter)="$event.preventDefault(); search()"
          placeholder="Search street, area, or city..."
        />
        <button
          type="button"
          class="btn btn-secondary btn-sm"
          (click)="search()"
          [disabled]="searching() || query.trim().length < 2"
        >
          {{ searching() ? '...' : 'Search' }}
        </button>
      </div>

      @if (searchError()) {
        <div class="alert alert-error" style="padding: 0.45rem 0.7rem; font-size: 0.82rem;">
          {{ searchError() }}
        </div>
      }

      @if (results().length > 0) {
        <div class="search-results">
          @for (item of results(); track item.displayName + item.lat + item.lon) {
            <button type="button" class="search-result-btn" (click)="selectResult(item)">
              {{ item.displayName }}
            </button>
          }
        </div>
      }

      <div class="list-item list-item-info row-between" style="padding: 0.55rem 0.75rem;">
        <span class="muted" style="overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 215px;">
          {{ selectedLabel || 'Location pinned on map' }}
        </span>
        <span class="badge badge-info">{{ badgeText }}</span>
      </div>
    </div>
  `,
  styles: [
    `
      .search-row {
        display: grid;
        grid-template-columns: 1fr auto;
        gap: 0.5rem;
      }
      .search-results {
        display: flex;
        flex-direction: column;
        border: 1px solid var(--border-color);
        border-radius: var(--radius-sm);
        background: var(--bg-surface);
        max-height: 190px;
        overflow-y: auto;
        box-shadow: var(--shadow-sm);
      }
      .search-result-btn {
        text-align: left;
        background: transparent;
        border: none;
        border-bottom: 1px solid var(--border-color);
        padding: 0.55rem 0.75rem;
        font: inherit;
        font-size: 0.84rem;
        color: var(--text-primary);
        cursor: pointer;
      }
      .search-result-btn:last-child {
        border-bottom: none;
      }
      .search-result-btn:hover {
        background: var(--brand-soft);
      }
    `,
  ],
})
export class LocationPickerComponent {
  private readonly geolocation = inject(GeolocationService);

  @Input() locating = false;
  @Input() selectedLabel: string | null = null;
  @Input() badgeText = 'Current GPS / Map Pin';

  @Output() locationSelected = new EventEmitter<LocationSearchResult>();
  @Output() useCurrentRequested = new EventEmitter<void>();

  query = '';
  readonly searching = signal(false);
  readonly searchError = signal<string | null>(null);
  readonly results = signal<LocationSearchResult[]>([]);

  search(): void {
    const trimmed = this.query.trim();
    if (trimmed.length < 2) return;

    this.searchError.set(null);
    this.searching.set(true);
    this.geolocation.searchLocations(trimmed).subscribe({
      next: (items) => {
        this.searching.set(false);
        this.results.set(items);
        if (items.length === 0) {
          this.searchError.set('No matching locations found. Try a broader area or click the map.');
        }
      },
      error: () => {
        this.searching.set(false);
        this.searchError.set('Location search unavailable right now. Click the map or use current GPS.');
      },
    });
  }

  selectResult(item: LocationSearchResult): void {
    this.results.set([]);
    this.searchError.set(null);
    this.query = item.displayName.split(',')[0]?.trim() ?? item.displayName;
    this.locationSelected.emit(item);
  }
}
