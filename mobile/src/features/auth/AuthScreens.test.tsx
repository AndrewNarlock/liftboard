import { fireEvent, screen, waitFor } from '@testing-library/react-native';
import { router, useLocalSearchParams } from 'expo-router';

import { jsonResponse, mockFetch, renderWithProviders } from '@/test/render';

import { CompleteProfileScreen } from './CompleteProfileScreen';
import { ForgotPasswordScreen, ResetPasswordScreen } from './PasswordResetScreens';
import { usePendingSocialSignIn } from './pendingSocialSignIn';
import { useSessionStore } from './sessionStore';
import { SignInScreen } from './SignInScreen';
import { SignUpScreen } from './SignUpScreen';
import { VerifyEmailScreen } from './VerifyEmailScreen';

const SESSION = {
  userId: 'u1',
  tokenType: 'Bearer',
  accessToken: 'access',
  accessTokenExpiresAt: '2099-01-01T00:00:00Z',
  refreshToken: 'refresh',
  refreshTokenExpiresAt: '2099-01-01T00:00:00Z',
};

function problem(status: number, code: string, detail: string, errors?: { field: string; message: string }[]) {
  return jsonResponse(status, { type: 'urn:x', title: 't', status, code, detail, requestId: 'r1', errors }, 'application/problem+json');
}

async function bodyOf(fetchMock: jest.SpyInstance, call = 0) {
  return JSON.parse(await (fetchMock.mock.calls[call]?.[0] as Request).text());
}

beforeEach(async () => {
  jest.clearAllMocks();
  await useSessionStore.getState().clear();
});

describe('SignUpScreen', () => {
  async function fillValidForm() {
    await fireEvent.changeText(screen.getByLabelText('Email'), ' sam@example.com ');
    await fireEvent.changeText(screen.getByLabelText('Username'), 'sam_lifts');
    await fireEvent.changeText(screen.getByLabelText('Password'), 'correct horse battery');
    await fireEvent.changeText(screen.getByLabelText('Day of birth'), '5');
    await fireEvent.changeText(screen.getByLabelText('Month of birth'), '3');
    await fireEvent.changeText(screen.getByLabelText('Year of birth'), '1995');
    await fireEvent.press(screen.getByRole('radio', { name: 'Women' }));
    await fireEvent.press(screen.getByRole('checkbox', { name: 'I am 18 or older' }));
  }

  it('shows every problem before sending anything', async () => {
    const fetchMock = mockFetch(async () => new Response(null, { status: 202 }));
    await renderWithProviders(<SignUpScreen />);

    await fireEvent.press(screen.getByRole('button', { name: 'Continue' }));

    expect(screen.getByText('Enter a valid email address.')).toBeOnTheScreen();
    expect(screen.getByText('Use 3 to 20 letters, numbers or underscores.')).toBeOnTheScreen();
    expect(screen.getByText('Use at least 10 characters. A short phrase works well.')).toBeOnTheScreen();
    expect(screen.getByText('Enter your full date of birth.')).toBeOnTheScreen();
    expect(screen.getByText('Choose a division.')).toBeOnTheScreen();
    expect(screen.getByText('Please confirm you are 18 or older.')).toBeOnTheScreen();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('sends the form and moves to the code screen', async () => {
    const fetchMock = mockFetch(async () => new Response(null, { status: 202 }));
    await renderWithProviders(<SignUpScreen />);
    await fillValidForm();

    await fireEvent.press(screen.getByRole('button', { name: 'Continue' }));

    await waitFor(() =>
      expect(router.push).toHaveBeenCalledWith({ pathname: '/verify-email', params: { email: 'sam@example.com' } }),
    );
    expect(await bodyOf(fetchMock)).toEqual({
      email: 'sam@example.com',
      username: 'sam_lifts',
      password: 'correct horse battery',
      birthDate: '1995-03-05',
      division: 'WOMEN',
      confirmAdult: true,
    });
  });

  it('shows the server field errors under the right fields', async () => {
    mockFetch(async () =>
      problem(400, 'VALIDATION_FAILED', 'One or more fields are invalid.', [
        { field: 'password', message: 'is too common; choose something harder to guess' },
      ]),
    );
    await renderWithProviders(<SignUpScreen />);
    await fillValidForm();

    await fireEvent.press(screen.getByRole('button', { name: 'Continue' }));

    expect(await screen.findByText('Is too common; choose something harder to guess.')).toBeOnTheScreen();
    expect(screen.getByText('Please fix the highlighted fields.')).toBeOnTheScreen();
    expect(router.push).not.toHaveBeenCalled();
  });
});

describe('VerifyEmailScreen', () => {
  beforeEach(() => (useLocalSearchParams as jest.Mock).mockReturnValue({ email: 'sam@example.com' }));

  it('creates the account with the code and signs in', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(201, SESSION));
    await renderWithProviders(<VerifyEmailScreen />);
    expect(screen.getByText('Enter the 6-digit code we sent to sam@example.com.')).toBeOnTheScreen();

    await fireEvent.changeText(screen.getByLabelText('Code'), '12 34-56');
    await fireEvent.press(screen.getByRole('button', { name: 'Create account' }));

    await waitFor(() => expect(router.replace).toHaveBeenCalledWith('/profile'));
    expect((await bodyOf(fetchMock)).code).toBe('123456');
    expect(useSessionStore.getState().status).toBe('signedIn');
  });

  it('explains a wrong code', async () => {
    mockFetch(async () => problem(400, 'INVALID_CODE', 'That code is not right. Check the email and try again.'));
    await renderWithProviders(<VerifyEmailScreen />);

    await fireEvent.changeText(screen.getByLabelText('Code'), '000000');
    await fireEvent.press(screen.getByRole('button', { name: 'Create account' }));

    expect(await screen.findByText('That code is not right. Check the email and try again.')).toBeOnTheScreen();
    expect(useSessionStore.getState().status).toBe('signedOut');
  });

  it('sends a new code', async () => {
    const fetchMock = mockFetch(async () => new Response(null, { status: 202 }));
    await renderWithProviders(<VerifyEmailScreen />);

    await fireEvent.press(screen.getByRole('button', { name: 'Send a new code' }));

    expect(await screen.findByText('We sent a new code. It replaces the old one.')).toBeOnTheScreen();
    expect(await bodyOf(fetchMock)).toEqual({ email: 'sam@example.com' });
  });
});

