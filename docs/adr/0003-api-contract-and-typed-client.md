# ADR 0003: Committed OpenAPI contract and a generated TypeScript client

- Status: accepted
- Date: 2026-11-11

## Context

`docs/PLAN.md` section 2 asks for "OpenAPI 3 generated from the backend; typed TypeScript client
generated from it", so the mobile app and the backend cannot drift apart, and section 8 asks for
"no breaking diff without a version bump". The plan does not name the tools.

## Decision

1. **springdoc-openapi** generates the OpenAPI document from the running controllers.
2. A copy is **committed** at `docs/api/openapi.json`. `OpenApiContractIT` fails when the running
   API differs from it. Refresh it with `./gradlew integrationTest -PupdateOpenApi`. Every API
   change is therefore a visible diff in the pull request.
3. On pull requests, **oasdiff** compares the contract with the base branch and fails on a breaking
   change (`backend.yml`).
4. **openapi-typescript** turns the contract into `mobile/src/api/schema.d.ts` (types only, no
   generated runtime code). `mobile.yml` fails if that file is stale.
5. **openapi-fetch**, a thin wrapper around `fetch`, is the runtime client. It reads those types, so
   a wrong path, parameter or field is a compile error in the app.

The generator lives in its own package, `tools/api-client/`, because openapi-typescript 7 needs
TypeScript 5 while Expo SDK 58 uses TypeScript 6. Keeping it apart avoids forcing an unsupported
combination into the app's dependency tree.

## Alternatives considered

- Generate the document at build time with the springdoc Gradle plugin: it has to boot the
  application with a database inside the build, which is what the integration test already does.
- OpenAPI Generator (`typescript-fetch`): emits a large amount of runtime code to review and ship.
- Hand-written types: exactly the drift the plan wants to prevent.
- Serve the document in production and generate from there: exposes it needlessly. It is off in
  the `prod` profile and blocked at the proxy.

## Consequences

- Changing the API is three steps: change the code, refresh the contract, run
  `npm run generate:api` in `mobile/`. CI rejects the pull request if any step is skipped.
- Two small tools sit outside the plan's named stack (openapi-typescript and openapi-fetch, plus
  oasdiff in CI). They implement an item the plan asks for.
- When openapi-typescript supports TypeScript 6, the generator can move into `mobile/`.
