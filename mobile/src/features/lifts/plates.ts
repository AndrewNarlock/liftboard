import type { WeightUnit } from '@/lib/units';

/**
 * Loading a barbell: which plates go on each side for a weight. Standard competition bars and
 * plates; kilogram plates use the competition colors, and pound plates follow the same colors.
 */

/** A plate: its weight in the user's unit and the color it is painted. */
export interface Plate {
  readonly weight: number;
  /** One of the lift plate colors, or a neutral for small plates. */
  readonly color: 'red' | 'blue' | 'yellow' | 'green' | 'white' | 'black' | 'silver';
}

/** The empty bar: 20 kg, or 45 lb. */
export const BAR_WEIGHT: Readonly<Record<WeightUnit, number>> = { KG: 20, LB: 45 };

/** The plates in a standard set, heaviest first. */
export const PLATE_SETS: Readonly<Record<WeightUnit, readonly Plate[]>> = {
  KG: [
    { weight: 25, color: 'red' },
    { weight: 20, color: 'blue' },
    { weight: 15, color: 'yellow' },
    { weight: 10, color: 'green' },
    { weight: 5, color: 'white' },
    { weight: 2.5, color: 'black' },
    { weight: 1.25, color: 'silver' },
  ],
  LB: [
    { weight: 45, color: 'blue' },
    { weight: 35, color: 'yellow' },
    { weight: 25, color: 'green' },
    { weight: 10, color: 'white' },
    { weight: 5, color: 'black' },
    { weight: 2.5, color: 'silver' },
  ],
};

/**
 * The plates for one side of the bar, heaviest first.
 *
 * @param total the weight on the bar, in the user's unit
 * @param unit the unit
 * @returns the plates, an empty list for the bar alone, or `null` when standard plates cannot make
 *     the weight exactly
 */
export function platesPerSide(total: number, unit: WeightUnit): Plate[] | null {
  let side = (total - BAR_WEIGHT[unit]) / 2;
  if (side < -1e-9) {
    return null;
  }
  const plates: Plate[] = [];
  for (const plate of PLATE_SETS[unit]) {
    while (side >= plate.weight - 1e-9) {
      plates.push(plate);
      side -= plate.weight;
    }
  }
  return Math.abs(side) < 1e-6 ? plates : null;
}

/**
 * Says which plates go on a side.
 *
 * @returns for example `2 × 20 kg, 1 × 10 kg`
 */
export function describePlates(plates: readonly Plate[], unit: WeightUnit): string {
  const counts = new Map<number, number>();
  for (const plate of plates) {
    counts.set(plate.weight, (counts.get(plate.weight) ?? 0) + 1);
  }
  const name = unit === 'KG' ? 'kg' : 'lb';
  return [...counts].map(([weight, count]) => `${count} × ${weight} ${name}`).join(', ');
}
