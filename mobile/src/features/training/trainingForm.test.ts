import { ApiFailure } from '@/api/errors';

import {
  addDays,
  addMonths,
  dayTitle,
  localDay,
  monthGrid,
  monthTitle,
  nextSet,
  parseReps,
  parseSetWeight,
  readSets,
  setText,
  shortDay,
  toDrafts,
  trainingMessage,
} from './trainingForm';

describe('set rows', () => {
  it('reads weights in either unit, with blank as 0 for body-weight exercises', () => {
    expect(parseSetWeight('60', 'KG')).toBe(60);
    expect(parseSetWeight('82,5', 'KG')).toBe(82.5);
    expect(parseSetWeight('', 'KG')).toBe(0);
    expect(parseSetWeight('  ', 'LB')).toBe(0);
    expect(parseSetWeight('135', 'LB')).toBe(61.23);
    expect(parseSetWeight('1000', 'KG')).toBe(1000);
    expect(parseSetWeight('1000.5', 'KG')).toBeNull();
    expect(parseSetWeight('2300', 'LB')).toBeNull();
    expect(parseSetWeight('-5', 'KG')).toBeNull();
    expect(parseSetWeight('abc', 'KG')).toBeNull();
  });

  it('reads reps as whole numbers, allowing 0 only in a workout', () => {
    expect(parseReps('8', 1)).toBe(8);
    expect(parseReps(' 12 ', 1)).toBe(12);
    expect(parseReps('0', 1)).toBeNull();
    expect(parseReps('0', 0)).toBe(0);
    expect(parseReps('100', 0)).toBe(100);
    expect(parseReps('101', 0)).toBeNull();
    expect(parseReps('7.5', 0)).toBeNull();
    expect(parseReps('', 0)).toBeNull();
  });

  it('copies the last row for a new set, or starts with 8 reps', () => {
    expect(nextSet([])).toEqual({ weight: '', reps: '8' });
    expect(nextSet([{ weight: '60', reps: '10' }, { weight: '65', reps: '6' }])).toEqual({ weight: '65', reps: '6' });
  });

  it('turns API sets into rows in the user unit', () => {
    const drafts = toDrafts([{ exerciseId: 'e1', name: 'Bench Press', sets: [{ weightKg: 61.23, reps: 8 }] }], 'LB');
    expect(drafts).toEqual([{ exerciseId: 'e1', name: 'Bench Press', sets: [{ weight: '135', reps: '8' }] }]);
  });

  it('checks every row and names the first problem', () => {
    const bench = { exerciseId: 'e1', name: 'Bench Press', sets: [{ weight: '60', reps: '8' }, { weight: '', reps: '0' }] };

    expect(readSets([bench], 'KG', 0)).toEqual({
      ok: true,
      sets: [
        [
          { weightKg: 60, reps: 8 },
          { weightKg: 0, reps: 0 },
        ],
      ],
    });
    expect(readSets([bench], 'KG', 1)).toEqual({ ok: false, message: 'Bench Press, set 2: enter 1 to 100 reps.' });
    expect(readSets([{ ...bench, sets: [{ weight: 'x', reps: '5' }] }], 'LB', 1)).toEqual({
      ok: false,
      message: 'Bench Press, set 1: enter a weight from 0 to 2204 lb.',
    });
    expect(readSets([], 'KG', 1)).toEqual({ ok: false, message: 'Add at least one exercise.' });
    expect(readSets([{ ...bench, sets: [] }], 'KG', 1)).toEqual({ ok: false, message: 'Add a set to Bench Press.' });
  });

  it('shows a set as weight and reps, body weight, or skipped', () => {
    expect(setText({ weightKg: 60, reps: 8 }, 'KG')).toBe('60 kg × 8');
    expect(setText({ weightKg: 0, reps: 12 }, 'KG')).toBe('Body weight × 12');
    expect(setText({ weightKg: 60, reps: 0 }, 'KG')).toBe('Skipped');
  });

  it('explains failed requests in plain words', () => {
    const invalid = (field: string, message: string) =>
      new ApiFailure('api', 'x', { status: 400, code: 'VALIDATION_FAILED', fieldErrors: [{ field, message }] });
    expect(trainingMessage(invalid('performedOn', 'at most 10 workouts a day'))).toBe('You can save up to 10 workouts a day.');
    expect(trainingMessage(invalid('performedOn', 'must be a day from 2000-01-01 to today'))).toBe(
      'Pick a day that is not in the future.',
    );
    expect(trainingMessage(invalid('exercises[0].exerciseId', 'is not one of your exercises'))).toMatch(/no longer in your list/);
    expect(trainingMessage(invalid('exercises[0].sets[0].reps', 'must be 1 to 100'))).toMatch(/numbers were not accepted/);
    const limit = new ApiFailure('api', 'Free accounts can have 4 routines.', { status: 409, code: 'CONFLICT' });
    expect(trainingMessage(limit)).toBe('Free accounts can have 4 routines.');
  });
});

describe('days and months', () => {
  it('uses the phone calendar day', () => {
    expect(localDay(new Date(2026, 11, 7, 23, 59))).toBe('2026-12-07');
    expect(localDay(new Date(2026, 0, 3))).toBe('2026-01-03');
  });

  it('moves between months and days across year ends', () => {
    expect(addMonths('2026-12', 1)).toBe('2027-01');
    expect(addMonths('2026-01', -1)).toBe('2025-12');
    expect(addMonths('2026-05', -17)).toBe('2024-12');
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01');
    expect(addDays('2026-03-01', -1)).toBe('2026-02-28');
  });

  it('names months and days', () => {
    expect(monthTitle('2026-12')).toBe('December 2026');
    expect(dayTitle('2026-12-07')).toBe('Monday, December 7');
    expect(shortDay('2026-12-07')).toBe('Dec 7');
  });

  it('lays a month out in weeks starting on Sunday', () => {
    // December 2026 starts on a Tuesday and has 31 days.
    const weeks = monthGrid('2026-12');
    expect(weeks).toHaveLength(5);
    expect(weeks[0]).toEqual([null, null, '2026-12-01', '2026-12-02', '2026-12-03', '2026-12-04', '2026-12-05']);
    expect(weeks[4]).toEqual(['2026-12-27', '2026-12-28', '2026-12-29', '2026-12-30', '2026-12-31', null, null]);
    expect(weeks.every((week) => week.length === 7)).toBe(true);
    // February 2026 starts on a Sunday: exactly 4 weeks.
    expect(monthGrid('2026-02')).toHaveLength(4);
  });
});
