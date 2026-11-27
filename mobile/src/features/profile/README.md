# features/profile

The signed-in user's profile and settings.

| File | Role |
| --- | --- |
| `profileApi.ts` | Calls to `/api/v1/users/...` and `/api/v1/media/uploads` |
| `useMyProfile.ts` | The profile query and the update mutation that refreshes the cache |
| `avatarUpload.ts` | Pick a photo, crop and shrink it on the device, upload it straight to storage, set it as the avatar |
| `dataExport.ts` | "Download my data": write the export to a temporary file, share it, delete it |
| `ProfileScreen.tsx` | Picture, name, bio, division, latest body weight, lift stats and recent lifts |
| `PublicProfileScreen.tsx` | Another lifter, opened from a board row: profile, stats and lifts unless the profile is private |
| `EditProfileScreen.tsx` | Edit name, bio, height, body weight, division and birth date |
| `SettingsScreen.tsx` | Units, privacy, data export, sign out, delete account |
