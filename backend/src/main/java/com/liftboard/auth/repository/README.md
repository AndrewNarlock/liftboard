# auth/repository

Database access for the auth tables. State changes on refresh tokens are single conditional UPDATEs, so racing requests cannot both win.
