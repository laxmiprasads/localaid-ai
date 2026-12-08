import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map, of } from 'rxjs';

export interface GeoCoords {
  lat: number;
  lon: number;
}

export interface LocationSearchResult {
  lat: number;
  lon: number;
  displayName: string;
}

interface NominatimItem {
  lat: string;
  lon: string;
  display_name: string;
}

@Injectable({ providedIn: 'root' })
export class GeolocationService {
  private readonly http = inject(HttpClient);

  /**
   * Resolves the browser's current GPS coordinates rounded to 6 decimal places.
   */
  getCurrentLocation(): Promise<GeoCoords> {
    return new Promise((resolve, reject) => {
      if (typeof navigator === 'undefined' || !navigator.geolocation) {
        reject(new Error('Geolocation is not supported by this browser.'));
        return;
      }

      navigator.geolocation.getCurrentPosition(
        (position) => {
          resolve({
            lat: Number(position.coords.latitude.toFixed(6)),
            lon: Number(position.coords.longitude.toFixed(6)),
          });
        },
        (error) => {
          switch (error.code) {
            case error.PERMISSION_DENIED:
              reject(new Error('Location access was denied. Allow location permission or click on the map.'));
              break;
            case error.POSITION_UNAVAILABLE:
              reject(new Error('Current location is unavailable. Please click on the map to set coordinates.'));
              break;
            case error.TIMEOUT:
              reject(new Error('Location request timed out. Please try again or click on the map.'));
              break;
            default:
              reject(new Error('Unable to read current location. Please click on the map.'));
          }
        },
        {
          enableHighAccuracy: true,
          timeout: 10000,
          maximumAge: 30000,
        }
      );
    });
  }

  /**
   * Searches places by address/landmark using OpenStreetMap Nominatim.
   */
  searchLocations(query: string): Observable<LocationSearchResult[]> {
    const trimmed = query.trim();
    if (trimmed.length < 2) {
      return of([]);
    }
    const params = new HttpParams()
      .set('q', trimmed)
      .set('format', 'jsonv2')
      .set('limit', '5');

    return this.http
      .get<NominatimItem[]>('https://nominatim.openstreetmap.org/search', { params })
      .pipe(
        map((items) =>
          items.map((item) => ({
            lat: Number(Number(item.lat).toFixed(6)),
            lon: Number(Number(item.lon).toFixed(6)),
            displayName: item.display_name,
          }))
        )
      );
  }
}
