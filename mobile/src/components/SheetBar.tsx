import { Pressable, StyleSheet, Text, View } from 'react-native';

import { useTheme } from '@/theme';

/** A text button in a {@link SheetBar}. */
export interface SheetBarAction {
  readonly label: string;
  readonly onPress: () => void;
}

/** Props for {@link SheetBar}. */
export interface SheetBarProps {
  /** The sheet's title, centered and announced as a header. */
  readonly title: string;
  /** A text button at the left, such as Cancel. */
  readonly left?: SheetBarAction;
  /** A text button at the right, such as Done. */
  readonly right?: SheetBarAction;
}

/** The bar at the top of a sheet that slides up over the app: a title between two text buttons. */
export function SheetBar({ title, left, right }: SheetBarProps) {
  const { colors } = useTheme();
  return (
    <View style={[styles.bar, { borderBottomColor: colors.divider }]}>
      <View style={styles.side}>{left ? <BarButton action={left} /> : null}</View>
      <Text accessibilityRole="header" numberOfLines={1} style={[styles.title, { color: colors.text }]}>
        {title}
      </Text>
      <View style={[styles.side, styles.end]}>{right ? <BarButton action={right} bold /> : null}</View>
    </View>
  );
}

function BarButton({ action, bold = false }: { readonly action: SheetBarAction; readonly bold?: boolean }) {
  const { colors } = useTheme();
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={action.label}
      onPress={action.onPress}
      hitSlop={8}
      style={({ pressed }) => [styles.button, { opacity: pressed ? 0.6 : 1 }]}
    >
      <Text style={[styles.buttonText, { color: colors.text, fontWeight: bold ? '700' : '400' }]}>{action.label}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  bar: { flexDirection: 'row', alignItems: 'center', minHeight: 52, paddingHorizontal: 8, borderBottomWidth: StyleSheet.hairlineWidth },
  side: { width: 88, alignItems: 'flex-start' },
  end: { alignItems: 'flex-end' },
  title: { flex: 1, textAlign: 'center', fontSize: 17, fontWeight: '600' },
  button: { minHeight: 44, justifyContent: 'center', paddingHorizontal: 8 },
  buttonText: { fontSize: 17 },
});