describe('SignInScreen', () => {
  it('signs in and opens the profile', async () => {
    mockFetch(async () => jsonResponse(200, SESSION));
    await renderWithProviders(<SignInScreen />);

    await fireEvent.changeText(screen.getByLabelText('Email'), 'sam@example.com');
    await fireEvent.changeText(screen.getByLabelText('Password'), 'correct horse battery');
    await fireEvent.press(screen.getByRole('button', { name: 'Log in' }));

    await waitFor(() => expect(router.replace).toHaveBeenCalledWith('/profile'));
    expect(useSessionStore.getState().session?.accessToken).toBe('access');
  });

  it('shows the server message for wrong credentials and when backing off', async () => {
    const fetchMock = mockFetch(async () => problem(401, 'INVALID_CREDENTIALS', 'The email or password is incorrect.'));
    await renderWithProviders(<SignInScreen />);
    await fireEvent.changeText(screen.getByLabelText('Email'), 'sam@example.com');
    await fireEvent.changeText(screen.getByLabelText('Password'), 'wrong');

    await fireEvent.press(screen.getByRole('button', { name: 'Log in' }));
    expect(await screen.findByText('The email or password is incorrect.')).toBeOnTheScreen();

    fetchMock.mockImplementation(async () => problem(429, 'RATE_LIMITED', 'Too many attempts.'));
    await fireEvent.press(screen.getByRole('button', { name: 'Log in' }));
    expect(await screen.findByText('Too many attempts. Please wait a moment and try again.')).toBeOnTheScreen();
  });

  it('checks the email and links to password reset', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, SESSION));
    await renderWithProviders(<SignInScreen />);
    await fireEvent.changeText(screen.getByLabelText('Email'), 'nope');
    await fireEvent.changeText(screen.getByLabelText('Password'), 'x');

    await fireEvent.press(screen.getByRole('button', { name: 'Log in' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Forgot password?' }));

    expect(screen.getByText('Enter a valid email address.')).toBeOnTheScreen();
    expect(fetchMock).not.toHaveBeenCalled();
    expect(router.push).toHaveBeenCalledWith('/forgot-password');
  });
});

