import { router } from 'expo-router';
import { Tabs } from 'expo-router/js-tabs';

import { TabBar } from '@/components/TabBar';
import { useUnreadCount } from '@/features/notifications/useNotifications';
import { useTheme } from '@/theme';

/**
 * The main screens behind the bottom bar. Each draws its own large title, so the tabs have no
 * header. The round button in the middle of the bar opens the lift logger over the current tab.
 * Routines and Calendar are the workout tracker's tabs; the bar shows them in place of Map and Feed
 * only while one of them is open.
 */
export default function TabsLayout() {
  const { colors } = useTheme();
  const unread = useUnreadCount().data ?? 0;
  return (
    <Tabs
      tabBar={({ state, emitter, navigateToTab, insets }) => (
        <TabBar
          state={state}
          emitter={emitter}
          navigateToTab={navigateToTab}
          insets={insets}
          unread={unread}
          onLogPress={() => router.push('/lifts/new')}
        />
      )}
      screenOptions={{ headerShown: false, sceneStyle: { backgroundColor: colors.background } }}
    >
      <Tabs.Screen name="map" options={{ title: 'Map' }} />
      <Tabs.Screen name="feed" options={{ title: 'Feed' }} />
      <Tabs.Screen name="notifications" options={{ title: 'Inbox' }} />
      <Tabs.Screen name="profile" options={{ title: 'You' }} />
      <Tabs.Screen name="routines" options={{ title: 'Routines' }} />
      <Tabs.Screen name="calendar" options={{ title: 'Calendar' }} />
    </Tabs>
  );
}
