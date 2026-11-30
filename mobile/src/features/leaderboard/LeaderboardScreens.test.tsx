import { fireEvent, screen, waitFor, within } from '@testing-library/react-native';
import { router } from 'expo-router';

import type { BeatThis } from '@/api/schema';
import { mockApi } from '@/test/api';
import { BOARD_OPTIONS, board, boardRow, emptyBeatThis, emptyStats } from '@/test/fixtures';
import { jsonResponse, renderWithProviders } from '@/test/render';

import { BeatThisCard } from './BeatThisCard';
import { GymBoard } from './GymBoard';
import { GymRecordsSummary } from './GymRecordsSummary';
import { LifterStatsView } from './LifterStatsView';

beforeEach(() => {
  jest.clearAllMocks();
});

function boardRequests(fetchMock: ReturnType<typeof mockApi>): URLSearchParams[] {
  return fetchMock.mock.calls
    .map((call) => call[0] as Request)
    .filter((r) => new URL(r.url).pathname === '/api/v1/gyms/g1/leaderboard')
    .map((r) => new URL(r.url).searchParams);
}

describe('GymBoard', () => {
  function backend(boardAnswer: unknown, extra: Record<string, unknown> = {}) {
    return mockApi({
      'GET /api/v1/gyms/g1/leaderboard/beat-this': emptyBeatThis(),
      'GET /api/v1/gyms/g1/leaderboard': boardAnswer,
      'GET /api/v1/leaderboard/options': BOARD_OPTIONS,
      ...extra,
    });
  }

  it('shows the rows, opens a lifter, and pins my own place when it is off the page', async () => {
    backend(board([boardRow(1, 'jo', { lifter: { username: 'jo', displayName: 'Jo', canOpenProfile: true } }), boardRow(2, 'ann')], {
      viewer: boardRow(14, 'sam_lifts', { isViewer: true, scoreKg: 100 }),
    }));
    await renderWithProviders(<GymBoard gymId="g1" unit="KG" />);

    expect(await screen.findByRole('button', { name: '1. Jo, 190 kg' })).toBeOnTheScreen();
    expect(screen.getAllByText('Open · 30-34 · 83 kg')).toHaveLength(3);
    expect(screen.getByText('Your place')).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: '14. sam_lifts (you), 100 kg' })).toBeOnTheScreen();
    expect(screen.getByText(/Unverified board/)).toBeOnTheScreen();
    expect(screen.queryByLabelText('Tier')).toBeNull();

    await fireEvent.press(screen.getByRole('button', { name: '2. ann, 180 kg' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/users/[username]', params: { username: 'ann' } });
  });

  it('does not pin my place twice when I am on the page', async () => {
    const me = boardRow(1, 'sam_lifts', { isViewer: true });
    backend(board([me], { viewer: me }));
    await renderWithProviders(<GymBoard gymId="g1" unit="KG" />);

    expect(await screen.findByRole('button', { name: '1. sam_lifts (you), 190 kg' })).toBeOnTheScreen();
    expect(screen.queryByText('Your place')).toBeNull();
  });

  it('shows total parts and an empty board', async () => {
    const fetchMock = backend((request: Request) => {
      const query = new URL(request.url).searchParams;
      return jsonResponse(
        200,
        query.get('board') === 'TOTAL'
          ? board([boardRow(1, 'jo', { scoreKg: 500, weightKg: undefined, reps: undefined, squatKg: 200, benchKg: 120, deadliftKg: 180 })], { board: 'TOTAL' })
          : board([]),
      );
    });
    await renderWithProviders(<GymBoard gymId="g1" unit="KG" />);

    expect(await screen.findByText('No lifts on this board yet. Log one and take first place.')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('radio', { name: 'Total' }));

    expect(await screen.findByText('200 kg + 120 kg + 180 kg')).toBeOnTheScreen();
    expect(boardRequests(fetchMock).at(-1)?.get('board')).toBe('TOTAL');
  });

  it('filters by division, then weight class, age group, time and singles', async () => {
    const fetchMock = backend(board([boardRow(1, 'jo')]));
    await renderWithProviders(<GymBoard gymId="g1" unit="KG" />);
    await screen.findByRole('button', { name: /^1\. jo/ });

    await fireEvent.press(screen.getByRole('button', { name: 'Show filters' }));
    expect(screen.getByText('Pick a division to filter by weight class.')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('radio', { name: 'Men' }));
    await fireEvent.press(await screen.findByRole('radio', { name: '120+ kg' }));
    await fireEvent.press(screen.getByRole('radio', { name: '25-29' }));
    await fireEvent.press(screen.getByRole('radio', { name: 'This month' }));
    await fireEvent.press(screen.getByRole('radio', { name: '1-rep sets only' }));

    await waitFor(() => {
      const last = boardRequests(fetchMock).at(-1)!;
      expect(Object.fromEntries(last)).toEqual(
        expect.objectContaining({ division: 'MEN', weightClass: '120+', ageGroup: 'AGE_25_29', range: 'THIS_MONTH', singlesOnly: 'true' }),
      );
    });
    expect(screen.getByText('Hide filters: Men · 25-29 · 120+ kg · This month · Singles')).toBeOnTheScreen();

    // Changing the division clears the weight class, which belongs to the old division.
    await fireEvent.press(screen.getByRole('radio', { name: 'Women' }));
    await waitFor(() => expect(boardRequests(fetchMock).at(-1)?.get('weightClass')).toBeNull());
    await fireEvent.press(within(screen.getByLabelText('Division')).getByRole('radio', { name: 'All' }));
    await waitFor(() => expect(boardRequests(fetchMock).at(-1)?.get('division')).toBeNull());
  });

  it('loads more rows and shows a failed board with a retry', async () => {
    let calls = 0;
    backend((request: Request) => {
      calls += 1;
      if (calls === 1) {
        return jsonResponse(500, { code: 'INTERNAL_ERROR', status: 500 });
      }
      const cursor = new URL(request.url).searchParams.get('cursor');
      return jsonResponse(200, cursor ? board([boardRow(2, 'ann')]) : board([boardRow(1, 'jo')], { nextCursor: 'next' }));
    });
    await renderWithProviders(<GymBoard gymId="g1" unit="KG" />);

    expect(await screen.findByText('Something went wrong on our side. Please try again.')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Try again' }));
    await fireEvent.press(await screen.findByRole('button', { name: 'Show more' }));

    expect(await screen.findByRole('button', { name: /^2\. ann/ })).toBeOnTheScreen();
    expect(screen.queryByRole('button', { name: 'Show more' })).toBeNull();
  });

  it('shows the Verified tab only when the server turns it on', async () => {
    const fetchMock = backend(board([]), { 'GET /api/v1/leaderboard/options': { ...BOARD_OPTIONS, verifiedBoardEnabled: true } });
    await renderWithProviders(<GymBoard gymId="g1" unit="KG" />);

    await fireEvent.press(await screen.findByRole('radio', { name: 'Verified' }));

    await waitFor(() => expect(boardRequests(fetchMock).at(-1)?.get('tier')).toBe('VERIFIED'));
  });
});

describe('BeatThisCard', () => {
  function renderCard(card: BeatThis, unit: 'KG' | 'LB' = 'KG') {
    mockApi({ 'GET /api/v1/gyms/g1/leaderboard/beat-this': card });
    return renderWithProviders(<BeatThisCard gymId="g1" board={card.board} tier="UNVERIFIED" unit={unit} />);
  }

  it('shows the leader and the weights that would win, in my unit', async () => {
    await renderCard(
      emptyBeatThis({
        leader: boardRow(1, 'jo', { lifter: { username: 'jo', displayName: 'Jo', canOpenProfile: true }, scoreKg: 120 }),
        you: boardRow(2, 'sam_lifts', { isViewer: true, scoreKg: 100 }),
        gapKg: 20,
        targets: [
          { reps: 1, weightKg: 120.5 },
          { reps: 5, weightKg: 104 },
        ],
      }),
      'LB',
    );

    expect(await screen.findByText('Jo leads with 264.6 lb.')).toBeOnTheScreen();
    expect(screen.getByText('To take first place: 1 × 266 lb · 5 × 230 lb')).toBeOnTheScreen();
    expect(screen.getByText('Your bracket: Open · 30-34 · 83 kg')).toBeOnTheScreen();
  });

  it('says when I lead, when nobody has lifted, and when my weight class is unknown', async () => {
    const view = await renderCard(emptyBeatThis({ leader: boardRow(2, 'jo'), you: boardRow(1, 'sam_lifts'), youLead: true, gapKg: 5 }));
    expect(await screen.findByText('You lead your bracket by 5 kg.')).toBeOnTheScreen();
    await view.unmount();

    const empty = await renderCard(emptyBeatThis({ bracket: { division: 'WOMEN', ageGroup: 'AGE_60_PLUS' } }));
    expect(await screen.findByText('Nobody in your bracket has logged a squat here yet. Log one to take first place.')).toBeOnTheScreen();
    expect(screen.getByText('Record your body weight to compare by weight class.')).toBeOnTheScreen();
    expect(screen.getByText('Your bracket: Women · 60+')).toBeOnTheScreen();
    await empty.unmount();

    await renderCard(emptyBeatThis({ you: boardRow(1, 'sam_lifts'), youLead: true }));
    expect(await screen.findByText('You hold first place in your bracket.')).toBeOnTheScreen();
  });

  it('gives the total gap on the total board, and survives a failed load', async () => {
    const view = await renderCard(emptyBeatThis({ board: 'TOTAL', leader: boardRow(1, 'jo', { scoreKg: 500 }), gapKg: 50 }));
    expect(await screen.findByText('Add more than 50 kg to your total to take first place.')).toBeOnTheScreen();
    await view.unmount();

    mockApi({ 'GET /api/v1/gyms/g1/leaderboard/beat-this': () => jsonResponse(500, { code: 'INTERNAL_ERROR', status: 500 }) });
    await renderWithProviders(<BeatThisCard gymId="g1" board="SQUAT" tier="UNVERIFIED" unit="KG" />);
    expect(await screen.findByText('Your target could not be loaded.')).toBeOnTheScreen();
  });
});

describe('GymRecordsSummary', () => {
  it('lists record holders in lift order and labels unverified ones', async () => {
    mockApi({
      'GET /api/v1/gyms/g1/records': {
        records: [
          { liftType: 'BENCH', tier: 'VERIFIED', lifter: { username: 'ann' }, e1rmKg: 100, weightKg: 100, reps: 1, achievedAt: '2026-11-01T00:00:00Z' },
          { liftType: 'SQUAT', tier: 'UNVERIFIED', lifter: { username: 'jo', displayName: 'Jo', canOpenProfile: true }, e1rmKg: 180, weightKg: 180, reps: 1, achievedAt: '2026-11-01T00:00:00Z' },
        ],
      },
    });
    await renderWithProviders(<GymRecordsSummary gymId="g1" unit="KG" />);

    expect(await screen.findByText('Squat')).toBeOnTheScreen();
    expect(screen.getByText(/180 kg · Jo/)).toBeOnTheScreen();
    expect(screen.getByText(/100 kg · ann/)).toBeOnTheScreen();
    expect(screen.getAllByText(/unverified/)).toHaveLength(1);
    expect(screen.queryByText('Deadlift')).toBeNull();
  });

  it('invites the first lift and survives a failure', async () => {
    mockApi({ 'GET /api/v1/gyms/g1/records': { records: [] } });
    const view = await renderWithProviders(<GymRecordsSummary gymId="g1" unit="KG" />);
    expect(await screen.findByText('No records here yet. Log a lift and be the first.')).toBeOnTheScreen();
    await view.unmount();

    mockApi({ 'GET /api/v1/gyms/g2/records': () => jsonResponse(500, { code: 'INTERNAL_ERROR', status: 500 }) });
    await renderWithProviders(<GymRecordsSummary gymId="g2" unit="KG" />);
    expect(await screen.findByText('Records could not be loaded.')).toBeOnTheScreen();
  });
});

describe('LifterStatsView', () => {
  it('shows bests, records held and a progress chart per lift', async () => {
    mockApi({
      'GET /api/v1/users/sam_lifts/lift-stats': {
        username: 'sam_lifts',
        bests: [
          { liftType: 'DEADLIFT', tier: 'UNVERIFIED', e1rmKg: 220, weightKg: 200, reps: 3, gymId: 'g1', gymName: 'Iron Temple', performedAt: '2026-11-20T00:00:00Z', liftCount: 4 },
          { liftType: 'SQUAT', tier: 'VERIFIED', e1rmKg: 150, weightKg: 150, reps: 1, gymId: 'g1', performedAt: '2026-11-20T00:00:00Z', liftCount: 2 },
        ],
        progress: [
          { liftType: 'SQUAT', day: '2026-10-01', bestE1rmKg: 140 },
          { liftType: 'SQUAT', day: '2026-11-20', bestE1rmKg: 150 },
          { liftType: 'BENCH', day: '2026-11-21', bestE1rmKg: 90 },
        ],
        records: [{ gymId: 'g1', gymName: 'Iron Temple', liftType: 'DEADLIFT', tier: 'UNVERIFIED', e1rmKg: 220, achievedAt: '2026-11-20T00:00:00Z' }],
      },
    });
    await renderWithProviders(<LifterStatsView username="sam_lifts" unit="KG" />);

    expect(await screen.findByText('220 kg')).toBeOnTheScreen();
    expect(screen.getByText('200 kg × 3 at Iron Temple')).toBeOnTheScreen();
    expect(screen.getByText('✓ Verified')).toBeOnTheScreen();
    expect(screen.getByLabelText('Progress: from 140 kg on 1 Oct to 150 kg on 20 Nov')).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('radio', { name: 'Bench' }));
    expect(screen.getByLabelText('Progress: 90 kg on 21 Nov')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('radio', { name: 'OHP' }));
    expect(screen.getByText('No lifts in the last year.')).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Deadlift record at Iron Temple' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/gyms/[id]', params: { id: 'g1' } });
  });

  it('shows empty stats and private profiles', async () => {
    mockApi({ 'GET /api/v1/users/sam_lifts/lift-stats': emptyStats() });
    const view = await renderWithProviders(<LifterStatsView username="sam_lifts" unit="KG" />);
    expect(await screen.findByText('No lifts logged yet.')).toBeOnTheScreen();
    expect(screen.getByText('No gym records yet.')).toBeOnTheScreen();
    await view.unmount();

    mockApi({ 'GET /api/v1/users/kim/lift-stats': () => jsonResponse(403, { code: 'FORBIDDEN', status: 403, detail: 'This profile is private.' }) });
    await renderWithProviders(<LifterStatsView username="kim" unit="KG" />);
    expect(await screen.findByText('This profile is private.')).toBeOnTheScreen();
  });
});
