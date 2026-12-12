import { fireEvent, screen, waitFor } from '@testing-library/react-native';
import { router, useIsFocused, useLocalSearchParams } from 'expo-router';
import { BackHandler } from 'react-native';

import type { Routine, RoutineList, Workout, WorkoutDraft } from '@/api/schema';
import { mockApi, requestTo } from '@/test/api';
import { jsonResponse, renderWithProviders } from '@/test/render';

import { CalendarScreen } from './CalendarScreen';
import { RoutineEditorScreen } from './RoutineEditorScreen';
import { RoutinesScreen } from './RoutinesScreen';
import { WorkoutDayScreen } from './WorkoutDayScreen';
import { WorkoutScreen } from './WorkoutScreen';

const ME = { id: 'u1', username: 'sam_lifts', unitPreference: 'KG', profileVisibility: 'PUBLIC' };
const ME_LB = { ...ME, unitPreference: 'LB' };

const EXERCISES = {
  ownCount: 1,
  ownLimit: 100,
  exercises: [
    { id: 'bench', name: 'Bench Press', builtIn: true },
    { id: 'fly', name: 'Cable Fly', builtIn: false },
    { id: 'squat', name: 'Squat', builtIn: true },
  ],
};

const PUSH_DAY: Routine = {
  id: 'r1',
  name: 'Push Day',
  updatedAt: '2026-12-01T10:00:00Z',
  exercises: [
    { exerciseId: 'bench', name: 'Bench Press', sets: [{ weightKg: 60, reps: 8 }, { weightKg: 60, reps: 8 }] },
    { exerciseId: 'squat', name: 'Squat', sets: [{ weightKg: 80, reps: 5 }] },
  ],
};

const DRAFT: WorkoutDraft = { routineId: 'r1', name: 'Push Day', exercises: PUSH_DAY.exercises };

const WORKOUT: Workout = {
  id: 'w1',
  routineId: 'r1',
  name: 'Push Day',
  performedOn: '2026-12-05',
  exercises: [
    { exerciseId: 'bench', name: 'Bench Press', sets: [{ weightKg: 60, reps: 8 }, { weightKg: 60, reps: 0 }] },
    { name: 'Old Exercise', sets: [{ weightKg: 0, reps: 12 }] },
  ],
};

function routines(overrides: Partial<RoutineList> = {}): RoutineList {
  return {
    limit: 4,
    premium: false,
    routines: [
      { id: 'r1', name: 'Push Day', exerciseNames: ['Bench Press', 'Squat'], setCount: 3, lastDoneOn: '2026-12-05' },
      { id: 'r2', name: 'Pull Day', exerciseNames: ['Barbell Row'], setCount: 3 },
    ],
    ...overrides,
  };
}

async function bodyOf(request: Request | undefined) {
  return JSON.parse(await (request as Request).text());
}

beforeEach(() => {
  jest.clearAllMocks();
  (useLocalSearchParams as jest.Mock).mockReturnValue({});
  (useIsFocused as jest.Mock).mockReturnValue(true);
});

