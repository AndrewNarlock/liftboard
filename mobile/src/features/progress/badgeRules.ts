import type { Achievement, AchievementGoal } from '@/api/schema';
import type { IconName } from '@/components/Icon';
import { formatWeight, type WeightUnit } from '@/lib/units';
import type { PlateKey } from '@/theme';

/** A badge's section on the achievements page. */
export type AchievementCategory = Achievement['category'];
/** A badge's frame. */
export type BadgeTier = Achievement['tier'];

/** The sections in the order the page shows them, with their headings. */
export const CATEGORY_LABELS: Readonly<Record<AchievementCategory, string>> = {
  GETTING_STARTED: 'Getting started',
  SHOWING_UP: 'Showing up',
  STREAKS: 'Streaks',
  STRENGTH: 'Strength',
  BOARDS: 'Gyms and boards',
  SOCIAL: 'Social',
  PREMIUM: 'Premium',
  SECRET: 'Secret',
};

/** The frame names, for screen readers and the badge sheet. */
export const TIER_LABELS: Readonly<Record<BadgeTier, string>> = {
  BRONZE: 'Bronze',
  SILVER: 'Silver',
  GOLD: 'Gold',
  PLATINUM: 'Platinum',
};

/**
 * Frame colors. The frame is decoration around a centre that carries its own contrast, so these
 * do not need to meet text contrast.
 */
export const TIER_COLORS: Readonly<Record<BadgeTier, string>> = {
  BRONZE: '#B5743B',
  SILVER: '#A7B0BA',
  GOLD: '#F5C542',
  PLATINUM: '#7FD8EA',
};

/** How a tier's badge is drawn. Harder tiers get more points, more shine and, at the top, motion. */
export interface TierLook {
  /** Points around the edge: 0 for a plain circle, else a star burst with this many points. */
  readonly points: 0 | 8 | 12 | 16;
  /** The centre disc's width, as a share of the badge's width. */
  readonly disc: number;
  /** A ring between the burst and the disc, or null for none. */
  readonly rim: string | null;
  /** A soft highlight over the top half of the disc. */
  readonly gloss: boolean;
  /** Little four-point stars around the badge. */
  readonly sparkles: number;
  /** A faint halo of the tier's color behind the badge. */
  readonly glow: boolean;
  /** A band of light that sweeps across the disc every few seconds. */
  readonly shimmer: boolean;
}

/**
 * The look of each tier, from plain to flashy: bronze is a flat circle; silver an eight-point
 * rosette with a light rim; gold a twelve-point burst with a gloss and a sparkle; platinum a
 * sixteen-point burst with a halo, sparkles and a moving shimmer. A badge not yet earned keeps its
 * tier's outline in grey, so you can see what you are working toward, but none of the shine.
 */
export const TIER_LOOKS: Readonly<Record<BadgeTier, TierLook>> = {
  BRONZE: { points: 0, disc: 0.82, rim: null, gloss: false, sparkles: 0, glow: false, shimmer: false },
  SILVER: { points: 8, disc: 0.68, rim: '#EEF1F4', gloss: true, sparkles: 0, glow: false, shimmer: false },
  GOLD: { points: 12, disc: 0.64, rim: '#B8860B', gloss: true, sparkles: 1, glow: false, shimmer: false },
  PLATINUM: { points: 16, disc: 0.62, rim: '#E6FBFF', gloss: true, sparkles: 3, glow: true, shimmer: true },
};

/**
 * The angles of the squares that make a star burst: each square adds four points.
 *
 * @param points 8, 12 or 16; 0 gives none (a plain circle)
 * @returns degrees, starting at 0
 */
export function burstAngles(points: TierLook['points']): readonly number[] {
  const squares = points / 4;
  return Array.from({ length: squares }, (_, i) => (90 / squares) * i);
}

/** What is drawn in the middle of a badge. */
export type BadgeArt =
  | { readonly kind: 'plate'; readonly plate: PlateKey; readonly text: string }
  | { readonly kind: 'icon'; readonly icon: IconName }
  | { readonly kind: 'hidden' };

const PLATE_LIFTS: Readonly<Record<string, PlateKey>> = { bench: 'BENCH', squat: 'SQUAT', deadlift: 'DEADLIFT' };

