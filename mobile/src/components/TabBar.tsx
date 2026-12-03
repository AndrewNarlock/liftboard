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
};

/** Props for {@link TabBar}: the navigator's props, plus the Log button and the unread count. */
export interface TabBarProps extends Pick<BottomTabBarProps, 'state' | 'emitter' | 'navigateToTab' | 'insets'> {
  /** Opens the lift logger. */
  readonly onLogPress: () => void;
  /** New notifications, shown on the Inbox tab. */
  readonly unread: number;
}

/**
 * The bottom bar: Map and Feed, a round Log button in the middle, then Inbox and You. The Log button
 * is not a tab; it opens the lift logger over whatever tab is showing.
 */
export function TabBar({ state, emitter, navigateToTab, insets, onLogPress, unread }: TabBarProps) {
  const { colors } = useTheme();
  const routes = state.routes.filter((route) => route.name in TABS);
  const focusedKey = state.routes[state.index]?.key;

  const renderTab = (route: (typeof routes)[number]) => {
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
      {routes.slice(0, 2).map(renderTab)}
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
      {routes.slice(2).map(renderTab)}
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