describe('RoutinesScreen', () => {
  it('lists routines with how many are used, and starts or edits one', async () => {
    mockApi({ 'GET /api/v1/users/me/routines': routines() });
    await renderWithProviders(<RoutinesScreen />);

    expect(await screen.findByText('2 of 4 routines')).toBeOnTheScreen();
    expect(screen.getByText('Bench Press, Squat')).toBeOnTheScreen();
    expect(screen.getByText('Last done Dec 5')).toBeOnTheScreen();
    expect(screen.getByText('Not done yet')).toBeOnTheScreen();

    await fireEvent.press(screen.getAllByRole('button', { name: 'Start Push Day' })[0]!);
    expect(router.push).toHaveBeenCalledWith({ pathname: '/training/workout', params: { routineId: 'r1' } });
    await fireEvent.press(screen.getByRole('button', { name: 'Edit Pull Day' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/training/routine', params: { id: 'r2' } });
    await fireEvent.press(screen.getByRole('button', { name: 'New routine' }));
    expect(router.push).toHaveBeenCalledWith('/training/routine');
  });

  it('explains what a routine is when there are none', async () => {
    mockApi({ 'GET /api/v1/users/me/routines': routines({ routines: [] }) });
    await renderWithProviders(<RoutinesScreen />);

    expect(await screen.findByText('No routines yet')).toBeOnTheScreen();
    expect(screen.getByText('0 of 4 routines')).toBeOnTheScreen();
  });

  it('stops new routines at the free limit', async () => {
    const four = Array.from({ length: 4 }, (_, i) => ({ id: `r${i}`, name: `Day ${i}`, exerciseNames: ['Squat'], setCount: 1 }));
    mockApi({ 'GET /api/v1/users/me/routines': routines({ routines: four }) });
    await renderWithProviders(<RoutinesScreen />);

    expect(await screen.findByText('Free accounts can have 4 routines. Delete one to make another.')).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: 'New routine' })).toBeDisabled();
  });

  it('goes back to the profile, leaving the tracker', async () => {
    mockApi({ 'GET /api/v1/users/me/routines': routines() });
    await renderWithProviders(<RoutinesScreen />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Back to your profile' }));
    expect(router.navigate).toHaveBeenCalledWith('/profile');
  });

  it('leaves the tracker on the Android back button only while the tab is showing', async () => {
    const remove = jest.fn();
    const listen = jest.spyOn(BackHandler, 'addEventListener').mockImplementation(() => ({ remove }));
    mockApi({ 'GET /api/v1/users/me/routines': routines() });
    const view = await renderWithProviders(<RoutinesScreen />);
    await screen.findByText('2 of 4 routines');

    const handler = listen.mock.calls.find(([event]) => event === 'hardwareBackPress')?.[1];
    expect(handler?.({} as Parameters<NonNullable<typeof handler>>[0])).toBe(true);
    expect(router.navigate).toHaveBeenCalledWith('/profile');

    await view.unmount();
    expect(remove).toHaveBeenCalled();

    listen.mockClear();
    (useIsFocused as jest.Mock).mockReturnValue(false);
    mockApi({ 'GET /api/v1/users/me/routines': routines() });
    await renderWithProviders(<RoutinesScreen />);
    await screen.findAllByText('2 of 4 routines');
    expect(listen).not.toHaveBeenCalled();
  });
});

describe('RoutineEditorScreen', () => {
  it('makes a routine from picked exercises, with weights typed in pounds sent in kilograms', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME_LB,
      'GET /api/v1/users/me/exercises': EXERCISES,
      'POST /api/v1/users/me/routines': () => jsonResponse(201, PUSH_DAY),
    });
    await renderWithProviders(<RoutineEditorScreen />);

    await fireEvent.changeText(await screen.findByLabelText('Name'), '  Push Day ');
    await fireEvent.press(screen.getByRole('button', { name: 'Add exercise' }));
    await fireEvent.press(await screen.findByRole('button', { name: 'Add Bench Press' }));

    await fireEvent.changeText(screen.getByLabelText('Bench Press, set 1, weight in lb'), '135');
    await fireEvent.press(screen.getByRole('button', { name: 'Add a set to Bench Press' }));
    await fireEvent.changeText(screen.getByLabelText('Bench Press, set 2, reps'), '6');
    await fireEvent.press(screen.getByRole('button', { name: 'Save routine' }));

    await waitFor(() => expect(router.back).toHaveBeenCalled());
    expect(await bodyOf(requestTo(fetchMock, 'POST', '/api/v1/users/me/routines'))).toEqual({
      name: 'Push Day',
      exercises: [
        {
          exerciseId: 'bench',
          sets: [
            { weightKg: 61.23, reps: 8 },
            { weightKg: 61.23, reps: 6 },
          ],
        },
      ],
    });
  });

  it('checks the name and the sets before saving', async () => {
    const fetchMock = mockApi({ 'GET /api/v1/users/me': ME, 'GET /api/v1/users/me/exercises': EXERCISES });
    await renderWithProviders(<RoutineEditorScreen />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Save routine' }));
    expect(screen.getByText('Give the routine a name.')).toBeOnTheScreen();

    await fireEvent.changeText(screen.getByLabelText('Name'), 'Legs');
    await fireEvent.press(screen.getByRole('button', { name: 'Save routine' }));
    expect(screen.getByText('Add at least one exercise.')).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Add exercise' }));
    await fireEvent.press(await screen.findByRole('button', { name: 'Add Squat' }));
    await fireEvent.changeText(screen.getByLabelText('Squat, set 1, reps'), '0');
    await fireEvent.press(screen.getByRole('button', { name: 'Save routine' }));
    expect(screen.getByText('Squat, set 1: enter 1 to 100 reps.')).toBeOnTheScreen();
    expect(requestTo(fetchMock, 'POST', '/api/v1/users/me/routines')).toBeUndefined();
  });

  it('saves a new exercise from the picker and adds it', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/users/me/exercises': EXERCISES,
      'POST /api/v1/users/me/exercises': () => jsonResponse(201, { id: 'pec', name: 'Pec Deck', builtIn: false }),
    });
    await renderWithProviders(<RoutineEditorScreen />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Add exercise' }));
    await fireEvent.changeText(await screen.findByLabelText('Search or name a new exercise'), 'Pec Deck');
    expect(screen.queryByRole('button', { name: 'Add Bench Press' })).toBeNull();
    await fireEvent.press(await screen.findByRole('button', { name: 'Add Pec Deck as a new exercise' }));

    expect(await screen.findByLabelText('Pec Deck, set 1, reps')).toBeOnTheScreen();
    expect(await bodyOf(requestTo(fetchMock, 'POST', '/api/v1/users/me/exercises'))).toEqual({ name: 'Pec Deck' });
  });

  it('shows why an exercise cannot be deleted', async () => {
    mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/users/me/exercises': EXERCISES,
      'DELETE /api/v1/users/me/exercises/fly': () =>
        jsonResponse(409, { code: 'CONFLICT', status: 409, detail: 'This exercise is in one of your routines. Take it out of the routine first.' }),
    });
    await renderWithProviders(<RoutineEditorScreen />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Add exercise' }));
    await fireEvent.press(await screen.findByRole('button', { name: 'Delete Cable Fly from your exercises' }));
    expect(await screen.findByText('This exercise is in one of your routines. Take it out of the routine first.')).toBeOnTheScreen();
  });

  it('changes and deletes an existing routine', async () => {
    (useLocalSearchParams as jest.Mock).mockReturnValue({ id: 'r1' });
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/users/me/routines/r1': PUSH_DAY,
      'PUT /api/v1/users/me/routines/r1': PUSH_DAY,
      'DELETE /api/v1/users/me/routines/r1': () => new Response(null, { status: 204 }),
    });
    await renderWithProviders(<RoutineEditorScreen />);

    expect(await screen.findByDisplayValue('Push Day')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Remove Squat' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Remove set 2 of Bench Press' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() => expect(router.back).toHaveBeenCalledTimes(1));
    expect(await bodyOf(requestTo(fetchMock, 'PUT', '/api/v1/users/me/routines/r1'))).toEqual({
      name: 'Push Day',
      exercises: [{ exerciseId: 'bench', sets: [{ weightKg: 60, reps: 8 }] }],
    });

    await fireEvent.press(screen.getByRole('button', { name: 'Delete this routine' }));
    expect(screen.getByText(/Workouts you saved from it stay on your calendar/)).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Delete routine' }));
    await waitFor(() => expect(requestTo(fetchMock, 'DELETE', '/api/v1/users/me/routines/r1')).toBeDefined());
    await waitFor(() => expect(router.back).toHaveBeenCalledTimes(2));
  });
});

