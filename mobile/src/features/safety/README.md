# features/safety

Reporting posts, comments, profiles and lifts to the moderators (docs/PLAN.md section 5.6,
docs/adr/0015). Blocking lives in `features/social`.

| File | Role |
| --- | --- |
| `ReportScreen.tsx` | Pick a reason, add optional details, send |
| `ReportLink.tsx` | The small "Report" button on posts, comments, profiles and lift history |
| `reportApi.ts` | The report call and the reasons that fit each kind of target |

Board rows report a lift with a long press (or the screen reader's "Report this lift" action).
