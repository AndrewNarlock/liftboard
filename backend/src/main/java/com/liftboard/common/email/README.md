# common/email

Email delivery shared by every feature.

| Class | Role |
| --- | --- |
| `Mailer` | What features call. Sends in the background after the transaction commits |
| `EmailSender` | The delivery interface |
| `SmtpEmailSender` | Production: sends through `spring.mail.*` |
| `LoggingEmailSender` | Development: writes emails (with codes) to the log. Production refuses it |
