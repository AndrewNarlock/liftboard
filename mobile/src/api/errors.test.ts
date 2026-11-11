import { ApiFailure, fromThrown, toApiFailure } from './errors';

describe('toApiFailure', () => {
  it('reads the backend error format', () => {
    const failure = toApiFailure(400, {
      type: 'urn:liftboard:problem:validation-failed',
      title: 'Validation failed',
      status: 400,
      detail: 'One or more fields are invalid.',
      code: 'VALIDATION_FAILED',
      requestId: 'req-12345678',
      errors: [{ field: 'reps', message: 'must be between 1 and 10' }],
    });

    expect(failure).toBeInstanceOf(ApiFailure);
    expect(failure.kind).toBe('api');
    expect(failure.status).toBe(400);
    expect(failure.code).toBe('VALIDATION_FAILED');
    expect(failure.message).toBe('One or more fields are invalid.');
    expect(failure.requestId).toBe('req-12345678');
    expect(failure.fieldErrors).toEqual([{ field: 'reps', message: 'must be between 1 and 10' }]);
  });

  it('drops field errors that are not in the expected shape', () => {
    const failure = toApiFailure(400, {
      code: 'VALIDATION_FAILED',
      detail: 'Invalid.',
      errors: [{ field: 'reps', message: 'too many' }, { field: 7 }, 'oops', null],
    });

    expect(failure.fieldErrors).toEqual([{ field: 'reps', message: 'too many' }]);
  });

  it.each([
    ['an HTML page from a proxy', '<html>Bad Gateway</html>'],
    ['an empty body', undefined],
    ['null', null],
    ['JSON in another format', { message: 'nope' }],
    ['a non-string code', { code: 42 }],
  ])('falls back to a generic failure for %s', (_name, body) => {
    const failure = toApiFailure(502, body);

    expect(failure.kind).toBe('api');
    expect(failure.status).toBe(502);
    expect(failure.code).toBeUndefined();
    expect(failure.message).toBe('Request failed (502).');
    expect(failure.fieldErrors).toEqual([]);
  });

  it('uses a generic message when the detail is missing', () => {
    expect(toApiFailure(409, { code: 'CONFLICT' }).message).toBe('Request failed (409).');
  });
});

describe('fromThrown', () => {
  it('reports an aborted request as a timeout', () => {
    const abort = Object.assign(new Error('Aborted'), { name: 'AbortError' });

    expect(fromThrown(abort).kind).toBe('timeout');
  });

  it.each([new TypeError('Network request failed'), 'boom', undefined, null, 42])(
    'reports anything else as a network failure (%p)',
    (thrown) => {
      const failure = fromThrown(thrown);

      expect(failure.kind).toBe('network');
      expect(failure.message).toBe('Could not reach the server.');
    },
  );

  it('passes an existing ApiFailure through unchanged', () => {
    const original = new ApiFailure('api', 'Nope', { status: 403, code: 'FORBIDDEN' });

    expect(fromThrown(original)).toBe(original);
  });
});

describe('ApiFailure.isRetryable', () => {
  it.each([
    [new ApiFailure('network', 'x'), true],
    [new ApiFailure('timeout', 'x'), true],
    [new ApiFailure('api', 'x', { status: 500 }), true],
    [new ApiFailure('api', 'x', { status: 503 }), true],
    [new ApiFailure('api', 'x', { status: 429 }), true],
    [new ApiFailure('api', 'x', { status: 400 }), false],
    [new ApiFailure('api', 'x', { status: 401 }), false],
    [new ApiFailure('api', 'x', { status: 404 }), false],
  ])('%#', (failure, expected) => {
    expect(failure.isRetryable).toBe(expected);
  });
});
