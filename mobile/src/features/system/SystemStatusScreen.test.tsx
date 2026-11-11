import { fireEvent, screen, waitFor } from '@testing-library/react-native';

import { ApiFailure } from '@/api/errors';
import { jsonResponse, mockFetch, renderWithProviders } from '@/test/render';

import { describeFailure, formatServerTime, SystemStatusScreen } from './SystemStatusScreen';

const UP = { status: 'UP', version: '0.1.0', serverTime: '2026-11-11T09:30:00Z' };

const UNAVAILABLE = {
  type: 'urn:liftboard:problem:service-unavailable',
  title: 'Service unavailable',
  status: 503,
  detail: 'The service is temporarily unavailable.',
  code: 'SERVICE_UNAVAILABLE',
  requestId: 'req-abc-12345',
};

describe('SystemStatusScreen', () => {
  it('shows a loading state until the first check answers', async () => {
    let answer: (response: Response) => void = () => {};
    const fetchMock = mockFetch(() => new Promise<Response>((resolve) => (answer = resolve)));

    await renderWithProviders(<SystemStatusScreen />);

    expect(screen.getByText('Checking the server…')).toBeOnTheScreen();
    expect(screen.queryByRole('button')).not.toBeOnTheScreen();

    await waitFor(() => expect(fetchMock).toHaveBeenCalled());
    answer(jsonResponse(200, UP));

    expect(await screen.findByText('Connected')).toBeOnTheScreen();
    expect(screen.queryByText('Checking the server…')).not.toBeOnTheScreen();
  });

  it('calls the health endpoint and shows the server version when it is up', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, UP));

    await renderWithProviders(<SystemStatusScreen />);

    expect(await screen.findByText('Connected')).toBeOnTheScreen();
    expect(screen.getByText('0.1.0')).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: 'Check again' })).toBeOnTheScreen();
    expect(fetchMock).toHaveBeenCalledTimes(1);
    const request = fetchMock.mock.calls[0]?.[0] as Request;
    expect(request.method).toBe('GET');
    expect(new URL(request.url).pathname).toBe('/api/v1/health');
  });

  it('explains a server outage without technical details and shows the reference id', async () => {
    mockFetch(async () => jsonResponse(503, UNAVAILABLE, 'application/problem+json'));

    await renderWithProviders(<SystemStatusScreen />);

    expect(await screen.findByText('LiftBoard is temporarily unavailable')).toBeOnTheScreen();
    expect(screen.getByText('Reference: req-abc-12345')).toBeOnTheScreen();
    expect(screen.queryByText(/503|urn:|SERVICE_UNAVAILABLE/)).not.toBeOnTheScreen();
    expect(screen.queryByText('Connected')).not.toBeOnTheScreen();
  });

  it('explains when the server cannot be reached at all', async () => {
    mockFetch(async () => {
      throw new TypeError('Network request failed');
    });

    await renderWithProviders(<SystemStatusScreen />);

    expect(await screen.findByText("Can't reach the server")).toBeOnTheScreen();
    expect(screen.queryByText(/Network request failed|TypeError/)).not.toBeOnTheScreen();
  });

  it('copes with an error page that is not in our format, such as one from a proxy', async () => {
    mockFetch(async () => new Response('<html>502 Bad Gateway</html>', { status: 502, headers: { 'Content-Type': 'text/html' } }));

    await renderWithProviders(<SystemStatusScreen />);

    expect(await screen.findByText('Something went wrong')).toBeOnTheScreen();
    expect(screen.queryByText(/html|Bad Gateway/)).not.toBeOnTheScreen();
  });

  it('recovers when the user retries after a failure', async () => {
    let healthy = false;
    const fetchMock = mockFetch(async () =>
      healthy ? jsonResponse(200, UP) : jsonResponse(503, UNAVAILABLE, 'application/problem+json'),
    );
    await renderWithProviders(<SystemStatusScreen />);
    const retry = await screen.findByRole('button', { name: 'Try again' });

    healthy = true;
    await fireEvent.press(retry);

    expect(await screen.findByText('Connected')).toBeOnTheScreen();
    expect(screen.queryByText('LiftBoard is temporarily unavailable')).not.toBeOnTheScreen();
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });
});

describe('describeFailure', () => {
  it.each([
    ['network', new ApiFailure('network', 'x'), "Can't reach the server"],
    ['timeout', new ApiFailure('timeout', 'x'), 'The server is slow to respond'],
    ['outage', new ApiFailure('api', 'x', { status: 503, code: 'SERVICE_UNAVAILABLE' }), 'LiftBoard is temporarily unavailable'],
    ['other server error', new ApiFailure('api', 'x', { status: 500, code: 'INTERNAL_ERROR' }), 'Something went wrong'],
    ['unknown format', new ApiFailure('api', 'x', { status: 502 }), 'Something went wrong'],
  ])('gives a plain-language title for %s', (_name, failure, title) => {
    expect(describeFailure(failure).title).toBe(title);
    expect(describeFailure(failure).message).not.toHaveLength(0);
  });
});

describe('formatServerTime', () => {
  it('formats a valid timestamp for the device locale', () => {
    expect(formatServerTime('2026-11-11T09:30:00Z')).toBe(new Date('2026-11-11T09:30:00Z').toLocaleString());
  });

  it('falls back to the raw value when the timestamp cannot be parsed', () => {
    expect(formatServerTime('not-a-date')).toBe('not-a-date');
  });
});
