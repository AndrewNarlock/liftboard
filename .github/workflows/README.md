# CI workflows

| Workflow | Runs on | Purpose |
| --- | --- | --- |
| `backend.yml` | pull requests, pushes to main | Backend tests on real PostGIS, coverage gate, API contract, image build and scan |
| `mobile.yml` | pull requests, pushes to main | Types, lint, tests, generated API types, production bundle |
| `security.yml` | pull requests, pushes to main, weekly | gitleaks, Semgrep, Trivy, npm audit; weekly Dependency-Check and ZAP (nightly from public launch) |
| `deploy.yml` | started by hand | Build, scan, push and deploy the backend image |

Every action is pinned to a commit hash, with the version in a comment. Dependabot proposes updates
once a month, minor and patch versions only (major upgrades are done by hand, on purpose).

## Optional settings

Under Settings > Secrets and variables > Actions. Nothing here is needed for the main checks.

| Name | Kind | Turns on |
| --- | --- | --- |
| `NVD_API_KEY` | secret | Weekly OWASP Dependency-Check. Free key: https://nvd.nist.gov/developers/request-an-api-key |
| `E2E_ENABLED` = `true`, `E2E_API_URL` | variables | Maestro smoke test on an Android emulator, against an HTTPS test backend |
| `EAS_ENABLED` = `true` | variable | Expo EAS preview builds |
| `EXPO_TOKEN` | secret | Needed by the EAS job |
| `DEPLOY_*` | secrets | Production deploys; see `docs/runbooks/deploy.md` |

## Not yet exercised

The `e2e` and `eas-preview` jobs in `mobile.yml`, the `dependency-check`, `codeql` and `zap` jobs in
`security.yml`, and all of `deploy.yml` have never run, because the accounts, keys or server they
need do not exist yet. CodeQL runs only if the repository is public (it is not free for private
ones). Expect to adjust each of these the first time it is switched on.

## Cost note

A private repository gets a monthly allowance of free Actions minutes. The three always-on
workflows use a few minutes per push. The Android emulator job is the expensive one, which is one
reason it is opt-in.
