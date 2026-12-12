import { fireEvent, render, screen } from '@testing-library/react-native';
import { useState } from 'react';
import { Text } from 'react-native';

import { renderWithProviders } from '@/test/render';

import { IconButton } from './IconButton';
import { NumberStepper, stepValue } from './NumberStepper';
import { Screen } from './Screen';
import { SheetBar } from './SheetBar';
import { isTrackerTab, TabBar, type TabBarProps } from './TabBar';
import { WeightText } from './WeightText';

describe('TabBar in the workout tracker', () => {
  const routes = ['map', 'feed', 'notifications', 'profile', 'routines', 'calendar'].map((name) => ({
    key: `${name}-key`,
    name,
    params: undefined,
  }));

  async function renderAt(index: number) {
    const navigateToTab = jest.fn();
    const props = {
      state: { index, routes },
      emitter: { emit: jest.fn(() => ({ defaultPrevented: false })) },
      navigateToTab,
      insets: { top: 0, right: 0, bottom: 34, left: 0 },
      unread: 0,
      onLogPress: jest.fn(),
    } as unknown as TabBarProps;
    await render(<TabBar {...props} />);
    return navigateToTab;
  }

  it('hides the tracker tabs until the tracker is open', async () => {
    await renderAt(3);
    expect(await screen.findByRole('tab', { name: 'Map' })).toBeOnTheScreen();
    expect(screen.getByRole('tab', { name: 'Feed' })).toBeOnTheScreen();
    expect(screen.queryByRole('tab', { name: 'Routines' })).toBeNull();
    expect(screen.queryByRole('tab', { name: 'Calendar' })).toBeNull();
    expect(screen.getAllByRole('tab')).toHaveLength(4);
  });

  it('puts Routines and Calendar in place of Map and Feed while one of them is open', async () => {
    const navigateToTab = await renderAt(4);
    expect(await screen.findByRole('tab', { name: 'Routines' })).toBeSelected();
    expect(screen.getByRole('tab', { name: 'Calendar' })).not.toBeSelected();
    expect(screen.queryByRole('tab', { name: 'Map' })).toBeNull();
    expect(screen.queryByRole('tab', { name: 'Feed' })).toBeNull();
    expect(screen.getAllByRole('tab')).toHaveLength(4);

    await fireEvent.press(screen.getByRole('tab', { name: 'Calendar' }));
    expect(navigateToTab).toHaveBeenCalledWith('calendar-key');
    // Inbox and You stay, and tapping one leaves the tracker.
    await fireEvent.press(screen.getByRole('tab', { name: 'You' }));
    expect(navigateToTab).toHaveBeenCalledWith('profile-key');
  });

  it('knows which tabs belong to the tracker', () => {
    expect(isTrackerTab('routines')).toBe(true);
    expect(isTrackerTab('calendar')).toBe(true);
    expect(isTrackerTab('map')).toBe(false);
    expect(isTrackerTab(undefined)).toBe(false);
  });
});

describe('TabBar', () => {
  const routes = ['map', 'feed', 'notifications', 'profile'].map((name) => ({ key: `${name}-key`, name, params: undefined }));

  async function renderBar(overrides: Partial<TabBarProps> = {}, defaultPrevented = false) {
    const emitter = { emit: jest.fn(() => ({ defaultPrevented })) };
    const navigateToTab = jest.fn();
    const onLogPress = jest.fn();
    const props = {
      state: { index: 0, routes },
      emitter,
      navigateToTab,
      insets: { top: 0, right: 0, bottom: 34, left: 0 },
      unread: 0,
      onLogPress,
      ...overrides,
    } as unknown as TabBarProps;
    const view = await render(<TabBar {...props} />);
    return { view, emitter, navigateToTab, onLogPress };
  }

  it('shows the four tabs around the Log button, with the current one selected', async () => {
    const { onLogPress } = await renderBar();
    await screen.findByRole('tab', { name: 'Map' });

    expect(screen.getByRole('tab', { name: 'Map' })).toBeSelected();
    expect(screen.getByRole('tab', { name: 'Feed' })).not.toBeSelected();
    expect(screen.getByRole('tab', { name: 'Inbox' })).toBeOnTheScreen();
    expect(screen.getByRole('tab', { name: 'You' })).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Log a lift' }));
    expect(onLogPress).toHaveBeenCalled();
  });

  it('switches tabs, but not to the one already showing or when a screen stops it', async () => {
    const { emitter, navigateToTab } = await renderBar();
    await fireEvent.press(await screen.findByRole('tab', { name: 'Feed' }));
    expect(emitter.emit).toHaveBeenCalledWith({ type: 'tabPress', target: 'feed-key', canPreventDefault: true });
    expect(navigateToTab).toHaveBeenCalledWith('feed-key');

    await fireEvent.press(screen.getByRole('tab', { name: 'Map' }));
    expect(navigateToTab).toHaveBeenCalledTimes(1);
  });

  it('respects a screen that stops the switch', async () => {
    const { navigateToTab } = await renderBar({}, true);
    await fireEvent.press(await screen.findByRole('tab', { name: 'You' }));
    expect(navigateToTab).not.toHaveBeenCalled();
  });

  it('counts new notifications on the Inbox tab, up to 99+', async () => {
    await renderBar({ unread: 3 });
    expect(await screen.findByRole('tab', { name: 'Inbox, 3 new' })).toBeOnTheScreen();
    expect(screen.getByText('3')).toBeOnTheScreen();

    await renderBar({ unread: 120 });
    expect(await screen.findByText('99+')).toBeOnTheScreen();
  });
});

