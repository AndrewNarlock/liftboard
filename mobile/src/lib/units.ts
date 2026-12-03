/** Weight units. The API always uses kilograms; the app converts for display and input. */
export type WeightUnit = 'KG' | 'LB';

/** Exact international pound. */
export const KG_PER_LB = 0.45359237;

/** Converts kilograms to pounds. */
export function kgToLb(kg: number): number {
  return kg / KG_PER_LB;
}

/** Converts pounds to kilograms, rounded to 2 decimals as the API stores them. */
export function lbToKg(lb: number): number {
  return Math.round(lb * KG_PER_LB * 100) / 100;
}

/**
 * The short name of a unit.
 *
 * @returns `kg` or `lb`
 */
export function unitLabel(unit: WeightUnit): string {
  return unit === 'KG' ? 'kg' : 'lb';
}

/**
 * Shows the number of a weight in the user's unit, with one decimal place when needed, for places
 * that style the number and the unit differently.
 *
 * @param kg the weight in kilograms
 * @param unit the unit to show
 * @returns for example `82.5` or `405`
 */
export function formatWeightNumber(kg: number, unit: WeightUnit): string {
  const value = unit === 'KG' ? kg : kgToLb(kg);
  const rounded = Math.round(value * 10) / 10;
  return Number.isInteger(rounded) ? rounded.toFixed(0) : rounded.toFixed(1);
}

/**
 * Shows a weight in the user's unit, with one decimal place when needed.
 *
 * @param kg the weight in kilograms
 * @param unit the unit to show
 * @returns for example `82.5 kg` or `181.9 lb`
 */
export function formatWeight(kg: number, unit: WeightUnit): string {
  return `${formatWeightNumber(kg, unit)} ${unitLabel(unit)}`;
}

/**
 * Shows a weight that must be reached or passed (a "Beat this" target), rounded up so the shown
 * number still beats the target: kilograms to 0.5 kg, pounds to the next whole pound.
 *
 * @param kg the weight in kilograms
 * @param unit the unit to show
 * @returns for example `120.5 kg` or `266 lb`
 */
export function formatTargetWeight(kg: number, unit: WeightUnit): string {
  if (unit === 'KG') {
    return formatWeight(Math.ceil(kg * 2 - 1e-9) / 2, 'KG');
  }
  return `${Math.ceil(kgToLb(kg) - 1e-9)} lb`;
}

/**
 * Reads a weight the user typed, in their unit, as kilograms.
 *
 * @param text the typed value; a comma works as the decimal separator
 * @param unit the unit it was typed in
 * @returns kilograms, or `null` if it is not a positive number
 */
export function parseWeight(text: string, unit: WeightUnit): number | null {
  const value = Number(text.trim().replace(',', '.'));
  if (!Number.isFinite(value) || value <= 0) {
    return null;
  }
  return unit === 'KG' ? Math.round(value * 100) / 100 : lbToKg(value);
}

/** Metres in an international mile. */
const METERS_PER_MILE = 1609.344;

/**
 * Shows a distance in the unit system that goes with the user's weight unit (kg users see
 * kilometres, lb users see miles).
 *
 * @param meters the distance in metres
 * @param unit the user's weight unit
 * @returns for example `850 m`, `2.4 km` or `1.5 mi`
 */
export function formatDistance(meters: number, unit: WeightUnit): string {
  if (unit === 'LB') {
    const miles = meters / METERS_PER_MILE;
    return `${miles < 10 ? miles.toFixed(1) : Math.round(miles).toString()} mi`;
  }
  if (meters < 1000) {
    return `${Math.round(meters / 10) * 10} m`;
  }
  const km = meters / 1000;
  return `${km < 10 ? km.toFixed(1) : Math.round(km).toString()} km`;
}
