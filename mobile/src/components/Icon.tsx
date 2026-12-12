import { Image, type ImageSourcePropType, type ImageStyle, type StyleProp } from 'react-native';

/**
 * The app's line icons: 24-point, 2-point strokes, drawn once as black PNGs (assets/icons) and
 * tinted with a theme color, so they need no icon or SVG library.
 */
const SOURCES = {
  'arrow-up': require('../../assets/icons/arrow-up.png'),
  barbell: require('../../assets/icons/barbell.png'),
  bell: require('../../assets/icons/bell.png'),
  calendar: require('../../assets/icons/calendar.png'),
  check: require('../../assets/icons/check.png'),
  'chevron-down': require('../../assets/icons/chevron-down.png'),
  'chevron-left': require('../../assets/icons/chevron-left.png'),
  'chevron-right': require('../../assets/icons/chevron-right.png'),
  clipboard: require('../../assets/icons/clipboard.png'),
  close: require('../../assets/icons/close.png'),
  comment: require('../../assets/icons/comment.png'),
  edit: require('../../assets/icons/edit.png'),
  feed: require('../../assets/icons/feed.png'),
  heart: require('../../assets/icons/heart.png'),
  'heart-filled': require('../../assets/icons/heart-filled.png'),
  locate: require('../../assets/icons/locate.png'),
  map: require('../../assets/icons/map.png'),
  minus: require('../../assets/icons/minus.png'),
  moon: require('../../assets/icons/moon.png'),
  more: require('../../assets/icons/more.png'),
  phone: require('../../assets/icons/phone.png'),
  pin: require('../../assets/icons/pin.png'),
  plus: require('../../assets/icons/plus.png'),
  search: require('../../assets/icons/search.png'),
  settings: require('../../assets/icons/settings.png'),
  sliders: require('../../assets/icons/sliders.png'),
  sun: require('../../assets/icons/sun.png'),
  trophy: require('../../assets/icons/trophy.png'),
  user: require('../../assets/icons/user.png'),
  'user-plus': require('../../assets/icons/user-plus.png'),
} satisfies Record<string, ImageSourcePropType>;

/** The names of the available icons. */
export type IconName = keyof typeof SOURCES;

/** Props for {@link Icon}. */
export interface IconProps {
  readonly name: IconName;
  /** The tint, from the theme. */
  readonly color: string;
  /** Width and height in points. */
  readonly size?: number;
  readonly style?: StyleProp<ImageStyle>;
}

/**
 * A tinted line icon. Icons are decoration: the button or row around one carries the label that
 * screen readers announce.
 */
export function Icon({ name, color, size = 24, style }: IconProps) {
  return (
    <Image
      source={SOURCES[name]}
      accessible={false}
      accessibilityElementsHidden
      importantForAccessibility="no-hide-descendants"
      style={[{ width: size, height: size, tintColor: color }, style]}
    />
  );
}