describe('IconButton', () => {
  it('names itself with its badge and reports whether it is expanded', async () => {
    const onPress = jest.fn();
    await render(<IconButton icon="bell" label="Notifications" badge={150} expanded={false} variant="floating" onPress={onPress} />);

    const button = await screen.findByRole('button', { name: 'Notifications, 150 new' });
    expect(screen.getByText('99+')).toBeOnTheScreen();
    expect(button).toBeCollapsed();
    await fireEvent.press(button);
    expect(onPress).toHaveBeenCalled();
  });
});

describe('NumberStepper', () => {
  it('steps from the typed value within its limits, and starts empty fields at the start value', () => {
    expect(stepValue('140', 1, 2.5, 0, 600)).toBe('142.5');
    expect(stepValue('1,5', 1, 2.5, 0, 600)).toBe('4');
    expect(stepValue('599', 1, 2.5, 0, 600)).toBe('600');
    expect(stepValue('1', -1, 1, 1, 10)).toBe('1');
    expect(stepValue('', 1, 2.5, 0, 600, 20)).toBe('20');
    expect(stepValue('', 1, 1, 1, 10)).toBe('1');
    expect(stepValue('', -1, 2.5, 0, 600, 20)).toBe('');
    expect(stepValue('abc', -1, 2.5, 0, 600, 20)).toBe('abc');
  });

  function Stepper({ error }: { readonly error?: string }) {
    const [value, setValue] = useState('');
    return (
      <NumberStepper
        label="Weight"
        inputLabel="Weight (kg)"
        value={value}
        onChangeText={setValue}
        step={2.5}
        min={0}
        max={600}
        start={20}
        unit="kg"
        decimal
        decreaseLabel="Take off 2.5 kg"
        increaseLabel="Add 2.5 kg"
        hint="Plates and bar"
        error={error}
      />
    );
  }

  it('changes the number with its buttons and by typing', async () => {
    await render(<Stepper />);
    const input = await screen.findByLabelText('Weight (kg)');
    expect(screen.getByText('Plates and bar')).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Add 2.5 kg' }));
    expect(input).toHaveDisplayValue('20');
    await fireEvent.press(screen.getByRole('button', { name: 'Add 2.5 kg' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Take off 2.5 kg' }));
    expect(input).toHaveDisplayValue('20');
    await fireEvent.changeText(input, '100');
    expect(input).toHaveDisplayValue('100');
  });

  it('shows a problem instead of the hint', async () => {
    await render(<Stepper error="Enter the weight in kg." />);
    expect(await screen.findByText('Enter the weight in kg.')).toBeOnTheScreen();
    expect(screen.queryByText('Plates and bar')).toBeNull();
  });
});

describe('SheetBar', () => {
  it('centers the title between its two buttons', async () => {
    const onCancel = jest.fn();
    const onDone = jest.fn();
    await render(<SheetBar title="Log a lift" left={{ label: 'Cancel', onPress: onCancel }} right={{ label: 'Done', onPress: onDone }} />);

    expect(await screen.findByRole('header', { name: 'Log a lift' })).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Cancel' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Done' }));
    expect(onCancel).toHaveBeenCalled();
    expect(onDone).toHaveBeenCalled();
  });
});

describe('Screen', () => {
  it('shows a top bar, and refreshes when pulled', async () => {
    const onRefresh = jest.fn();
    const view = await renderWithProviders(
      <Screen topBar={<Text>Top bar</Text>} onRefresh={onRefresh}>
        <Text>Content</Text>
      </Screen>,
    );

    expect(screen.getByText('Top bar')).toBeOnTheScreen();
    const scroll = view.container.queryAll((node) => node.props.refreshControl !== undefined)[0];
    (scroll?.props.refreshControl as { props: { onRefresh: () => void } }).props.onRefresh();
    expect(onRefresh).toHaveBeenCalled();
  });
});

describe('WeightText', () => {
  it('reads as one weight in the chosen unit', async () => {
    await render(<WeightText kg={183.7} unit="LB" />);
    expect(await screen.findByText('405 lb')).toBeOnTheScreen();
  });
});
