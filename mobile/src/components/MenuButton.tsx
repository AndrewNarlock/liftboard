import { useRef, useState } from 'react';
import { Modal, Pressable, StyleSheet, Text, useWindowDimensions, View, type HostInstance } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { useTheme } from '@/theme';

import { IconButton } from './IconButton';

/** One action in a {@link MenuButton}. */
export interface MenuItem {
  /** What the action does, in a few words, such as "Report a problem". */
  readonly label: string;
  readonly onPress: () => void;
  /** Shows the action in the danger color. */
  readonly destructive?: boolean;
}

/** Props for {@link MenuButton}. */
export interface MenuButtonProps {
  readonly items: readonly MenuItem[];
  /** The button's name for screen readers. */
  readonly label?: string;
}

/**
 * A "more" button that opens a short menu of secondary actions under it. Tapping outside the menu,
 * or the system back gesture, closes it.
 */
export function MenuButton({ items, label = 'More options' }: MenuButtonProps) {
  const { colors } = useTheme();
  const insets = useSafeAreaInsets();
  const window = useWindowDimensions();
  const anchorRef = useRef<HostInstance>(null);
  const [open, setOpen] = useState(false);
  const [anchor, setAnchor] = useState({ top: insets.top + 56, right: 12 });

  const show = () => {
    anchorRef.current?.measureInWindow((x, y, width, height) => {
      setAnchor({ top: y + height + 4, right: Math.max(12, window.width - (x + width)) });
    });
    setOpen(true);
  };

  return (
    <View ref={anchorRef} collapsable={false}>
      <IconButton icon="more" label={label} onPress={show} expanded={open} />
      <Modal visible={open} transparent animationType="fade" statusBarTranslucent onRequestClose={() => setOpen(false)}>
        <Pressable accessibilityRole="button" accessibilityLabel="Close menu" style={StyleSheet.absoluteFill} onPress={() => setOpen(false)} />
        <View style={[styles.menu, { top: anchor.top, right: anchor.right, backgroundColor: colors.surface, shadowColor: colors.shadow }]}>
          <View accessibilityRole="menu" style={styles.clip}>
            {items.map((item, index) => (
              <Pressable
                key={item.label}
                accessibilityRole="menuitem"
                accessibilityLabel={item.label}
                onPress={() => {
                  setOpen(false);
                  item.onPress();
                }}
                style={({ pressed }) => [
                  styles.item,
                  index > 0 ? { borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.divider } : null,
                  { backgroundColor: pressed ? colors.fill : 'transparent' },
                ]}
              >
                <Text style={[styles.itemText, { color: item.destructive ? colors.danger : colors.text }]}>{item.label}</Text>
              </Pressable>
            ))}
          </View>
        </View>
      </Modal>
    </View>
  );
}

const styles = StyleSheet.create({
  menu: {
    position: 'absolute',
    minWidth: 220,
    borderRadius: 16,
    shadowOpacity: 1,
    shadowRadius: 20,
    shadowOffset: { width: 0, height: 8 },
    elevation: 10,
  },
  clip: { borderRadius: 16, overflow: 'hidden' },
  item: { minHeight: 48, justifyContent: 'center', paddingHorizontal: 16 },
  itemText: { fontSize: 16 },
});
