import { boardRow } from '@/test/fixtures';

import { checkLiftForm, estimateOneRepMaxKg, isBodyWeightFresh, previewRank, type LiftFormValues } from './liftForm';
import { BAR_WEIGHT, describePlates, platesPerSide } from './plates';

const NOW = new Date('2026-11-27T12:00:00Z');
const VALID: LiftFormValues = { liftType: 'SQUAT', weight: '140', reps: '5', bodyWeight: '82.5', note: '' };

describe('isBodyWeightFresh', () => {
  it('accepts a weight under 30 days old', () => {
    expect(isBodyWeightFresh('2026-11-20T08:00:00Z', NOW)).toBe(true);
    expect(isBodyWeightFresh('2026-10-29T12:00:01Z', NOW)).toBe(true);
  });

  it('refuses an old or missing weight', () => {
    expect(isBodyWeightFresh('2026-10-28T12:00:00Z', NOW)).toBe(false);
    expect(isBodyWeightFresh(null, NOW)).toBe(false);
    expect(isBodyWeightFresh(undefined, NOW)).toBe(false);
  });
});

describe('checkLiftForm', () => {
  it('builds a request in kilograms', () => {
    expect(checkLiftForm(VALID, 'KG', 82.5, true)).toEqual({
      errors: {},
      request: { liftType: 'SQUAT', weightKg: 140, reps: 5 },
    });
  });

  it('converts pounds and sends a changed body weight and a note', () => {
    const result = checkLiftForm({ ...VALID, weight: '315', bodyWeight: '185', note: '  belt  ' }, 'LB', 82.5, true);
    expect(result.request).toEqual({ liftType: 'SQUAT', weightKg: 142.88, reps: 5, bodyWeightKg: 83.91, note: 'belt' });
  });

  it('sends the body weight when the last one is old, even if it did not change', () => {
    expect(checkLiftForm(VALID, 'KG', 82.5, false).request?.bodyWeightKg).toBe(82.5);
  });

  it('needs a lift, a weight, 1 to 10 reps and a body weight', () => {
    const { errors, request } = checkLiftForm({ liftType: null, weight: '', reps: '11', bodyWeight: '', note: '' }, 'KG', null, false);
    expect(request).toBeUndefined();
    expect(Object.keys(errors).sort()).toEqual(['bodyWeightKg', 'liftType', 'reps', 'weightKg']);
    expect(errors.weightKg).toBe('Enter the weight in kg.');
  });

  it('checks each lift against its ceiling', () => {
    expect(checkLiftForm({ ...VALID, liftType: 'BENCH', weight: '451' }, 'KG', 82.5, true).errors.weightKg).toBe(
      'That weight is outside what this lift allows.',
    );
    expect(checkLiftForm({ ...VALID, liftType: 'DEADLIFT', weight: '600' }, 'KG', 82.5, true).errors).toEqual({});
    expect(checkLiftForm({ ...VALID, weight: '0.5' }, 'KG', 82.5, true).errors.weightKg).toBeDefined();
  });

  it('checks the body weight range and format, and the note length', () => {
    expect(checkLiftForm({ ...VALID, bodyWeight: '20' }, 'KG', null, false).errors.bodyWeightKg).toContain('between 25 and 350');
    expect(checkLiftForm({ ...VALID, bodyWeight: 'abc' }, 'LB', null, false).errors.bodyWeightKg).toBe('Enter your body weight in lb.');
    expect(checkLiftForm({ ...VALID, note: 'x'.repeat(281) }, 'KG', 82.5, true).errors.note).toBeDefined();
    expect(checkLiftForm({ ...VALID, reps: '2.5' }, 'KG', 82.5, true).errors.reps).toBe('Enter 1 to 10 reps.');
  });

  it('does not need a body weight when a recent one is on file', () => {
    expect(checkLiftForm({ ...VALID, bodyWeight: '' }, 'KG', 82.5, true).request).toEqual({ liftType: 'SQUAT', weightKg: 140, reps: 5 });
  });
});

