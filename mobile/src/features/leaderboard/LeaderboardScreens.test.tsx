import { fireEvent, screen, waitFor, within } from '@testing-library/react-native';
import { router } from 'expo-router';
import { AccessibilityInfo } from 'react-native';

import type { BeatThis } from '@/api/schema';
import { mockApi } from '@/test/api';
import { BOARD_OPTIONS, board, boardRow, emptyBeatThis, emptyStats } from '@/test/fixtures';
import { jsonResponse, renderWithProviders } from '@/test/render';

import { BeatThisCard } from './BeatThisCard';
import { ChampionCard } from './ChampionCard';
import { GymBoard } from './GymBoard';
import { GymRecordsSummary } from './GymRecordsSummary';
import { defaultFilters } from './leaderboardApi';
import { LifterStatsView } from './LifterStatsView';

beforeEach(() => {
  jest.clearAllMocks();
});

function requestsTo(fetchMock: ReturnType<typeof mockApi>, path: string): URLSearchParams[] {
  return fetchMock.mock.calls
    .map((call) => call[0] as Request)
    .filter((r) => new URL(r.url).pathname === path)
    .map((r) => new URL(r.url).searchParams);
}

function boardRequests(fetchMock: ReturnType<typeof mockApi>): URLSearchParams[] {
  return requestsTo(fetchMock, '/api/v1/gyms/g1/leaderboard');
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

  it('shows first place on its own card, the other rows, and pins my own place when it is off the page', async () => {
    backend(board([boardRow(1, 'jo', { lifter: { username: 'jo', displayName: 'Jo', canOpenProfile: true } }), boardRow(2, 'ann')], {
      viewer: boardRow(14, 'sam_lifts', { isViewer: true, scoreKg: 100 }),
    }));
    await renderWithProviders(<GymBoard gymId="g1" unit="KG" />);

    const champion = await screen.findByRole('button', { name: 'First place: Jo, 190 kg, × 1' });
    expect(within(champion).getByText('FIRST PLACE')).toBeOnTheScreen();
    expect(within(champion).getByText('@jo')).toBeOnTheScreen();
    expect(within(champion).getByLabelText('Jo has no profile picture')).toBeOnTheScreen();
    expect(screen.getAllByText('Open, 30-34, 83 kg')).toHaveLength(2);
    expect(screen.getByText('You')).toBeOnTheScreen();
    expect(screen.getByText('Your place')).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: '14. sam_lifts (you), 100 kg' })).toBeOnTheScreen();
    expect(screen.getByText(/Unverified board/)).toBeOnTheScreen();
    expect(screen.queryByLabelText('Tier')).toBeNull();

    await fireEvent.press(champion);
    expect(router.push).toHaveBeenCalledWith({ pathname: '/users/[username]', params: { username: 'jo' } });
    await fireEvent.press(screen.getByRole('button', { name: '2. ann, 180 kg' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/users/[username]', params: { username: 'ann' } });
  });

  it('shows the weight lifted as the score, with the reps and the estimate under it', async () => {
    backend(board([boardRow(1, 'jo'), boardRow(2, 'ann', { scoreKg: 142.88, weightKg: 142.88, reps: 2, e1rmKg: 152.41 })]));
    await renderWithProviders(<GymBoard gymId="g1" unit="LB" />);

    expect(await screen.findByRole('button', { name: '2. ann, 315 lb' })).toBeOnTheScreen();
    expect(screen.getByText('× 2 · est. 336')).toBeOnTheScreen();
  });

  it('does not pin my place twice when I am first', async () => {
    const me = boardRow(1, 'sam_lifts', { isViewer: true });
    backend(board([me], { viewer: me }));
    await renderWithProviders(<GymBoard gymId="g1" unit="KG" />);

    expect(await screen.findByRole('button', { name: 'First place: sam_lifts (you), 190 kg, × 1' })).toBeOnTheScreen();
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

    expect(await screen.findByText('200 + 120 + 180')).toBeOnTheScreen();
    expect(boardRequests(fetchMock).at(-1)?.get('board')).toBe('TOTAL');
  });

  it('offers squat, bench, deadlift and total only', async () => {
    backend(board([]));
    await renderWithProviders(<GymBoard gymId="g1" unit="KG" />);

    expect(await screen.findByRole('radio', { name: 'Deadlift' })).toBeOnTheScreen();
    expect(screen.getAllByRole('radio').map((r) => r.props.accessibilityLabel)).toEqual(['Squat', 'Bench', 'Deadlift', 'Total']);
    expect(screen.queryByRole('radio', { name: 'Overhead press' })).toBeNull();
  });

  it('filters by who is included, weight class, age group, time and singles; open means everyone', async () => {
    const fetchMock = backend(board([boardRow(1, 'jo')]));
    await renderWithProviders(<GymBoard gymId="g1" unit="KG" />);
    await screen.findByRole('button', { name: /^First place: jo/ });
    expect(screen.getByRole('button', { name: 'Lifters: Open' })).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Show filters' }));
    // The open board has weight classes too: they apply to everyone's body weight.
    await fireEvent.press(within(screen.getByLabelText('Weight class')).getByRole('radio', { name: '83 kg' }));
    await waitFor(() => {
      const last = Object.fromEntries(boardRequests(fetchMock).at(-1)!);
      expect(last.weightClass).toBe('83');
      expect(last.division).toBeUndefined();
    });
    expect(screen.getByRole('button', { name: 'Lifters: Open, 83 kg' })).toBeOnTheScreen();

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
    expect(screen.getByRole('button', { name: 'Lifters: Men, 120+ kg' })).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: 'Age group: 25-29' })).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: 'Time: This month' })).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: 'Sets: 1-rep sets only' })).toBeOnTheScreen();

    // Changing who is included clears the weight class, which belongs to the old division.
    await fireEvent.press(screen.getByRole('radio', { name: 'Women' }));
    await waitFor(() => expect(boardRequests(fetchMock).at(-1)?.get('weightClass')).toBeNull());
    await fireEvent.press(screen.getByRole('radio', { name: 'Open (everyone)' }));
    await waitFor(() => expect(boardRequests(fetchMock).at(-1)?.get('division')).toBeNull());

    await fireEvent.press(screen.getByRole('button', { name: 'Hide filters' }));
    expect(screen.queryByLabelText('Weight class')).toBeNull();
  });

  it('"My bracket" replaces the bracket filters, for the board and the card alike', async () => {
    const fetchMock = backend(board([boardRow(1, 'jo')]));
    await renderWithProviders(<GymBoard gymId="g1" unit="KG" />);
    await screen.findByRole('button', { name: /^First place: jo/ });

    await fireEvent.press(screen.getByRole('button', { name: 'Show filters' }));
    await fireEvent.press(screen.getByRole('radio', { name: '25-29' }));
    await fireEvent.press(screen.getByRole('radio', { name: 'My bracket' }));

    await waitFor(() => {
      const last = Object.fromEntries(boardRequests(fetchMock).at(-1)!);
      expect(last.myBracket).toBe('true');
      expect(last.ageGroup).toBeUndefined();
      expect(last.division).toBeUndefined();
    });
    const card = Object.fromEntries(requestsTo(fetchMock, '/api/v1/gyms/g1/leaderboard/beat-this').at(-1)!);
    expect(card.myBracket).toBe('true');
    expect(screen.getByRole('button', { name: 'Lifters: My bracket' })).toBeOnTheScreen();
    expect(screen.queryByRole('button', { name: /^Age group/ })).toBeNull();
    expect(screen.queryByLabelText('Weight class')).toBeNull();
    expect(screen.getByText(/Lifters in your division, your age group and your weight class/)).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Clear filters' }));
    await waitFor(() => expect(boardRequests(fetchMock).at(-1)?.get('myBracket')).toBeNull());
  });

  it('opens the filters from a chip and clears them', async () => {
    const fetchMock = backend(board([boardRow(1, 'jo')]));
    await renderWithProviders(<GymBoard gymId="g1" unit="KG" />);
    await screen.findByRole('button', { name: /^First place: jo/ });

    await fireEvent.press(screen.getByRole('button', { name: 'Time: All time' }));
    await fireEvent.press(screen.getByRole('radio', { name: 'This year' }));
    await waitFor(() => expect(boardRequests(fetchMock).at(-1)?.get('range')).toBe('THIS_YEAR'));

    await fireEvent.press(screen.getByRole('button', { name: 'Clear filters' }));

    await waitFor(() => expect(boardRequests(fetchMock).at(-1)?.get('range')).toBe('ALL_TIME'));
    expect(screen.getByRole('button', { name: 'Time: All time' })).toBeOnTheScreen();
    expect(screen.queryByRole('button', { name: 'Clear filters' })).toBeNull();
  });

  it('logs a lift from the card with the board on show', async () => {
    backend(board([]));
    const onLogLift = jest.fn();
    await renderWithProviders(<GymBoard gymId="g1" unit="KG" onLogLift={onLogLift} />);

    await fireEvent.press(await screen.findByRole('radio', { name: 'Deadlift' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Log a lift here' }));

    expect(onLogLift).toHaveBeenCalledWith('DEADLIFT');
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

describe('ChampionCard', () => {
  const layout = { nativeEvent: { layout: { x: 0, y: 0, width: 320, height: 140 } } };

  it('sweeps a shimmer across once it knows its width', async () => {
    await renderWithProviders(<ChampionCard row={boardRow(1, 'jo')} unit="KG" board="DEADLIFT" />);

    expect(screen.queryByTestId('champion-shimmer')).toBeNull();
    await fireEvent(screen.getByTestId('champion-shimmer-area'), 'layout', layout);
    expect(await screen.findByTestId('champion-shimmer')).toBeOnTheScreen();
  });

  it('keeps still when the phone asks for reduced motion, and reports someone else\'s lift on a long press', async () => {
    jest.spyOn(AccessibilityInfo, 'isReduceMotionEnabled').mockResolvedValue(true);
    await renderWithProviders(<ChampionCard row={boardRow(1, 'jo', { reps: 3, e1rmKg: 209 })} unit="KG" board="SQUAT" />);

    const card = await screen.findByRole('button', { name: 'First place: jo, 190 kg, × 3 · est. 209' });
    await fireEvent(screen.getByTestId('champion-shimmer-area'), 'layout', layout);
    expect(screen.queryByTestId('champion-shimmer')).toBeNull();

    await fireEvent(card, 'longPress');
    expect(router.push).toHaveBeenCalledWith({ pathname: '/report', params: { targetType: 'LIFT', targetId: 'lift-1' } });
  });
});

describe('BeatThisCard', () => {
  function renderCard(card: BeatThis, unit: 'KG' | 'LB' = 'KG') {
    mockApi({ 'GET /api/v1/gyms/g1/leaderboard/beat-this': card });
    return renderWithProviders(<BeatThisCard gymId="g1" filters={defaultFilters(card.board)} unit={unit} />);
  }

  it('shows the leader and the sets that would win, in my unit, on the board on screen', async () => {
    await renderCard(
      emptyBeatThis({
        leader: boardRow(1, 'jo', { lifter: { username: 'jo', displayName: 'Jo', canOpenProfile: true }, scoreKg: 120 }),
        you: boardRow(2, 'sam_lifts', { isViewer: true, scoreKg: 100 }),
        gapKg: 20,
        targets: [
          { reps: 1, weightKg: 120.5 },
          { reps: 2, weightKg: 120 },
        ],
      }),
      'LB',
    );

    expect(await screen.findByText('Jo leads with 264.6 lb × 1.')).toBeOnTheScreen();
    expect(screen.getByText('266 lb × 1 or 265 lb × 2 takes first place.')).toBeOnTheScreen();
    expect(screen.getByText('Board: Everyone')).toBeOnTheScreen();
    expect(screen.getByLabelText('You are 2nd on this board')).toBeOnTheScreen();
    expect(screen.queryByRole('button', { name: 'Log a lift here' })).toBeNull();
  });

  it('says when I lead, when nobody has lifted, and when my weight class is unknown', async () => {
    const view = await renderCard(emptyBeatThis({ leader: boardRow(2, 'jo'), you: boardRow(1, 'sam_lifts'), youLead: true, gapKg: 5 }));
    expect(await screen.findByText('You lead on this board by 5 kg.')).toBeOnTheScreen();
    await view.unmount();

    const tied = await renderCard(emptyBeatThis({ leader: boardRow(2, 'jo'), you: boardRow(1, 'sam_lifts'), youLead: true, gapKg: 0 }));
    expect(await screen.findByText('You lead on this board: the same weight, with more reps.')).toBeOnTheScreen();
    await tied.unmount();

    const empty = await renderCard(emptyBeatThis({ bracket: { division: 'WOMEN', ageGroup: 'AGE_60_PLUS', mine: true } }));
    expect(await screen.findByText('Nobody in your bracket has logged a squat here yet. Log one to take first place.')).toBeOnTheScreen();
    expect(screen.getByText('Record your body weight to compare by weight class.')).toBeOnTheScreen();
    expect(screen.getByText('Your bracket: Women, 60+')).toBeOnTheScreen();
    await empty.unmount();

    await renderCard(emptyBeatThis({ you: boardRow(1, 'sam_lifts'), youLead: true, bracket: { division: 'OPEN', weightClass: '83', mine: false } }));
    expect(await screen.findByText('You hold first place on this board.')).toBeOnTheScreen();
    expect(screen.getByText('Board: Open, 83 kg')).toBeOnTheScreen();
  });

  it('gives the total gap on the total board, and survives a failed load', async () => {
    const view = await renderCard(emptyBeatThis({ board: 'TOTAL', leader: boardRow(1, 'jo', { scoreKg: 500, reps: undefined }), gapKg: 50 }));
    expect(await screen.findByText('jo leads with 500 kg.')).toBeOnTheScreen();
    expect(screen.getByText('Add more than 50 kg to your total to take first place.')).toBeOnTheScreen();
    await view.unmount();

    mockApi({ 'GET /api/v1/gyms/g1/leaderboard/beat-this': () => jsonResponse(500, { code: 'INTERNAL_ERROR', status: 500 }) });
    await renderWithProviders(<BeatThisCard gymId="g1" filters={defaultFilters()} unit="KG" />);
    expect(await screen.findByText('Your target could not be loaded.')).toBeOnTheScreen();
  });

  it('lists the ways to win, and offers to log a lift', async () => {
    mockApi({
      'GET /api/v1/gyms/g1/leaderboard/beat-this': emptyBeatThis({
        leader: boardRow(1, 'jo', { scoreKg: 120, reps: 2 }),
        targets: [
          { reps: 1, weightKg: 120.5 },
          { reps: 3, weightKg: 120 },
        ],
      }),
    });
    const onLogLift = jest.fn();
    await renderWithProviders(<BeatThisCard gymId="g1" filters={defaultFilters()} unit="KG" onLogLift={onLogLift} />);

    expect(await screen.findByText('120.5 kg × 1 or 120 kg × 3 takes first place.')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Log a lift here' }));
    expect(onLogLift).toHaveBeenCalled();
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
    await renderWithProviders(<GymRecordsSummary gymId="g1" unit="KG" viewerUsername="ann" />);

    expect(await screen.findByLabelText('Squat: 180 kg × 1 by Jo, unverified')).toBeOnTheScreen();
    expect(screen.getByLabelText('Bench: 100 kg × 1 by You')).toBeOnTheScreen();
    expect(screen.getByLabelText('Deadlift: no record yet')).toBeOnTheScreen();
    expect(screen.getByText('180 kg')).toBeOnTheScreen();
    expect(screen.getAllByText(/unverified/)).toHaveLength(1);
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
  it('shows a tile per lift with its best and progress, and the records held', async () => {
    mockApi({
      'GET /api/v1/users/sam_lifts/lift-stats': {
        username: 'sam_lifts',
        bests: [
          { liftType: 'DEADLIFT', tier: 'UNVERIFIED', e1rmKg: 220, weightKg: 200, reps: 3, gymId: 'g1', gymName: 'Iron Temple', performedAt: '2026-11-20T00:00:00Z', liftCount: 4 },
          { liftType: 'SQUAT', tier: 'VERIFIED', e1rmKg: 150, weightKg: 150, reps: 1, gymId: 'g1', performedAt: '2026-11-20T00:00:00Z', liftCount: 2 },
        ],
        progress: [
          { liftType: 'SQUAT', day: '2026-10-01', bestWeightKg: 140 },
          { liftType: 'SQUAT', day: '2026-11-20', bestWeightKg: 150 },
          { liftType: 'BENCH', day: '2026-11-21', bestWeightKg: 90 },
        ],
        records: [{ gymId: 'g1', gymName: 'Iron Temple', liftType: 'DEADLIFT', tier: 'UNVERIFIED', weightKg: 200, reps: 3, achievedAt: '2026-11-20T00:00:00Z' }],
      },
    });
    await renderWithProviders(<LifterStatsView username="sam_lifts" unit="KG" />);

    expect(await screen.findAllByText('200 kg')).toHaveLength(2);
    expect(screen.getByText('× 3 · est. 220 kg')).toBeOnTheScreen();
    expect(screen.getByText('× 1')).toBeOnTheScreen();
    expect(screen.getByText('✓ Verified')).toBeOnTheScreen();
    expect(screen.getByLabelText('Progress: from 140 kg on 1 Oct to 150 kg on 20 Nov')).toBeOnTheScreen();
    expect(screen.getByLabelText('Progress: 90 kg on 21 Nov')).toBeOnTheScreen();
    expect(screen.getAllByText('No lifts yet')).toHaveLength(1);
    expect(screen.getByLabelText('Holds a gym record')).toBeOnTheScreen();
    expect(screen.queryByLabelText(/^Total/)).toBeNull();

    await fireEvent.press(screen.getByRole('button', { name: 'Deadlift record at Iron Temple' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/gyms/[id]', params: { id: 'g1' } });
  });

  it('picks the heaviest best, adds up the total, and keeps a verified best next to a heavier unverified one', async () => {
    const best = (liftType: string, tier: string, weightKg: number, reps = 1, e1rmKg = weightKg) => ({
      liftType,
      tier,
      e1rmKg,
      weightKg,
      reps,
      gymId: 'g1',
      performedAt: '2026-11-20T00:00:00Z',
      liftCount: 1,
    });
    mockApi({
      'GET /api/v1/users/sam_lifts/lift-stats': {
        ...emptyStats(),
        bests: [
          best('SQUAT', 'UNVERIFIED', 150),
          // A higher estimate, but a lighter weight: the unverified 150 kg stays the best.
          best('SQUAT', 'VERIFIED', 140, 5, 163.33),
          best('BENCH', 'UNVERIFIED', 100),
          best('DEADLIFT', 'UNVERIFIED', 200),
        ],
      },
    });
    await renderWithProviders(<LifterStatsView username="sam_lifts" unit="KG" />);

    expect(await screen.findByLabelText('Total 450 kg')).toBeOnTheScreen();
    expect(screen.getByText('✓ Verified best 140 kg × 5')).toBeOnTheScreen();
    expect(screen.getByText('150 kg')).toBeOnTheScreen();
    expect(screen.getAllByText('No lifts in the last year.')).toHaveLength(3);
  });

  it('shows empty stats and private profiles', async () => {
    mockApi({ 'GET /api/v1/users/sam_lifts/lift-stats': emptyStats() });
    const onLogLift = jest.fn();
    const view = await renderWithProviders(<LifterStatsView username="sam_lifts" unit="KG" onLogLift={onLogLift} />);
    expect(await screen.findByText('No lifts logged yet.')).toBeOnTheScreen();
    expect(screen.getByText('No gym records yet.')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Log a lift' }));
    expect(onLogLift).toHaveBeenCalled();
    await view.unmount();

    mockApi({ 'GET /api/v1/users/kim/lift-stats': () => jsonResponse(403, { code: 'FORBIDDEN', status: 403, detail: 'This profile is private.' }) });
    await renderWithProviders(<LifterStatsView username="kim" unit="KG" />);
    expect(await screen.findByText('This profile is private.')).toBeOnTheScreen();
  });
});
