import { checkLiftForm, isBodyWeightFresh, type LiftFormValues } from './liftForm';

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
    expect(checkLiftForm({ ...VALID, liftType: 'OHP', weight: '301' }, 'KG', 82.5, true).errors.weightKg).toBe(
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
