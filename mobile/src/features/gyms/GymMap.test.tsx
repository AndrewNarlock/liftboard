import { act, render } from '@testing-library/react-native';
import { createRef, type ReactNode } from 'react';

import { useThemePreference } from '@/theme';

import { GymMap, type GymMapHandle } from './GymMap';

// The native map cannot run under Jest. These stand-ins record the props GymMap passes, and give the
// camera and source refs the methods GymMap calls.
const mockCamera = { flyTo: jest.fn(), easeTo: jest.fn() };
const mockSource = { getClusterExpansionZoom: jest.fn(async () => 15) };
const mockProps: Record<string, Record<string, unknown>> = {};
type MockChildren = ReactNode;

jest.mock('@maplibre/maplibre-react-native', () => {
  const { forwardRef, useImperativeHandle } = jest.requireActual<typeof import('react')>('react');
  const record = (name: string) => (props: Record<string, unknown>) => {
    mockProps[name] = props;
    return (props.children as MockChildren) ?? null;
  };
  return {
    Map: record('Map'),
    Marker: record('Marker'),
    UserLocation: record('UserLocation'),
    Layer: (props: Record<string, unknown>) => {
      mockProps[`Layer:${String(props.id)}`] = props;
      return null;
    },
    Camera: forwardRef((props: Record<string, unknown>, ref) => {
      useImperativeHandle(ref, () => mockCamera);
      mockProps.Camera = props;
      return null;
    }),
    GeoJSONSource: forwardRef((props: Record<string, unknown>, ref) => {
      useImperativeHandle(ref, () => mockSource);
      mockProps.GeoJSONSource = props;
      return (props.children as MockChildren) ?? null;
    }),
  };
});

const GYMS = [
  { id: 'g1', name: 'Iron Temple', latitude: 47.2, longitude: -122.5 },
  { id: 'g2', name: 'Steel Barn', latitude: 47.3, longitude: -122.4 },
];

async function renderMap(overrides: Partial<Parameters<typeof GymMap>[0]> = {}) {
  const ref = createRef<GymMapHandle>();
  const onAreaChange = jest.fn();
  const onGymPress = jest.fn();
  await render(
    <GymMap
      ref={ref}
      initialCenter={{ latitude: 47.2357, longitude: -122.5504 }}
      initialZoom={11}
      gyms={GYMS}
      showUserLocation={false}
      onAreaChange={onAreaChange}
      onGymPress={onGymPress}
      {...overrides}
    />,
  );
  return { ref, onAreaChange, onGymPress };
}

function press(feature: unknown) {
  const onPress = mockProps.GeoJSONSource?.onPress as (event: unknown) => Promise<void>;
  return onPress({ nativeEvent: { features: feature ? [feature] : [] } });
}

beforeEach(() => {
  jest.clearAllMocks();
  useThemePreference.setState({ preference: 'light' });
  for (const key of Object.keys(mockProps)) {
    delete mockProps[key];
  }
});

describe('GymMap', () => {
  it('opens at the initial centre and loads the free OpenFreeMap style', async () => {
    await renderMap();

    expect(mockProps.Map?.mapStyle).toBe('https://tiles.openfreemap.org/styles/positron');
    expect(mockProps.Map?.attribution).toBe(true);
    expect(mockProps.Camera?.initialViewState).toEqual({ center: [-122.5504, 47.2357], zoom: 11 });
  });

  it('passes the gyms as clustered GeoJSON with longitude first', async () => {
    await renderMap();

    expect(mockProps.GeoJSONSource?.cluster).toBe(true);
    const data = mockProps.GeoJSONSource?.data as { features: { geometry: { coordinates: number[] } }[] };
    expect(data.features.map((f) => f.geometry.coordinates)).toEqual([
      [-122.5, 47.2],
      [-122.4, 47.3],
    ]);
    expect(mockProps['Layer:gym-clusters']?.filter).toEqual(['has', 'point_count']);
    expect(mockProps['Layer:gym-points']?.filter).toEqual(['!', ['has', 'point_count']]);
  });

  it('loads the dark style with the dark theme', async () => {
    useThemePreference.setState({ preference: 'dark' });
    await renderMap();

    expect(mockProps.Map?.mapStyle).toBe('https://tiles.openfreemap.org/styles/dark');
  });

  it('draws a medallion on the selected gym only', async () => {
    await renderMap();
    expect(mockProps.Marker).toBeUndefined();

    await renderMap({ selectedGymId: 'g2' });
    expect(mockProps.Marker?.lngLat).toEqual([-122.4, 47.3]);
  });

  it('shows the user dot only when asked', async () => {
    await renderMap();
    expect(mockProps.UserLocation).toBeUndefined();

    await renderMap({ showUserLocation: true });
    expect(mockProps.UserLocation).toBeDefined();
  });

  it('reports the visible area and remembers the centre when the map stops moving', async () => {
    const { ref, onAreaChange } = await renderMap();
    const onRegionDidChange = mockProps.Map?.onRegionDidChange as (event: unknown) => void;

    await act(() =>
      onRegionDidChange({ nativeEvent: { bounds: [-122.6, 47.1, -122.4, 47.3], center: [-122.5, 47.2], zoom: 12 } }),
    );

    expect(onAreaChange).toHaveBeenCalledWith({ west: -122.6, south: 47.1, east: -122.4, north: 47.3 });
    expect(ref.current?.center()).toEqual({ latitude: 47.2, longitude: -122.5 });
  });

  it('opens a gym when its pin is tapped', async () => {
    const { onGymPress } = await renderMap();

    await act(() => press({ properties: { id: 'g2', name: 'Steel Barn' }, geometry: { type: 'Point', coordinates: [0, 0] } }));

    expect(onGymPress).toHaveBeenCalledWith('g2');
  });

  it('zooms into a cluster when it is tapped', async () => {
    const { onGymPress } = await renderMap();

    await act(() =>
      press({ properties: { cluster_id: 7, point_count: 3 }, geometry: { type: 'Point', coordinates: [-122.5, 47.2] } }),
    );

    expect(mockSource.getClusterExpansionZoom).toHaveBeenCalledWith(7);
    expect(mockCamera.easeTo).toHaveBeenCalledWith({ center: [-122.5, 47.2], zoom: 15, duration: 500 });
    expect(onGymPress).not.toHaveBeenCalled();
  });

  it('ignores taps that hit nothing it knows', async () => {
    const { onGymPress } = await renderMap();

    await act(() => press(null));
    await act(() => press({ properties: null, geometry: { type: 'Point', coordinates: [0, 0] } }));

    expect(onGymPress).not.toHaveBeenCalled();
    expect(mockCamera.easeTo).not.toHaveBeenCalled();
  });

  it('lets the screen fly the camera somewhere', async () => {
    const { ref } = await renderMap();

    ref.current?.flyTo({ latitude: 47.25, longitude: -122.45 }, 13);

    expect(mockCamera.flyTo).toHaveBeenCalledWith({ center: [-122.45, 47.25], zoom: 13, duration: 800 });
  });
});
