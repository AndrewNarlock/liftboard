import { Image, StyleSheet, Text, View } from 'react-native';

import { absoluteUrl } from '@/api/client';
import { useTheme } from '@/theme';

/** Props for {@link Avatar}. */
export interface AvatarProps {
  /** The signed avatar URL from the API, or none. */
  readonly url?: string | null;
  /** Used for the initial when there is no picture, and for screen readers. */
  readonly name: string;
  /** Diameter in points. */
  readonly size?: number;
}

/** A round profile picture, or the first letter of the name when there is none. */
export function Avatar({ url, name, size = 96 }: AvatarProps) {
  const { colors } = useTheme();
  const shape = { width: size, height: size, borderRadius: size / 2 };
  if (url) {
    return (
      <Image
        accessibilityLabel={`${name}'s profile picture`}
        source={{ uri: absoluteUrl(url) }}
        style={[shape, { backgroundColor: colors.surface }]}
      />
    );
  }
  return (
    <View
      accessibilityLabel={`${name} has no profile picture`}
      style={[shape, styles.placeholder, { backgroundColor: colors.border }]}
    >
      <Text style={{ color: colors.text, fontSize: size * 0.4, fontWeight: '700' }}>
        {name.charAt(0).toUpperCase()}
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  placeholder: { alignItems: 'center', justifyContent: 'center' },
});