describe('WorkoutScreen', () => {
  it('starts from the draft and saves the workout to today, then shows the calendar', async () => {
    (useLocalSearchParams as jest.Mock).mockReturnValue({ routineId: 'r1' });
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/users/me/routines/r1/draft': DRAFT,
      'POST /api/v1/users/me/workouts': () => jsonResponse(201, WORKOUT),
    });
    await renderWithProviders(<WorkoutScreen today="2026-12-07" />);

    expect(await screen.findByRole('header', { name: 'Push Day' })).toBeOnTheScreen();
    expect(screen.getByText('Today, December 7')).toBeOnTheScreen();
    await fireEvent.changeText(screen.getByLabelText('Bench Press, set 2, reps'), '0');
    await fireEvent.changeText(screen.getByLabelText('Squat, set 1, weight in kg'), '82.5');
    await fireEvent.press(screen.getByRole('button', { name: 'Finish and save' }));

    await waitFor(() => expect(router.navigate).toHaveBeenCalledWith('/calendar'));
    expect(router.back).toHaveBeenCalled();
    expect(await bodyOf(requestTo(fetchMock, 'POST', '/api/v1/users/me/workouts'))).toEqual({
      routineId: 'r1',
      performedOn: '2026-12-07',
      exercises: [
        {
          exerciseId: 'bench',
          sets: [
            { weightKg: 60, reps: 8 },
            { weightKg: 60, reps: 0 },
          ],
        },
        { exerciseId: 'squat', sets: [{ weightKg: 82.5, reps: 5 }] },
      ],
    });
  });

  it('can move the workout to an earlier day but not past today', async () => {
    (useLocalSearchParams as jest.Mock).mockReturnValue({ routineId: 'r1' });
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/users/me/routines/r1/draft': DRAFT,
      'POST /api/v1/users/me/workouts': () => jsonResponse(201, WORKOUT),
    });
    await renderWithProviders(<WorkoutScreen today="2026-12-07" />);

    expect(await screen.findByRole('button', { name: 'Day after' })).toBeDisabled();
    await fireEvent.press(screen.getByRole('button', { name: 'Day before' }));
    expect(screen.getByText('Sunday, December 6')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Finish and save' }));
    await waitFor(() => expect(requestTo(fetchMock, 'POST', '/api/v1/users/me/workouts')).toBeDefined());
    expect((await bodyOf(requestTo(fetchMock, 'POST', '/api/v1/users/me/workouts'))).performedOn).toBe('2026-12-06');
  });

  it('shows a server refusal in plain words', async () => {
    (useLocalSearchParams as jest.Mock).mockReturnValue({ routineId: 'r1' });
    mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/users/me/routines/r1/draft': DRAFT,
      'POST /api/v1/users/me/workouts': () =>
        jsonResponse(400, {
          code: 'VALIDATION_FAILED',
          status: 400,
          detail: 'The workout was not accepted.',
          errors: [{ field: 'performedOn', message: 'at most 10 workouts a day' }],
        }),
    });
    await renderWithProviders(<WorkoutScreen today="2026-12-07" />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Finish and save' }));
    expect(await screen.findByText('You can save up to 10 workouts a day.')).toBeOnTheScreen();
    expect(router.back).not.toHaveBeenCalled();
  });

  it('changes a saved workout', async () => {
    (useLocalSearchParams as jest.Mock).mockReturnValue({ workoutId: 'w1' });
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/users/me/workouts/w1': WORKOUT,
      'PUT /api/v1/users/me/workouts/w1': WORKOUT,
    });
    await renderWithProviders(<WorkoutScreen today="2026-12-07" />);

    expect(await screen.findByText('Saturday, December 5')).toBeOnTheScreen();
    await fireEvent.changeText(screen.getByLabelText('Bench Press, set 2, reps'), '7');
    await fireEvent.press(screen.getByRole('button', { name: 'Save changes' }));

    await waitFor(() => expect(router.back).toHaveBeenCalled());
    expect(router.navigate).not.toHaveBeenCalled();
    expect(await bodyOf(requestTo(fetchMock, 'PUT', '/api/v1/users/me/workouts/w1'))).toEqual({
      performedOn: '2026-12-05',
      exercises: [
        {
          sets: [
            { weightKg: 60, reps: 8 },
            { weightKg: 60, reps: 7 },
          ],
        },
        { sets: [{ weightKg: 0, reps: 12 }] },
      ],
    });
  });
});

