# features/progress

Levels, XP and achievements with badges (docs/PLAN.md section 18, docs/adr/0021). The server
decides everything; the app only shows it, picks the showcase and sends the phone's time zone.

| File | Role |
| --- | --- |
| `progressApi.ts` | Calls to `/api/v1/users/me/progress`, `/me/time-zone`, `/me/showcase` and `/{username}/achievements` |
| `useProgress.ts` | Queries and mutations, `refreshProgress` for features that earn XP, and the time zone sync |
| `badgeRules.ts` | Section names, tier colors, what a badge shows, progress text, level progress, share text |
| `Badge.tsx` | One badge, flashier with each tier (`TIER_LOOKS`): bronze circle, silver rosette, gold burst with gloss, platinum burst with halo, sparkles and a shimmer. Plate count or icon; grey outline when locked, `?` when secret, check when verified |
| `useReducedMotion.ts` | Whether the phone asks for reduced motion, so the shimmer stays still |
| `LevelBar.tsx` | XP into the current level |
| `ShowcaseRow.tsx` | Up to 3 picked badges under a profile's name, and the link to every badge |
| `AchievementsScreen.tsx` | Every badge by section, with progress on your own page |
| `AchievementSheet.tsx` | One badge in detail; show it on your profile or share it |
| `CelebrationOverlay.tsx` | Celebrates new badges and level-ups once |
