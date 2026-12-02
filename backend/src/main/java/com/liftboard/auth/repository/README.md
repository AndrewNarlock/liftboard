# auth/repository

Database access for the auth tables. State changes on refresh tokens are single conditional UPDATEs, so racing requests cannot both win.

`StaffQueries` reads and writes `staff_members`; the TOTP secret is only ever handled encrypted, and a code's step is claimed with one conditional UPDATE.
