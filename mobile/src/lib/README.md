# src/lib

Small building blocks that are not UI and not tied to one feature.

| File | Role |
| --- | --- |
| `config.ts` | Decides which backend the app talks to (`EXPO_PUBLIC_API_URL`; release builds must use HTTPS) and which map style each theme loads |
| `queryClient.ts` | The TanStack Query client and the shared retry rule |
| `secureStorage.ts` | The iOS Keychain / Android Keystore wrapper. Tokens live here and nowhere else |
| `forms.ts` | Form rules that mirror the server's, and turning API failures into messages |
| `units.ts` | Kilograms and pounds: conversion, formatting (whole or as number and unit) and parsing typed weights |
| `divisions.ts` | The leaderboard divisions and their labels |
| `dates.ts` | Dates as people read them: `27 Nov 2026`, and `5m` / `3h` / `2d` ago for the feed |