describe('estimateOneRepMaxKg', () => {
  it('matches the server: a single is the weight, more reps use Epley rounded like the server', () => {
    expect(estimateOneRepMaxKg(140, 1)).toBe(140);
    expect(estimateOneRepMaxKg(140, 5)).toBe(163.34);
    expect(estimateOneRepMaxKg(100, 10)).toBe(133.33);
    expect(estimateOneRepMaxKg(60.25, 3)).toBe(66.28);
  });
});

describe('previewRank', () => {
  const rows = [boardRow(1, 'jo', { scoreKg: 190, reps: 1 }), boardRow(2, 'ann', { scoreKg: 180, reps: 3 })];

  it('ranks by weight, then reps, with full ties going to the earlier lift', () => {
    expect(previewRank({ rows }, 200, 1)).toEqual({ kind: 'record' });
    expect(previewRank({ rows }, 185, 1)).toEqual({ kind: 'place', rank: 2 });
    expect(previewRank({ rows }, 180, 4)).toEqual({ kind: 'place', rank: 2 });
    expect(previewRank({ rows }, 180, 3)).toEqual({ kind: 'place', rank: 3 });
    expect(previewRank({ rows }, 180, 1)).toEqual({ kind: 'place', rank: 3 });
    expect(previewRank({ rows }, 190, 2)).toEqual({ kind: 'record' });
    expect(previewRank({ rows: [] }, 50, 1)).toEqual({ kind: 'record' });
  });

  it('never ranks a lighter set above a heavier one, whatever its estimate', () => {
    // 175 × 10 estimates to 233, but only 175 kg was lifted.
    expect(previewRank({ rows }, 175, 10)).toEqual({ kind: 'place', rank: 3 });
  });

  it('keeps my place when my best is as good, and ignores my own row', () => {
    const me = boardRow(2, 'sam', { scoreKg: 180, reps: 2, isViewer: true });
    expect(previewRank({ rows: [rows[0]!, me], viewer: me }, 170, 5)).toEqual({ kind: 'unchanged', bestKg: 180, rank: 2 });
    expect(previewRank({ rows: [rows[0]!, me], viewer: me }, 180, 2)).toEqual({ kind: 'unchanged', bestKg: 180, rank: 2 });
    expect(previewRank({ rows: [rows[0]!, me], viewer: me }, 180, 3)).toEqual({ kind: 'place', rank: 2 });
    expect(previewRank({ rows: [rows[0]!, me], viewer: me }, 185, 1)).toEqual({ kind: 'place', rank: 2 });
  });

  it('does not guess below the first page', () => {
    expect(previewRank({ rows, nextCursor: 'next' }, 100, 1)).toEqual({ kind: 'unknown' });
    expect(previewRank({ rows, nextCursor: 'next' }, 185, 1)).toEqual({ kind: 'place', rank: 2 });
  });
});

describe('platesPerSide', () => {
  it('loads kilogram and pound bars heaviest plate first', () => {
    expect(describePlates(platesPerSide(140, 'KG')!, 'KG')).toBe('2 × 25 kg, 1 × 10 kg');
    expect(describePlates(platesPerSide(102.5, 'KG')!, 'KG')).toBe('1 × 25 kg, 1 × 15 kg, 1 × 1.25 kg');
    expect(describePlates(platesPerSide(225, 'LB')!, 'LB')).toBe('2 × 45 lb');
    expect(platesPerSide(140, 'KG')![0]?.color).toBe('red');
  });

  it('knows the empty bar, and says when plates cannot make the weight', () => {
    expect(platesPerSide(BAR_WEIGHT.KG, 'KG')).toEqual([]);
    expect(platesPerSide(101, 'KG')).toBeNull();
    expect(platesPerSide(15, 'KG')).toBeNull();
    expect(platesPerSide(46, 'LB')).toBeNull();
  });
});
