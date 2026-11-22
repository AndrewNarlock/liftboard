import { fireEvent, screen, waitFor } from '@testing-library/react-native';
import * as AppleAuthentication from 'expo-apple-authentication';
import { router } from 'expo-router';
import { Platform } from 'react-native';

import { jsonResponse, mockFetch, renderWithProviders } from '@/test/render';

import { isAppleSignInAvailable, signInWithApple } from './appleSignIn';
import { usePendingSocialSignIn } from './pendingSocialSignIn';
import { useSessionStore } from './sessionStore';
import { WelcomeScreen } from './WelcomeScreen';

jest.mock('expo-crypto', () => ({
  randomUUID: () => 'raw-nonce',
  digestStringAsync: jest.fn(async () => 'hashed-nonce'),
  CryptoDigestAlgorithm: { SHA256: 'SHA-256' },
}));

jest.mock('expo-apple-authentication', () => {
  const { Pressable, Text } = jest.requireActual<typeof import('react-native')>('react-native');
  return {
  isAvailableAsync: jest.fn(async () => true),
  signInAsync: jest.fn(),
  AppleAuthenticationScope: { EMAIL: 1, FULL_NAME: 0 },
  AppleAuthenticationButtonType: { CONTINUE: 1 },
  AppleAuthenticationButtonStyle: { BLACK: 2 },
  AppleAuthenticationButton: ({ onPress }: { onPress: () => void }) => (
    <Pressable accessibilityRole="button" accessibilityLabel="Continue with Apple" onPress={onPress}>
      <Text>Continue with Apple</Text>
    </Pressable>
  ),
  };
});

const SESSION = {
  userId: 'u1',
  tokenType: 'Bearer',
  accessToken: 'a',
  accessTokenExpiresAt: '2099-01-01T00:00:00Z',
  refreshToken: 'r',
  refreshTokenExpiresAt: '2099-01-01T00:00:00Z',
};

const signInAsync = AppleAuthentication.signInAsync as jest.Mock;

beforeEach(async () => {
  jest.clearAllMocks();
  Platform.OS = 'ios';
  await useSessionStore.getState().clear();
  usePendingSocialSignIn.getState().set(null);
});

describe('WelcomeScreen', () => {
  it('offers email signup and login', async () => {
    await renderWithProviders(<WelcomeScreen />);

    await fireEvent.press(screen.getByRole('button', { name: 'Create an account' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Log in' }));

    expect(router.push).toHaveBeenCalledWith('/sign-up');
    expect(router.push).toHaveBeenCalledWith('/sign-in');
  });

  it('signs a returning Apple user straight in, sending the raw nonce', async () => {
    signInAsync.mockResolvedValue({ identityToken: 'apple-jwt' });
    const fetchMock = mockFetch(async () => jsonResponse(200, { outcome: 'SIGNED_IN', session: SESSION }));
    await renderWithProviders(<WelcomeScreen />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Continue with Apple' }));

    await waitFor(() => expect(useSessionStore.getState().status).toBe('signedIn'));
    expect(signInAsync).toHaveBeenCalledWith(expect.objectContaining({ nonce: 'hashed-nonce' }));
    const body = JSON.parse(await (fetchMock.mock.calls[0]?.[0] as Request).text());
    expect(body).toMatchObject({ provider: 'APPLE', idToken: 'apple-jwt', nonce: 'raw-nonce' });
  });

  it('asks a new Apple user for a profile, holding the token in memory', async () => {
    signInAsync.mockResolvedValue({ identityToken: 'apple-jwt' });
    mockFetch(async () => jsonResponse(200, { outcome: 'PROFILE_REQUIRED', email: 'x@privaterelay.appleid.com' }));
    await renderWithProviders(<WelcomeScreen />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Continue with Apple' }));

    await waitFor(() => expect(router.push).toHaveBeenCalledWith('/complete-profile'));
    expect(usePendingSocialSignIn.getState().pending).toEqual({
      provider: 'APPLE',
      idToken: 'apple-jwt',
      nonce: 'raw-nonce',
      email: 'x@privaterelay.appleid.com',
    });
  });

  it('does nothing when the user cancels, and explains a conflict', async () => {
    signInAsync.mockRejectedValueOnce({ code: 'ERR_REQUEST_CANCELED' });
    const fetchMock = mockFetch(async () =>
      jsonResponse(409, { code: 'CONFLICT', status: 409, detail: 'An account with this email already exists. Sign in with your email and password.' }),
    );
    await renderWithProviders(<WelcomeScreen />);
    await fireEvent.press(await screen.findByRole('button', { name: 'Continue with Apple' }));
    await waitFor(() => expect(signInAsync).toHaveBeenCalledTimes(1));
    expect(fetchMock).not.toHaveBeenCalled();

    signInAsync.mockResolvedValueOnce({ identityToken: 'apple-jwt' });
    await fireEvent.press(screen.getByRole('button', { name: 'Continue with Apple' }));

    expect(await screen.findByText('An account with this email already exists. Sign in with your email and password.')).toBeOnTheScreen();
  });

  it('hides Apple sign-in where it is not available', async () => {
    Platform.OS = 'android';
    expect(await isAppleSignInAvailable()).toBe(false);
    Platform.OS = 'ios';
    (AppleAuthentication.isAvailableAsync as jest.Mock).mockRejectedValueOnce(new Error('no'));
    expect(await isAppleSignInAvailable()).toBe(false);
  });

  it('refuses an Apple answer without an identity token', async () => {
    signInAsync.mockResolvedValueOnce({ identityToken: null });
    await expect(signInWithApple()).rejects.toThrow('identity token');
  });
});
