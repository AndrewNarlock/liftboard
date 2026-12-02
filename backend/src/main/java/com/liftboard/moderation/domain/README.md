# moderation/domain

Report types and the moderation rules (docs/PLAN.md section 5.6, docs/adr/0015). Plain code, no database.

| Class | Role |
| --- | --- |
| `ReportTargetType` | Post, comment, profile or lift; which ones reports can hide automatically |
| `ReportReason` | Why something was reported |
| `ReportStatus` | Open, actioned or dismissed |
| `ModerationRules` | Hide after reports from 3 different people unless a moderator kept it; the 24-hour target |
| `OpenCase` | A target with open reports, as the queue lists it |
| `ReportEntry` | One report, as a moderator sees it |
| `AuditEntry` | One audit log entry for the admin page (never the IP hash) |