describe('CalendarScreen', () => {
  it('shows the current month with workout days filled in and opens a day', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/users/me/workouts/calendar': (request: Request) => {
        const month = new URL(request.url).searchParams.get('month');
        return jsonResponse(200, {
          month,
          workouts:
            month === '2026-12'
              ? [
                  { id: 'w1', name: 'Push Day', performedOn: '2026-12-05' },
                  { id: 'w2', name: 'Legs', performedOn: '2026-12-05' },
                  { id: 'w3', name: 'Pull Day', performedOn: '2026-12-07' },
                ]
              : [],
        });
      },
    });
    await renderWithProviders(<CalendarScreen today="2026-12-07" />);

    expect(await screen.findByRole('header', { name: 'December 2026' })).toBeOnTheScreen();
    expect(await screen.findByText('3 workouts this month. Tap a filled day to see it.')).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: 'Saturday, December 5, 2 workouts' })).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: 'Thursday, December 3' })).toBeDisabled();

    await fireEvent.press(screen.getByRole('button', { name: 'Monday, December 7, 1 workout' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/training/day', params: { date: '2026-12-07' } });

    await fireEvent.press(screen.getByRole('button', { name: 'Previous month' }));
    expect(await screen.findByRole('header', { name: 'November 2026' })).toBeOnTheScreen();
    expect(await screen.findByText('No workouts this month. Finish a routine to see it here.')).toBeOnTheScreen();
    const months = fetchMock.mock.calls.map((call) => new URL((call[0] as Request).url).searchParams.get('month'));
    expect(months).toEqual(expect.arrayContaining(['2026-12', '2026-11']));
  });
});

