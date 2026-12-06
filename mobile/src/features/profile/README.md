# features/profile

The signed-in user's profile and settings.

| File | Role |
| --- | --- |
| `profileApi.ts` | Calls to `/api/v1/users/...` |
| `useMyProfile.ts` | The profile query and the update mutation that refreshes the cache |
| `dataExport.ts` | "Download my data": write the export to a temporary file, share it, delete it |
| `ProfileScreen.tsx` | The You tab: picture (the default one while profile pictures are off), name, bio, division, follow counts and requests, a tile per lift, records, latest body weight (only you see it), then recent lifts or posts. Find lifters, Edit profile and Settings are at the top right |
| `ProfileHeader.tsx` | The top of a profile: picture, name, username and level side by side, bio, fact chips. Both profile screens put the follow counts under it, then the badge showcase (`../progress/ShowcaseRow.tsx`) |
| `PublicProfileScreen.tsx` | Another lifter: profile, follow counts, Follow button, stats, lifts and posts unless the profile is private; Block |
| `EditProfileScreen.tsx` | Edit name, bio, height, body weight, division and birth date |
| `SettingsScreen.tsx` | Theme (System, Light or Dark, kept on this phone), units, privacy, blocked lifters, push notifications, data export, sign out, delete account |
