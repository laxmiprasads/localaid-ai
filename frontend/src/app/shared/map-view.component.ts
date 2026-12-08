import {
  AfterViewInit,
  Component,
  ElementRef,
  EventEmitter,
  Input,
  OnChanges,
  OnDestroy,
  Output,
  SimpleChanges,
  ViewChild,
} from '@angular/core';
import * as L from 'leaflet';

export interface MapMarker {
  id: string;
  lat: number;
  lon: number;
  color: string;
  title: string;
  subtitle?: string;
  radius?: number;
}

export interface MapLine {
  fromLat: number;
  fromLon: number;
  toLat: number;
  toLon: number;
  color: string;
  dashed?: boolean;
  label?: string;
}

@Component({
  selector: 'app-map-view',
  standalone: true,
  template: `
    <div class="map-shell">
      <div #mapContainer class="map-canvas" [style.height]="height"></div>
      @if (selectable) {
        <div class="map-hint">Click anywhere on the map to set location coordinates</div>
      }
    </div>
  `,
  styles: [
    `
      .map-shell {
        position: relative;
        border: 1px solid var(--border-color);
        border-radius: var(--radius-md);
        overflow: hidden;
        background: #e2e8f0;
      }
      .map-canvas {
        width: 100%;
        min-height: 320px;
      }
      .map-hint {
        padding: 0.45rem 0.75rem;
        font-size: 0.8rem;
        color: var(--text-secondary);
        background: #f8fafc;
        border-top: 1px solid var(--border-color);
      }
    `,
  ],
})
export class MapViewComponent implements AfterViewInit, OnChanges, OnDestroy {
  @ViewChild('mapContainer', { static: true }) private mapContainer!: ElementRef<HTMLDivElement>;

  @Input() centerLat = 12.9716;
  @Input() centerLon = 77.5946;
  @Input() zoom = 13;
  @Input() height = '440px';
  @Input() selectable = false;
  @Input() selectedLat: number | null = null;
  @Input() selectedLon: number | null = null;
  @Input() markers: MapMarker[] = [];
  @Input() lines: MapLine[] = [];

  @Output() locationPicked = new EventEmitter<{ lat: number; lon: number }>();

  private map: L.Map | null = null;
  private markerLayer = L.layerGroup();
  private lineLayer = L.layerGroup();
  private selectionLayer = L.layerGroup();

  ngAfterViewInit(): void {
    this.initMap();
  }

  ngOnChanges(changes: SimpleChanges): void {
    if (!this.map) return;

    if (changes['centerLat'] || changes['centerLon']) {
      this.map.setView([this.centerLat, this.centerLon], Math.max(this.map.getZoom(), 14));
    }
    if (changes['markers']) {
      this.renderMarkers();
    }
    if (changes['lines']) {
      this.renderLines();
    }
    if (changes['selectedLat'] || changes['selectedLon']) {
      this.renderSelectionMarker();
    }
  }

  ngOnDestroy(): void {
    if (this.map) {
      this.map.remove();
      this.map = null;
    }
  }

  private initMap(): void {
    const el = this.mapContainer?.nativeElement;
    if (!el) return;

    this.map = L.map(el, {
      center: [this.centerLat, this.centerLon],
      zoom: this.zoom,
    });

    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; OpenStreetMap contributors',
    }).addTo(this.map);

    this.lineLayer.addTo(this.map);
    this.markerLayer.addTo(this.map);
    this.selectionLayer.addTo(this.map);

    if (this.selectable) {
      this.map.on('click', (event: L.LeafletMouseEvent) => {
        const lat = Number(event.latlng.lat.toFixed(6));
        const lon = Number(event.latlng.lng.toFixed(6));
        this.locationPicked.emit({ lat, lon });
      });
    }

    this.renderLines();
    this.renderMarkers();
    this.renderSelectionMarker();

    setTimeout(() => this.map?.invalidateSize(), 100);
  }

  private renderMarkers(): void {
    this.markerLayer.clearLayers();
    for (const m of this.markers) {
      const circle = L.circleMarker([m.lat, m.lon], {
        radius: m.radius ?? 8,
        color: '#ffffff',
        weight: 2,
        fillColor: m.color,
        fillOpacity: 0.9,
      });

      const content = m.subtitle
        ? `<strong>${this.escapeHtml(m.title)}</strong><br><small>${this.escapeHtml(m.subtitle)}</small>`
        : `<strong>${this.escapeHtml(m.title)}</strong>`;

      circle.bindPopup(content);
      circle.addTo(this.markerLayer);
    }
  }

  private renderLines(): void {
    this.lineLayer.clearLayers();
    for (const line of this.lines) {
      const poly = L.polyline(
        [
          [line.fromLat, line.fromLon],
          [line.toLat, line.toLon],
        ],
        {
          color: line.color,
          weight: 3,
          opacity: 0.85,
          dashArray: line.dashed ? '6 6' : undefined,
        }
      );
      if (line.label) {
        poly.bindTooltip(line.label);
      }
      poly.addTo(this.lineLayer);
    }
  }

  private renderSelectionMarker(): void {
    this.selectionLayer.clearLayers();
    if (this.selectedLat !== null && this.selectedLon !== null) {
      L.circleMarker([this.selectedLat, this.selectedLon], {
        radius: 10,
        color: '#0f172a',
        weight: 3,
        fillColor: '#f59e0b',
        fillOpacity: 0.9,
      })
        .bindTooltip('Selected Location')
        .addTo(this.selectionLayer);
    }
  }

  private escapeHtml(value: string): string {
    return value
      .replaceAll('&', '&amp;')
      .replaceAll('<', '&lt;')
      .replaceAll('>', '&gt;')
      .replaceAll('"', '&quot;')
      .replaceAll("'", '&#39;');
  }
}

