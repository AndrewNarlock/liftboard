import { ApiFailure } from '@/api/errors';

import { createQueryClient, shouldRetry } from './queryClient';

describe('shouldRetry', () => {
  it('retries failures that could succeed next time, up to twice', () => {
    const offline = new ApiFailure('network', 'x');

    expect(shouldRetry(0, offline)).toBe(true);
    expect(shouldRetry(1, offline)).toBe(true);
    expect(shouldRetry(2, offline)).toBe(false);
  });

  it('retries server-side errors', () => {
    expect(shouldRetry(0, new ApiFailure('api', 'x', { status: 503 }))).toBe(true);
  });

  it.each([400, 401, 403, 404, 409])('never retries a request the server rejected (%i)', (status) => {
    expect(shouldRetry(0, new ApiFailure('api', 'x', { status }))).toBe(false);
  });

  it('retries unknown errors', () => {
    expect(shouldRetry(0, new Error('surprise'))).toBe(true);
  });
});

describe('createQueryClient', () => {
  it('uses the shared retry rule and never retries mutations', () => {
    const defaults = createQueryClient().getDefaultOptions();

    expect(defaults.queries?.retry).toBe(shouldRetry);
    expect(defaults.mutations?.retry).toBe(false);
  });
});
