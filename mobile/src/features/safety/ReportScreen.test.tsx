import { fireEvent, screen } from '@testing-library/react-native';
import { router } from 'expo-router';

import { mockApi, requestTo } from '@/test/api';
import { jsonResponse, renderWithProviders } from '@/test/render';

import { reasonsFor, REPORT_REASONS } from './reportApi';
import { ReportLink } from './ReportLink';
import { ReportScreen } from './ReportScreen';

const ACCEPTED = () => new Response(null, { status: 202 });

beforeEach(() => {
  jest.clearAllMocks();
});

describe('reasonsFor', () => {
  it('offers the reasons that fit each kind of target', () => {
    expect(reasonsFor('LIFT').map((r) => r.value)).toEqual(['FAKE_LIFT', 'OTHER']);
    expect(reasonsFor('USER').map((r) => r.value)).toContain('IMPERSONATION');
    expect(reasonsFor('COMMENT').map((r) => r.value)).not.toContain('FAKE_LIFT');
    for (const reason of REPORT_REASONS) {
      expect(reason.label.length).toBeGreaterThan(0);
    }
  });
});

describe('ReportScreen', () => {
  it('needs a reason, then sends the report with the post id', async () => {
    const fetchMock = mockApi({ 'POST /api/v1/reports': ACCEPTED });
    await renderWithProviders(<ReportScreen targetType="POST" targetId="p1" />);
    expect(screen.getByText('Report this post')).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Send report' }));
    expect(screen.getByText('Choose what is wrong.')).toBeOnTheScreen();
    expect(requestTo(fetchMock, 'POST', '/api/v1/reports')).toBeUndefined();

    await fireEvent.press(screen.getByRole('radio', { name: 'Spam or a scam' }));
    await fireEvent.changeText(screen.getByLabelText('Details (optional)'), '  selling pills  ');
    await fireEvent.press(screen.getByRole('button', { name: 'Send report' }));

    expect(await screen.findByText('Thanks for telling us')).toBeOnTheScreen();
    const body = await requestTo(fetchMock, 'POST', '/api/v1/reports')!.json();
    expect(body).toEqual({ targetType: 'POST', targetId: 'p1', reason: 'SPAM', details: 'selling pills' });

    await fireEvent.press(screen.getByRole('button', { name: 'Done' }));
    expect(router.back).toHaveBeenCalled();
  });

  it('reports a profile by username', async () => {
    const fetchMock = mockApi({ 'POST /api/v1/reports': ACCEPTED });
    await renderWithProviders(<ReportScreen targetType="USER" username="bad_actor" />);
    await fireEvent.press(screen.getByRole('radio', { name: 'Pretending to be someone else' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Send report' }));

    await screen.findByText('Thanks for telling us');
    const body = await requestTo(fetchMock, 'POST', '/api/v1/reports')!.json();
    expect(body).toEqual({ targetType: 'USER', username: 'bad_actor', reason: 'IMPERSONATION' });
  });

  it('shows the server message when the report is refused', async () => {
    mockApi({
      'POST /api/v1/reports': () =>
        jsonResponse(429, { code: 'RATE_LIMITED', status: 429, detail: 'Too many reports today.' }),
    });
    await renderWithProviders(<ReportScreen targetType="LIFT" targetId="l1" />);
    expect(screen.getByText('Report this lift')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('radio', { name: 'The lift looks fake' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Send report' }));
    expect(await screen.findByText(/Too many attempts/)).toBeOnTheScreen();
  });
});

describe('ReportLink', () => {
  it('opens the report screen for the target', async () => {
    await renderWithProviders(<ReportLink targetType="COMMENT" targetId="c1" accessibilityLabel="Report comment by Sam" />);
    await fireEvent.press(screen.getByRole('button', { name: 'Report comment by Sam' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/report', params: { targetType: 'COMMENT', targetId: 'c1' } });
  });

  it('passes a username for a profile', async () => {
    await renderWithProviders(<ReportLink targetType="USER" username="sam_lifts" accessibilityLabel="Report Sam" />);
    await fireEvent.press(screen.getByRole('button', { name: 'Report Sam' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/report', params: { targetType: 'USER', username: 'sam_lifts' } });
  });
});
