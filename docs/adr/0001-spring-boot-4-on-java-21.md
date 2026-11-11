# ADR 0001: Spring Boot 4.1 on Java 21, not Spring Boot 3

- Status: accepted
- Date: 2026-11-11

## Context

`docs/PLAN.md` section 2 names "Java 21, Spring Boot 3". When Phase 0 started (November 2026) the
last Spring Boot 3 line, 3.5, had been out of free support since 30 June 2026: its final release
was 3.5.16 on 25 June 2026, and later security fixes are only available with a paid support
contract. The app stores birth dates, body measurements, location and videos, and the plan treats
security as a feature and wants no paid services. Starting a new codebase on a framework that no
longer receives free security patches would contradict both.

Supported lines at the time: Spring Boot 4.0 (free support to December 2026) and 4.1 (to July
2027). Source: https://endoflife.date/spring-boot and the release dates on Maven Central.

## Decision

Build on Spring Boot 4.1 (4.1.2 at the time of writing) with Java 21. Java stays at 21 as planned:
it is a long-term-support release, and Gradle downloads it automatically when it is not installed
(toolchain in `backend/build.gradle.kts`), so developers and CI use the same compiler.

## Alternatives considered

- Spring Boot 3.5.16, as the plan says: no free security patches from day one.
- Spring Boot 4.0: supported, but its free support ends one month after Phase 0.
- Paying for extended 3.5 support: a paid service, against the plan's cost goal.

## Consequences

- Everything in the plan still applies; Spring Boot 4 is the same framework one major version on.
  Differences that show up in code: Jackson 3 (`tools.jackson` packages), smaller starters
  (`spring-boot-starter-webmvc`, `spring-boot-starter-flyway`), and test annotations that moved
  packages. The code samples in the plan compile with small import changes.
- Spring Boot minor versions get about 13 months of free support. Plan a minor upgrade roughly
  twice a year; Dependabot opens the pull request and the test suite decides whether it is safe.
- Reverting to 3.5 would mean changing the plugin version, the starters and a few imports. It is
  cheap now and grows with every phase, so raise objections before Phase 1.
