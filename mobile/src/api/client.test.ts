import { createApiClient } from './client';

describe('createApiClient', () => {
  it('calls the backend at the configured base URL and asks for JSON', async () => {
    const fetchImpl = jest.fn(async (_input: RequestInfo | URL) =>
      new Response(JSON.stringify({ status: 'UP', version: '1.0.0', serverTime: '2026-11-11T09:30:00Z' }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    );
    const client = createApiClient('https://api.example.com', { fetchImpl });

    const { data, error } = await client.GET('/api/v1/health');

    expect(error).toBeUndefined();
    expect(data).toEqual({ status: 'UP', version: '1.0.0', serverTime: '2026-11-11T09:30:00Z' });
    const request = fetchImpl.mock.calls[0]?.[0] as Request;
    expect(request.url).toBe('https://api.example.com/api/v1/health');
    expect(request.headers.get('Accept')).toContain('application/json');
  });

  it('returns the parsed error body for an error status', async () => {
    const problem = { code: 'SERVICE_UNAVAILABLE', status: 503, title: 't', detail: 'd', type: 'urn:x' };
    const fetchImpl = jest.fn(async () =>
      new Response(JSON.stringify(problem), { status: 503, headers: { 'Content-Type': 'application/problem+json' } }),
    );
    const client = createApiClient('https://api.example.com', { fetchImpl });

    const { data, error, response } = await client.GET('/api/v1/health');

    expect(data).toBeUndefined();
    expect(response.status).toBe(503);
    expect(error).toEqual(problem);
  });

  it('aborts a request that takes longer than the timeout', async () => {
    const fetchImpl = jest.fn(
      (input: RequestInfo | URL) =>
        new Promise<Response>((_resolve, reject) => {
          (input as Request).signal.addEventListener('abort', () =>
            reject(Object.assign(new Error('Aborted'), { name: 'AbortError' })),
          );
        }),
    );
    const client = createApiClient('https://api.example.com', { fetchImpl, timeoutMs: 20 });

    await expect(client.GET('/api/v1/health')).rejects.toMatchObject({ name: 'AbortError' });
  });
});
