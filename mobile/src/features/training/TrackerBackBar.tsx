import { router, useIsFocused } from 'expo-router';
import { useEffect } from 'react';
import { BackHandler, Pressable, StyleSheet, Text, View } from 'react-native';

import { Icon } from '@/components/Icon';
import { useTheme } from '@/theme';

/** Leaves the tracker: back to the profile tab, where the Tracker button is. */
export function leaveTracker(): void {
  router.navigate('/profile');
}

/**
 * The bar above the Routines and Calendar tabs, with a button back to the profile. While the tab
 * is showing, the Android back button does the same, so backing out leaves the tracker and the
 * bottom bar shows Map and Feed again.
 */
export function TrackerBackBar() {
  const { colors } = useTheme();
  const focused = useIsFocused();

  useEffect(() => {
    if (!focused) {
      return undefined;
    }
    const subscription = BackHandler.addEventListener('hardwareBackPress', () => {
      leaveTracker();
      return true;
    });
    return () => subscription.remove();
  }, [focused]);

  return (
    <View style={styles.bar}>
      <Pressable accessibilityRole="button" accessibilityLabel="Back to your profile" onPress={leaveTracker} hitSlop={8} style={styles.back}>
        <Icon name="chevron-left" color={colors.text} size={22} />
        <Text style={[styles.label, { color: colors.text }]}>Profile</Text>
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  bar: { paddingHorizontal: 8, paddingTop: 4, minHeight: 40, justifyContent: 'center' },
  back: { flexDirection: 'row', alignItems: 'center', gap: 2, alignSelf: 'flex-start', paddingVertical: 6, paddingRight: 8 },
  label: { fontSize: 16, fontWeight: '500' },
});
