import type { GymSummary } from '@/api/schema';

/** The visible map rectangle in degrees. `west > east` means it crosses longitude 180. */
export interface MapBounds {
  readonly west: number;
  readonly south: number;
  readonly east: number;
  readonly north: number;
}

/**
 * Formats bounds for the `bbox` query parameter, rounded to 5 decimals (about a metre), so tiny
 * jitters in the reported bounds do not look like a new area.
 *
 * @returns `west,south,east,north`
 */
export function toBboxParam({ west, south, east, north }: MapBounds): string {
  return [west, south, east, north].map((v) => Number(v.toFixed(5))).join(',');
}

/** A GeoJSON point feature for one gym; the map clusters these. */
export interface GymFeature {
  readonly type: 'Feature';
  readonly id: string;
  readonly geometry: { readonly type: 'Point'; readonly coordinates: [number, number] };
  readonly properties: { readonly id: string; readonly name: string };
}

/** A GeoJSON collection of gym points. */
export interface GymFeatureCollection {
  readonly type: 'FeatureCollection';
  readonly features: readonly GymFeature[];
}

/** Turns gyms into GeoJSON for the map. Coordinates are `[longitude, latitude]`, as GeoJSON wants. */
export function toFeatureCollection(gyms: readonly GymSummary[]): GymFeatureCollection {
  return {
    type: 'FeatureCollection',
    features: gyms.map((gym) => ({
      type: 'Feature',
      id: gym.id,
      geometry: { type: 'Point', coordinates: [gym.longitude, gym.latitude] },
      properties: { id: gym.id, name: gym.name },
    })),
  };
}
