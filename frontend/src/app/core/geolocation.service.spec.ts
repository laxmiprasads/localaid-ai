import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { GeolocationService } from './geolocation.service';

describe('GeolocationService', () => {
  let service: GeolocationService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(GeolocationService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
    vi.restoreAllMocks();
  });

  it('resolves rounded latitude and longitude from browser geolocation', async () => {
    const mockGeo = {
      getCurrentPosition: vi.fn((success: PositionCallback) => {
        success({
          coords: { latitude: 12.97161234, longitude: 77.59465678 },
        } as GeolocationPosition);
      }),
    };
    Object.defineProperty(navigator, 'geolocation', { value: mockGeo, configurable: true });

    const coords = await service.getCurrentLocation();
    expect(coords).toEqual({ lat: 12.971612, lon: 77.594657 });
  });

  it('rejects with a clear message when permission is denied', async () => {
    const mockGeo = {
      getCurrentPosition: vi.fn((_success: PositionCallback, error?: PositionErrorCallback | null) => {
        error?.({ code: 1, PERMISSION_DENIED: 1 } as GeolocationPositionError);
      }),
    };
    Object.defineProperty(navigator, 'geolocation', { value: mockGeo, configurable: true });

    await expect(service.getCurrentLocation()).rejects.toThrow(/Location access was denied/);
  });

  it('searches places via OpenStreetMap Nominatim', () => {
    let results: { lat: number; lon: number; displayName: string }[] = [];
    service.searchLocations('Gachibowli').subscribe((res) => (results = res));

    const req = httpMock.expectOne(
      (r) =>
        r.url === 'https://nominatim.openstreetmap.org/search' &&
        r.params.get('q') === 'Gachibowli'
    );
    expect(req.request.method).toBe('GET');
    req.flush([
      {
        lat: '17.44008123',
        lon: '78.34891678',
        display_name: 'Gachibowli, Hyderabad, Telangana, India',
      },
    ]);

    expect(results).toEqual([
      {
        lat: 17.440081,
        lon: 78.348917,
        displayName: 'Gachibowli, Hyderabad, Telangana, India',
      },
    ]);
  });
});
