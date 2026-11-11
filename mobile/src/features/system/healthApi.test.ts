import { createApiClient } from '@/api/client';
import { ApiFailure } from '@/api/errors';

import { fetchHealth } from './healthApi';

function clientAnswering(respond: () => Promise<Response>, timeoutMs?: number) {
  return createApiClient('https://api.example.com', { fetchImpl: respond, timeoutMs });
}

describe('fetchHealth', () => {
  it('returns the health report when the service is up', async () => {
    const body = { status: 'UP', version: '0.1.0', serverTime: '2026-11-11T09:30:00Z' };
    const client = clientAnswering(async () => Response.json(body));

    await expect(fetchHealth(client)).resolves.toEqual(body);
  });

  it('throws an api failure with the backend code when the service reports a problem', async () => {
    const client = clientAnswering(
      async () =>
        new Response(JSON.stringify({ code: 'SERVICE_UNAVAILABLE', detail: 'Down for now.', requestId: 'req-12345678' }), {
          status: 503,
          headers: { 'Content-Type': 'application/problem+json' },
        }),
    );

    const failure = await fetchHealth(client).catch((error: unknown) => error);

    expect(failure).toBeInstanceOf(ApiFailure);
    expect(failure).toMatchObject({
      kind: 'api',
      status: 503,
      code: 'SERVICE_UNAVAILABLE',
      message: 'Down for now.',
      requestId: 'req-12345678',
    });
  });

  it('throws a network failure when there is no response', async () => {
    const client = clientAnswering(async () => {
      throw new TypeError('Network request failed');
    });

    await expect(fetchHealth(client)).rejects.toMatchObject({ kind: 'network' });
  });

  it('throws a timeout failure when the server does not answer in time', async () => {
    const client = createApiClient('https://api.example.com', {
      timeoutMs: 20,
      fetchImpl: (input) =>
        new Promise<Response>((_resolve, reject) => {
          (input as Request).signal.addEventListener('abort', () =>
            reject(Object.assign(new Error('Aborted'), { name: 'AbortError' })),
          );
        }),
    });

    await expect(fetchHealth(client)).rejects.toMatchObject({ kind: 'timeout' });
  });
});
