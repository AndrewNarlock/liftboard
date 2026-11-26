import * as Location from 'expo-location';

import { jsonResponse, mockFetch } from '@/test/render';

import { getGym, getGymsInArea, reportGym, searchGyms, suggestGym } from './gymsApi';
import { locateUser } from './location';
import { toBboxParam, toFeatureCollection } from './mapArea';
import { parsePosition } from './routeParams';

jest.mock('expo-location', () => ({
  Accuracy: { Balanced: 3 },
  requestForegroundPermissionsAsync: jest.fn(),
  getForegroundPermissionsAsync: jest.fn(),
  getLastKnownPositionAsync: jest.fn(),
  getCurrentPositionAsync: jest.fn(),
}));

const location = jest.mocked(Location);
const GYM = { id: 'g1', name: 'Iron Temple', address: '1 Main St', latitude: 47.2, longitude: -122.5 };

function requestOf(fetchMock: ReturnType<typeof mockFetch>, index = 0): Request {
  return fetchMock.mock.calls[index]?.[0] as Request;
}

describe('gymsApi', () => {
  it('asks for the gyms in a box, rounded to 5 decimals', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, { gyms: [GYM], truncated: false }));

    const area = await getGymsInArea({ west: -122.6000004, south: 47.1, east: -122.4, north: 47.3 });

    expect(area.gyms.map((g) => g.name)).toEqual(['Iron Temple']);
    const url = new URL(requestOf(fetchMock).url);
    expect(url.pathname).toBe('/api/v1/gyms');
    expect(url.searchParams.get('bbox')).toBe('-122.6,47.1,-122.4,47.3');
  });

  it('searches with and without a position', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, { gyms: [GYM] }));

    await searchGyms('iron', { latitude: 47.2, longitude: -122.5 });
    await searchGyms('iron', null);

    const near = new URL(requestOf(fetchMock, 0).url);
    expect(near.searchParams.get('q')).toBe('iron');
    expect(near.searchParams.get('latitude')).toBe('47.2');
    const plain = new URL(requestOf(fetchMock, 1).url);
    expect(plain.searchParams.has('latitude')).toBe(false);
  });

  it('reads one gym', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, { ...GYM, status: 'ACTIVE', source: 'OSM' }));

    expect((await getGym('g1')).status).toBe('ACTIVE');
    expect(new URL(requestOf(fetchMock).url).pathname).toBe('/api/v1/gyms/g1');
  });

  it('sends suggestions and reports', async () => {
    const fetchMock = mockFetch(async (request) =>
      request.url.endsWith('/suggestions')
        ? jsonResponse(201, { id: 's1', kind: 'NEW_GYM', status: 'PENDING', createdAt: '2026-11-25T00:00:00Z' })
        : new Response(null, { status: 202 }),
    );

    const receipt = await suggestGym({ name: 'Garage Gym', latitude: 1, longitude: 2 });
    await reportGym('g1', { reason: 'CLOSED' });

    expect(receipt.status).toBe('PENDING');
    expect(await requestOf(fetchMock, 0).json()).toEqual({ name: 'Garage Gym', latitude: 1, longitude: 2 });
    expect(new URL(requestOf(fetchMock, 1).url).pathname).toBe('/api/v1/gyms/g1/reports');
    expect(await requestOf(fetchMock, 1).json()).toEqual({ reason: 'CLOSED' });
  });

  it('turns an unknown gym into an ApiFailure', async () => {
    mockFetch(async () => jsonResponse(404, { code: 'NOT_FOUND', status: 404, detail: 'Gym not found.' }));

    await expect(getGym('nope')).rejects.toMatchObject({ kind: 'api', status: 404 });
  });
});

describe('map helpers', () => {
  it('formats the bbox parameter', () => {
    expect(toBboxParam({ west: 179.123456, south: -1, east: -179.5, north: 1.000001 })).toBe('179.12346,-1,-179.5,1');
  });

  it('turns gyms into GeoJSON with longitude first', () => {
    const collection = toFeatureCollection([GYM]);

    expect(collection.features[0]).toEqual({
      type: 'Feature',
      id: 'g1',
      geometry: { type: 'Point', coordinates: [-122.5, 47.2] },
      properties: { id: 'g1', name: 'Iron Temple' },
    });
  });

  it('reads positions from route parameters', () => {
    expect(parsePosition('47.2', '-122.5')).toEqual({ latitude: 47.2, longitude: -122.5 });
    expect(parsePosition(undefined, '1')).toBeNull();
    expect(parsePosition('', '1')).toBeNull();
    expect(parsePosition('abc', '1')).toBeNull();
    expect(parsePosition('91', '1')).toBeNull();
    expect(parsePosition('1', '-181')).toBeNull();
  });
});

describe('locateUser', () => {
  const fix = { coords: { latitude: 47.2, longitude: -122.5 } };

  beforeEach(() => jest.clearAllMocks());

  it('asks for permission and uses the last known position', async () => {
    location.requestForegroundPermissionsAsync.mockResolvedValue({ granted: true } as never);
    location.getLastKnownPositionAsync.mockResolvedValue(fix as never);

    expect(await locateUser(true)).toEqual({ status: 'granted', position: { latitude: 47.2, longitude: -122.5 } });
    expect(location.getCurrentPositionAsync).not.toHaveBeenCalled();
  });

  it('gets a fresh position when none is known', async () => {
    location.getForegroundPermissionsAsync.mockResolvedValue({ granted: true } as never);
    location.getLastKnownPositionAsync.mockResolvedValue(null);
    location.getCurrentPositionAsync.mockResolvedValue(fix as never);

    expect(await locateUser(false)).toEqual({ status: 'granted', position: { latitude: 47.2, longitude: -122.5 } });
    expect(location.requestForegroundPermissionsAsync).not.toHaveBeenCalled();
  });

  it('reports a refusal', async () => {
    location.requestForegroundPermissionsAsync.mockResolvedValue({ granted: false } as never);

    expect(await locateUser(true)).toEqual({ status: 'denied' });
  });

  it('copes with location services being off', async () => {
    location.getForegroundPermissionsAsync.mockResolvedValue({ granted: true } as never);
    location.getLastKnownPositionAsync.mockRejectedValue(new Error('Location services are disabled'));

    expect(await locateUser(false)).toEqual({ status: 'granted', position: null });
  });
});
