import {
  Camera,
  GeoJSONSource,
  Layer,
  Map as MapLibreMap,
  UserLocation,
  type CameraRef,
  type GeoJSONSourceRef,
} from '@maplibre/maplibre-react-native';
import { useImperativeHandle, useMemo, useRef, type Ref } from 'react';
import { StyleSheet } from 'react-native';

import type { GymSummary } from '@/api/schema';
import { mapStyleUrl } from '@/lib/config';
import { useTheme } from '@/theme';

import type { LatLng } from './gymsApi';
import { toFeatureCollection, type MapBounds } from './mapArea';

/** What a screen can ask the map to do. */
export interface GymMapHandle {
  /** Moves the camera to a point, animated. */
  flyTo(center: LatLng, zoom?: number): void;
  /** The point currently in the middle of the map. */
  center(): LatLng;
}

/** Props for {@link GymMap}. */
export interface GymMapProps {
  /** Where the map opens. */
  readonly initialCenter: LatLng;
  /** The zoom it opens at. */
  readonly initialZoom: number;
  /** The gyms to show; nearby pins are grouped into numbered clusters. */
  readonly gyms: readonly GymSummary[];
  /** Shows the blue "you are here" dot. Only set once location permission is granted. */
  readonly showUserLocation: boolean;
  /** Called when the user stops moving the map, with the visible area. */
  readonly onAreaChange: (bounds: MapBounds) => void;
  /** Called when the user taps a single gym pin. */
  readonly onGymPress: (gymId: string) => void;
  /** Lets the screen move the camera. */
  readonly ref?: Ref<GymMapHandle>;
}

const SOURCE_ID = 'gyms';
// The fonts OpenFreeMap's styles serve; text in a layer needs one of them.
const LABEL_FONT = ['Noto Sans Regular'];
const COUNT_FONT = ['Noto Sans Bold'];

/**
 * The gym map. Every use of the map library is inside this file, so the library can be swapped
 * (docs/adr/0008). Clustering happens on the phone, as docs/PLAN.md section 6.1 asks.
 */
export function GymMap({ initialCenter, initialZoom, gyms, showUserLocation, onAreaChange, onGymPress, ref }: GymMapProps) {
  const { colors } = useTheme();
  const camera = useRef<CameraRef>(null);
  const source = useRef<GeoJSONSourceRef>(null);
  const currentCenter = useRef<LatLng>(initialCenter);
  const data = useMemo(() => toFeatureCollection(gyms), [gyms]);

  useImperativeHandle(ref, () => ({
    flyTo: (center, zoom) => {
      camera.current?.flyTo({ center: [center.longitude, center.latitude], zoom, duration: 800 });
    },
    center: () => currentCenter.current,
  }));

  return (
    <MapLibreMap
      style={StyleSheet.absoluteFill}
      mapStyle={mapStyleUrl}
      attribution
      attributionPosition={{ bottom: 8, right: 8 }}
      logo={false}
      onRegionDidChange={(event) => {
        const { bounds, center } = event.nativeEvent;
        currentCenter.current = { latitude: center[1], longitude: center[0] };
        onAreaChange({ west: bounds[0], south: bounds[1], east: bounds[2], north: bounds[3] });
      }}
    >
      <Camera
        ref={camera}
        initialViewState={{ center: [initialCenter.longitude, initialCenter.latitude], zoom: initialZoom }}
      />
      {showUserLocation ? <UserLocation /> : null}
      <GeoJSONSource
        id={SOURCE_ID}
        ref={source}
        data={data as unknown as GeoJSON.FeatureCollection}
        cluster
        clusterRadius={50}
        clusterMaxZoom={14}
        onPress={async (event) => {
          const feature = event.nativeEvent.features[0];
          if (!feature) {
            return;
          }
          const properties = feature.properties ?? {};
          if (typeof properties.cluster_id === 'number' && feature.geometry.type === 'Point') {
            // Tapping a cluster zooms in just far enough to split it.
            const zoom = await source.current?.getClusterExpansionZoom(properties.cluster_id);
            const [longitude, latitude] = feature.geometry.coordinates as [number, number];
            camera.current?.easeTo({ center: [longitude, latitude], zoom, duration: 500 });
          } else if (typeof properties.id === 'string') {
            onGymPress(properties.id);
          }
        }}
      >
        <Layer
          type="circle"
          id="gym-clusters"
          filter={['has', 'point_count']}
          paint={{
            'circle-color': colors.primary,
            'circle-opacity': 0.85,
            'circle-radius': ['step', ['get', 'point_count'], 16, 10, 20, 50, 26],
            'circle-stroke-color': colors.onPrimary,
            'circle-stroke-width': 2,
          }}
        />
        <Layer
          type="symbol"
          id="gym-cluster-counts"
          filter={['has', 'point_count']}
          layout={{ 'text-field': ['get', 'point_count_abbreviated'], 'text-font': COUNT_FONT, 'text-size': 13 }}
          paint={{ 'text-color': colors.onPrimary }}
        />
        <Layer
          type="circle"
          id="gym-points"
          filter={['!', ['has', 'point_count']]}
          paint={{
            'circle-color': colors.primary,
            'circle-radius': 9,
            'circle-stroke-color': colors.onPrimary,
            'circle-stroke-width': 2,
          }}
        />
        <Layer
          type="symbol"
          id="gym-names"
          filter={['!', ['has', 'point_count']]}
          minzoom={13}
          layout={{
            'text-field': ['get', 'name'],
            'text-font': LABEL_FONT,
            'text-size': 12,
            'text-anchor': 'top',
            'text-offset': [0, 1.1],
            'text-optional': true,
          }}
          paint={{ 'text-color': colors.text, 'text-halo-color': colors.background, 'text-halo-width': 1.5 }}
        />
      </GeoJSONSource>
    </MapLibreMap>
  );
}