describe('password reset', () => {
  it('asks for a code and moves to the reset screen', async () => {
    mockFetch(async () => new Response(null, { status: 202 }));
    await renderWithProviders(<ForgotPasswordScreen />);

    await fireEvent.changeText(screen.getByLabelText('Email'), 'sam@example.com');
    await fireEvent.press(screen.getByRole('button', { name: 'Send code' }));

    await waitFor(() =>
      expect(router.push).toHaveBeenCalledWith({ pathname: '/reset-password', params: { email: 'sam@example.com' } }),
    );
  });

  it('sets the new password, then signs in with it', async () => {
    (useLocalSearchParams as jest.Mock).mockReturnValue({ email: 'sam@example.com' });
    const fetchMock = mockFetch(async (request) =>
      new URL(request.url).pathname.endsWith('/confirm') ? new Response(null, { status: 204 }) : jsonResponse(200, SESSION),
    );
    await renderWithProviders(<ResetPasswordScreen />);

    await fireEvent.changeText(screen.getByLabelText('Code'), '123456');
    await fireEvent.changeText(screen.getByLabelText('New password'), 'a brand new passphrase');
    await fireEvent.press(screen.getByRole('button', { name: 'Set new password' }));

    await waitFor(() => expect(router.replace).toHaveBeenCalledWith('/profile'));
    expect(await bodyOf(fetchMock, 0)).toEqual({ email: 'sam@example.com', code: '123456', newPassword: 'a brand new passphrase' });
    expect(await bodyOf(fetchMock, 1)).toMatchObject({ email: 'sam@example.com', password: 'a brand new passphrase' });
  });

  it('shows a weak new password under the field', async () => {
    (useLocalSearchParams as jest.Mock).mockReturnValue({ email: 'sam@example.com' });
    mockFetch(async () =>
      problem(400, 'VALIDATION_FAILED', 'invalid', [{ field: 'newPassword', message: 'is too common; choose something harder to guess' }]),
    );
    await renderWithProviders(<ResetPasswordScreen />);

    await fireEvent.changeText(screen.getByLabelText('Code'), '123456');
    await fireEvent.changeText(screen.getByLabelText('New password'), 'password123');
    await fireEvent.press(screen.getByRole('button', { name: 'Set new password' }));

    expect(await screen.findByText('Is too common; choose something harder to guess.')).toBeOnTheScreen();
  });
});

describe('CompleteProfileScreen', () => {
  it('sends the profile with the held Apple token and signs in', async () => {
    usePendingSocialSignIn.getState().set({ provider: 'APPLE', idToken: 'apple-jwt', nonce: 'n1', email: 'sam@privaterelay.appleid.com' });
    const fetchMock = mockFetch(async () => jsonResponse(200, { outcome: 'SIGNED_IN', session: SESSION }));
    await renderWithProviders(<CompleteProfileScreen />);
    expect(screen.getByText('Creating an account for sam@privaterelay.appleid.com.')).toBeOnTheScreen();

    await fireEvent.changeText(screen.getByLabelText('Username'), 'sam_lifts');
    await fireEvent.changeText(screen.getByLabelText('Day of birth'), '01');
    await fireEvent.changeText(screen.getByLabelText('Month of birth'), '12');
    await fireEvent.changeText(screen.getByLabelText('Year of birth'), '1990');
    await fireEvent.press(screen.getByRole('radio', { name: 'Open' }));
    await fireEvent.press(screen.getByRole('checkbox', { name: 'I am 18 or older' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Create account' }));

    await waitFor(() => expect(router.replace).toHaveBeenCalledWith('/profile'));
    expect(await bodyOf(fetchMock)).toMatchObject({
      provider: 'APPLE',
      idToken: 'apple-jwt',
      nonce: 'n1',
      profile: { username: 'sam_lifts', birthDate: '1990-12-01', division: 'OPEN', confirmAdult: true },
    });
    expect(usePendingSocialSignIn.getState().pending).toBeNull();
  });

  it('checks the form first', async () => {
    usePendingSocialSignIn.getState().set({ provider: 'APPLE', idToken: 'apple-jwt' });
    await renderWithProviders(<CompleteProfileScreen />);

    await fireEvent.press(screen.getByRole('button', { name: 'Create account' }));

    expect(screen.getByText('Choose a division.')).toBeOnTheScreen();
    expect(screen.getByText('A few details to set up your account.')).toBeOnTheScreen();
  });

  it('goes back to the welcome screen with nothing pending', async () => {
    usePendingSocialSignIn.getState().set(null);
    await renderWithProviders(<CompleteProfileScreen />);

    expect(screen.getByText('Redirect to /welcome')).toBeOnTheScreen();
  });
});
