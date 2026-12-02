import { fireEvent, screen } from '@testing-library/react-native';
import { router } from 'expo-router';

import { ApiFailure } from '@/api/errors';
import { submitMessage } from '@/lib/forms';
import { mockApi } from '@/test/api';
import { boardRow, post } from '@/test/fixtures';
import { renderWithProviders } from '@/test/render';

import { PostCard } from '../feed/PostCard';
import { BoardRowView } from '../leaderboard/BoardRowView';
import { LiftHistory } from '../lifts/LiftHistory';

/** Every post, profile, comment and lift that is not your own can be reported (docs/PLAN.md section 5.6). */

beforeEach(() => {
  jest.clearAllMocks();
});

describe('report buttons', () => {
  it("are on other people's posts but not your own", async () => {
    await renderWithProviders(<PostCard post={post('p1')} unit="KG" />);
    await fireEvent.press(screen.getByRole('button', { name: 'Report post by Kim' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/report', params: { targetType: 'POST', targetId: 'p1' } });
  });

  it('are not on your own posts', async () => {
    await renderWithProviders(<PostCard post={post('p2', { isMine: true })} unit="KG" />);
    expect(screen.queryByRole('button', { name: /Report post/ })).toBeNull();
    expect(screen.getByRole('button', { name: 'Delete post' })).toBeOnTheScreen();
  });

  it("report a lift from someone else's board row with a long press", async () => {
    await renderWithProviders(<BoardRowView row={boardRow(1, 'kim')} unit="KG" />);
    const row = screen.getByRole('button', { name: /1\. kim/ });
    await fireEvent(row, 'longPress');
    expect(router.push).toHaveBeenCalledWith({ pathname: '/report', params: { targetType: 'LIFT', targetId: 'lift-1' } });

    await fireEvent(row, 'accessibilityAction', { nativeEvent: { actionName: 'report' } });
    expect(router.push).toHaveBeenCalledTimes(2);
  });

  it('let a blocked lifter row be reported though it does not open', async () => {
    await renderWithProviders(
      <BoardRowView row={boardRow(2, 'blocked_one', { lifter: { username: 'blocked_one', canOpenProfile: false } })} unit="KG" />,
    );
    const row = screen.getByText('blocked_one');
    await fireEvent.press(row);
    expect(router.push).not.toHaveBeenCalled();
    await fireEvent(screen.getByLabelText(/2\. blocked_one/), 'longPress');
    expect(router.push).toHaveBeenCalledWith({ pathname: '/report', params: { targetType: 'LIFT', targetId: 'lift-2' } });
  });

  it('are not on your own board row', async () => {
    await renderWithProviders(<BoardRowView row={boardRow(3, 'me', { isViewer: true })} unit="KG" />);
    await fireEvent(screen.getByRole('button', { name: /3\. me \(you\)/ }), 'longPress');
    expect(router.push).not.toHaveBeenCalled();
  });

  it("are on someone else's lift history", async () => {
    mockApi({
      'GET /api/v1/users/kim/lifts': {
        lifts: [
          {
            id: 'l9',
            gymId: 'g1',
            gymName: 'Iron Temple',
            liftType: 'DEADLIFT',
            weightKg: 250,
            reps: 1,
            e1rmKg: 250,
            verificationStatus: 'UNVERIFIED',
            performedAt: '2026-11-27T12:00:00Z',
          },
        ],
      },
    });
    await renderWithProviders(<LiftHistory username="kim" unit="KG" canDelete={false} />);
    await fireEvent.press(await screen.findByRole('button', { name: 'Report Deadlift 250 kg × 1' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/report', params: { targetType: 'LIFT', targetId: 'l9' } });
  });
});

describe('a suspended account', () => {
  it("sees the server's explanation when signing in", () => {
    const failure = new ApiFailure('api', 'This account has been suspended for breaking the community rules.', {
      status: 403,
      code: 'ACCOUNT_SUSPENDED',
    });
    expect(submitMessage(failure)).toBe('This account has been suspended for breaking the community rules.');
  });
});
