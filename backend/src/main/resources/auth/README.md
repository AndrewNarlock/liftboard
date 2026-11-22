# auth resources

`common-passwords.txt`: passwords that signup and password reset refuse, used by `PasswordPolicy`.

Source: the SecLists project (MIT licence),
`Passwords/Common-Credentials/xato-net-10-million-passwords-100000.txt`, lowercased, de-duplicated and
cut to entries of 10 to 128 characters (shorter ones already fail the length rule). Matching ignores
case. To refresh it, repeat those steps; keep one password per line.