describe('WorkoutDayScreen', () => {
  it('lists what was lifted, and edits or deletes a workout', async () => {
    (useLocalSearchParams as jest.Mock).mockReturnValue({ date: '2026-12-05' });
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/users/me/workouts': { date: '2026-12-05', workouts: [WORKOUT] },
      'DELETE /api/v1/users/me/workouts/w1': () => new Response(null, { status: 204 }),
    });
    await renderWithProviders(<WorkoutDayScreen />);

    expect(await screen.findByRole('header', { name: 'Saturday, December 5' })).toBeOnTheScreen();
    expect(await screen.findByText('60 kg × 8')).toBeOnTheScreen();
    expect(screen.getByText('Skipped')).toBeOnTheScreen();
    expect(screen.getByText('Old Exercise')).toBeOnTheScreen();
    expect(screen.getByText('Body weight × 12')).toBeOnTheScreen();
    expect(new URL((requestTo(fetchMock, 'GET', '/api/v1/users/me/workouts') as Request).url).searchParams.get('date')).toBe(
      '2026-12-05',
    );

    await fireEvent.press(screen.getByRole('button', { name: 'Edit' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/training/workout', params: { workoutId: 'w1' } });

    await fireEvent.press(screen.getByRole('button', { name: 'Delete Push Day' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Delete workout' }));
    await waitFor(() => expect(requestTo(fetchMock, 'DELETE', '/api/v1/users/me/workouts/w1')).toBeDefined());
  });
});