const ICONS: Readonly<Record<string, IconName>> = {
  first_rep: 'barbell',
  big_three: 'barbell',
  hello_gym: 'comment',
  training_partner: 'user-plus',
  spotter: 'user-plus',
  comeback: 'arrow-up',
  new_best: 'arrow-up',
  always_improving: 'arrow-up',
  relentless: 'arrow-up',
  gym_hopper: 'pin',
  road_warrior: 'map',
  overtaker: 'arrow-up',
  crew: 'user',
  following: 'user',
  crowd_favorite: 'heart',
  verified_best: 'check',
  early_bird: 'sun',
  night_owl: 'moon',
  new_year: 'plus',
  founding_lifter: 'user',
};

const CATEGORY_ICONS: Readonly<Record<AchievementCategory, IconName>> = {
  GETTING_STARTED: 'check',
  SHOWING_UP: 'barbell',
  STREAKS: 'feed',
  STRENGTH: 'barbell',
  BOARDS: 'trophy',
  SOCIAL: 'user',
  PREMIUM: 'check',
  SECRET: 'sun',
};

/**
 * Decides what a badge shows: plate clubs show the number of plates on the lift's plate color, total
 * clubs show the pounds on the total's color, a secret not yet earned shows nothing, and the rest
 * show an icon for what they are about.
 *
 * @param achievement the achievement
 */
export function badgeArt(achievement: Pick<Achievement, 'key' | 'category' | 'secret' | 'earned'>): BadgeArt {
  if (achievement.secret && !achievement.earned) {
    return { kind: 'hidden' };
  }
  const plate = /^(bench|squat|deadlift)_(\d)_plates?$/.exec(achievement.key);
  if (plate) {
    return { kind: 'plate', plate: PLATE_LIFTS[plate[1] as string] as PlateKey, text: plate[2] as string };
  }
  const club = /^club_(\d+)$/.exec(achievement.key);
  if (club) {
    const pounds = Number(club[1]);
    return { kind: 'plate', plate: 'TOTAL', text: `${pounds / 1000}K` };
  }
  return { kind: 'icon', icon: ICONS[achievement.key] ?? CATEGORY_ICONS[achievement.category] };
}

/**
 * Says how far along a badge is, for under its name.
 *
 * @param goal the goal from the server
 * @param unit the lifter's weight unit
 * @returns for example "7 of 10" or "60 kg of 100 kg"
 */
export function goalText(goal: AchievementGoal, unit: WeightUnit): string {
  switch (goal.unit) {
    case 'COUNT':
      return `${Math.floor(goal.current)} of ${goal.target}`;
    case 'KG':
      return `${formatWeight(goal.current, unit)} of ${formatWeight(goal.target, unit)}`;
    case 'DONE':
      return goal.current >= goal.target ? 'Done' : 'Not yet';
  }
}

/**
 * How full a progress bar is.
 *
 * @param goal the goal
 * @returns 0 to 1
 */
export function goalFraction(goal: AchievementGoal): number {
  if (goal.target <= 0) {
    return 1;
  }
  return Math.max(0, Math.min(1, goal.current / goal.target));
}

/**
 * How far through the current level the lifter is.
 *
 * @param level the level from the server
 * @returns the XP into this level, the XP this level needs (0 at the top), and 0 to 1
 */
export function levelProgress(level: { totalXp: number; levelStartXp: number; nextLevelXp?: number | null }): {
  readonly into: number;
  readonly needed: number;
  readonly fraction: number;
} {
  const into = level.totalXp - level.levelStartXp;
  if (level.nextLevelXp == null) {
    return { into, needed: 0, fraction: 1 };
  }
  const needed = level.nextLevelXp - level.levelStartXp;
  return { into, needed, fraction: needed > 0 ? Math.max(0, Math.min(1, into / needed)) : 1 };
}

/**
 * Groups badges into the page's sections, in order, leaving out empty sections.
 *
 * @param achievements the badges, in the server's order
 */
export function bySection(
  achievements: readonly Achievement[],
): readonly { readonly category: AchievementCategory; readonly items: readonly Achievement[] }[] {
  return (Object.keys(CATEGORY_LABELS) as AchievementCategory[])
    .map((category) => ({ category, items: achievements.filter((a) => a.category === category) }))
    .filter((section) => section.items.length > 0);
}

/**
 * The text a "Share to feed" post starts with.
 *
 * @param name the badge's name
 */
export function shareText(name: string): string {
  return `I just earned the ${name} badge on LiftBoard!`;
}
