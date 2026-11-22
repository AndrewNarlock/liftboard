import { ApiFailure } from '@/api/errors';

import {
  birthDateProblem,
  compactErrors,
  emailProblem,
  passwordProblem,
  serverFieldErrors,
  submitMessage,
  usernameProblem,
} from './forms';
import { formatWeight, kgToLb, lbToKg, parseWeight } from './units';

const TODAY = new Date('2026-11-22T12:00:00Z');

describe('form rules', () => {
  it('checks emails', () => {
    expect(emailProblem('sam@example.com')).toBeUndefined();
    expect(emailProblem(' sam@example.com ')).toBeUndefined();
    expect(emailProblem('sam@')).toBeDefined();
    expect(emailProblem('')).toBeDefined();
  });

  it('checks password length by characters', () => {
    expect(passwordProblem('123456789')).toMatch(/at least 10/);
    expect(passwordProblem('correct horse')).toBeUndefined();
    expect(passwordProblem('x'.repeat(129))).toMatch(/at most 128/);
    expect(passwordProblem('🏋'.repeat(128))).toBeUndefined();
  });

  it('checks username format', () => {
    expect(usernameProblem('sam_lifts')).toBeUndefined();
    expect(usernameProblem('ab')).toBeDefined();
    expect(usernameProblem('sam lifts')).toBeDefined();
  });

  it('allows an 18th birthday today but not tomorrow', () => {
    expect(birthDateProblem('2008-11-22', TODAY)).toBeUndefined();
    expect(birthDateProblem('2008-11-23', TODAY)).toMatch(/at least 18/);
  });

  it('rejects incomplete, impossible and absurd dates', () => {
    expect(birthDateProblem('', TODAY)).toMatch(/full date/);
    expect(birthDateProblem('1990-02-30', TODAY)).toMatch(/does not exist/);
    expect(birthDateProblem('1890-01-01', TODAY)).toMatch(/valid date/);
  });

  it('drops empty errors', () => {
    expect(compactErrors({ a: undefined, b: 'bad' })).toEqual({ b: 'bad' });
  });
});

describe('server errors', () => {
  it('maps field errors to capitalized sentences', () => {
    const failure = new ApiFailure('api', 'x', {
      status: 400,
      code: 'VALIDATION_FAILED',
      fieldErrors: [{ field: 'username', message: 'is already taken' }],
    });
    expect(serverFieldErrors(failure)).toEqual({ username: 'Is already taken.' });
    expect(serverFieldErrors(new Error('x'))).toEqual({});
  });

  it('gives a friendly message for every kind of failure', () => {
    expect(submitMessage(new ApiFailure('network', 'x'))).toMatch(/connection/);
    expect(submitMessage(new ApiFailure('timeout', 'x'))).toMatch(/slow/);
    expect(submitMessage(new ApiFailure('api', 'x', { status: 429, code: 'RATE_LIMITED' }))).toMatch(/Too many/);
    expect(submitMessage(new ApiFailure('api', 'x', { status: 400, code: 'VALIDATION_FAILED' }))).toMatch(/highlighted/);
    expect(submitMessage(new ApiFailure('api', 'stack trace', { status: 500, code: 'INTERNAL_ERROR' }))).toMatch(/our side/);
    expect(submitMessage(new ApiFailure('api', 'The email or password is incorrect.', { status: 401 }))).toBe(
      'The email or password is incorrect.',
    );
    expect(submitMessage('boom')).toMatch(/Something went wrong/);
  });
});

describe('units', () => {
  it('converts and formats weights', () => {
    expect(kgToLb(100)).toBeCloseTo(220.462, 2);
    expect(lbToKg(225)).toBe(102.06);
    expect(formatWeight(100, 'KG')).toBe('100 kg');
    expect(formatWeight(82.54, 'KG')).toBe('82.5 kg');
    expect(formatWeight(100, 'LB')).toBe('220.5 lb');
  });

  it('parses typed weights in the user unit', () => {
    expect(parseWeight('82,5', 'KG')).toBe(82.5);
    expect(parseWeight('180', 'LB')).toBe(81.65);
    expect(parseWeight('abc', 'KG')).toBeNull();
    expect(parseWeight('-5', 'KG')).toBeNull();
  });
});
