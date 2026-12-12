import type { BottomTabBarProps } from 'expo-router/js-tabs';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { useTheme } from '@/theme';

import { Icon, type IconName } from './Icon';

/** The tabs, by route name, in the order they appear. */
const TABS: Readonly<Record<string, { readonly label: string; readonly icon: IconName }>> = {
  map: { label: 'Map', icon: 'map' },
  feed: { label: 'Feed', icon: 'feed' },
  notifications: { label: 'Inbox', icon: 'bell' },
  profile: { label: 'You', icon: 'user' },
  routines: { label: 'Routines', icon: 'clipboard' },
  calendar: { label: 'Calendar', icon: 'calendar' },
};

/** The two tabs left of the Log button: Map and Feed, or the tracker's tabs while one of those is open. */
const NORMAL_LEFT = ['map', 'feed'] as const;
const TRACKER_LEFT = ['routines', 'calendar'] as const;
/** The two tabs right of the Log button. */
const RIGHT = ['notifications', 'profile'] as const;

/**
 * Whether the bar is in tracker mode: Routines or Calendar is the open tab.
 *
 * @param routeName the open tab's route name
 */
export function isTrackerTab(routeName: string | undefined): boolean {
  return routeName === 'routines' || routeName === 'calendar';
}

/** Props for {@link TabBar}: the navigator's props, plus the Log button and the unread count. */
export interface TabBarProps extends Pick<BottomTabBarProps, 'state' | 'emitter' | 'navigateToTab' | 'insets'> {
  /** Opens the lift logger. */
  readonly onLogPress: () => void;
  /** New notifications, shown on the Inbox tab. */
  readonly unread: number;
}

/**
 * The bottom bar: Map and Feed, a round Log button in the middle, then Inbox and You. The Log button
 * is not a tab; it opens the lift logger over whatever tab is showing. While the workout tracker is
 * open (docs/PLAN.md section 19), Routines and Calendar take the places of Map and Feed; tapping
 * Inbox or You leaves it.
 */
export function TabBar({ state, emitter, navigateToTab, insets, onLogPress, unread }: TabBarProps) {
  const { colors } = useTheme();
  const current = state.routes[state.index];
  const focusedKey = current?.key;
  const byName = (names: readonly string[]) =>
    names.map((name) => state.routes.find((route) => route.name === name)).filter((route) => route !== undefined);
  const left = byName(isTrackerTab(current?.name) ? TRACKER_LEFT : NORMAL_LEFT);
  const right = byName(RIGHT);

  const renderTab = (route: (typeof state.routes)[number]) => {
    const tab = TABS[route.name] as (typeof TABS)[string];
    const focused = route.key === focusedKey;
    const badge = route.name === 'notifications' ? unread : 0;
    const color = focused ? colors.text : colors.textMuted;
    const onPress = () => {
      const event = emitter.emit({ type: 'tabPress', target: route.key, canPreventDefault: true });
      if (!focused && !event.defaultPrevented) {
        navigateToTab(route.key);
      }
    };
    return (
      <Pressable
        key={route.key}
        accessibilityRole="tab"
        accessibilityLabel={badge > 0 ? `${tab.label}, ${badge} new` : tab.label}
        accessibilityState={{ selected: focused }}
        onPress={onPress}
        style={styles.tab}
      >
        <View>
          <Icon name={tab.icon} color={color} />
          {badge > 0 ? (
            <View style={[styles.badge, { backgroundColor: colors.primary, borderColor: colors.background }]}>
              <Text style={[styles.badgeText, { color: colors.onPrimary }]}>{badge > 99 ? '99+' : badge}</Text>
            </View>
          ) : null}
        </View>
        <Text style={[styles.label, { color, fontWeight: focused ? '700' : '500' }]}>{tab.label}</Text>
      </Pressable>
    );
  };

  return (
    <View
      accessibilityRole="tablist"
      style={[styles.bar, { backgroundColor: colors.background, borderTopColor: colors.divider, paddingBottom: Math.max(insets.bottom, 8) }]}
    >
      {left.map(renderTab)}
      <View style={styles.tab}>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Log a lift"
          onPress={onLogPress}
          style={({ pressed }) => [styles.log, { backgroundColor: colors.primary, opacity: pressed ? 0.8 : 1 }]}
        >
          <Icon name="plus" color={colors.onPrimary} size={26} />
        </Pressable>
      </View>
      {right.map(renderTab)}
    </View>
  );
}

const styles = StyleSheet.create({
  bar: { flexDirection: 'row', borderTopWidth: StyleSheet.hairlineWidth, paddingTop: 6 },
  tab: { flex: 1, alignItems: 'center', justifyContent: 'center', gap: 3, minHeight: 48 },
  label: { fontSize: 11 },
  log: { width: 50, height: 50, borderRadius: 25, alignItems: 'center', justifyContent: 'center' },
  badge: {
    position: 'absolute',
    top: -4,
    right: -10,
    minWidth: 18,
    height: 18,
    paddingHorizontal: 4,
    borderRadius: 9,
    borderWidth: 2,
    alignItems: 'center',
    justifyContent: 'center',
  },
  badgeText: { fontSize: 10, fontWeight: '700' },
});
