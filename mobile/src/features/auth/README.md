# features/auth

Sign-up, sign-in and the session (docs/adr/0006, docs/security.md).

| File | Role |
| --- | --- |
| `sessionStore.ts` | The session in memory and in the keychain; `loading`, `signedOut` or `signedIn` |
| `sessionManager.ts` | Connects the API client to the session: fresh tokens, one refresh at a time, sign-out |
| `authApi.ts` | Calls to every `/api/v1/auth` endpoint |
| `appleSignIn.ts` | Sign in with Apple with a fresh nonce per attempt |
| `pendingSocialSignIn.ts` | Holds a first-time Apple token in memory while the user fills in a profile |
| `WelcomeScreen.tsx` | Signed-out start: create an account, log in, or continue with Apple |
| `SignUpScreen.tsx`, `VerifyEmailScreen.tsx` | Email signup: the form, then the emailed 6-digit code |
| `SignInScreen.tsx` | Email and password login |
| `PasswordResetScreens.tsx` | Forgotten password: ask for a code, then set a new password |
| `CompleteProfileScreen.tsx` | First Apple sign-in: username, birth date, division |

Google sign-in is not here yet: it needs Google OAuth client ids and a development build (it does
not run in Expo Go). The server side is built and tested.
