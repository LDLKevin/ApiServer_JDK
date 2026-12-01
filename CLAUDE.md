# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

Lightweight API server on plain JDK (`com.sun.net.httpserver`), Oracle via ojdbc8, logging via SLF4J + Logback, JSON via Gson. Stay on plain JDK: new dependencies or build tools only when the user asks ([ADR 0004](docs/adr/0004-plain-jdk-no-build-tool.md)). The user runs the Swing GUI and deploys a runnable jar exported from Eclipse.

`README.md` (Traditional Chinese) is the user-facing doc: config keys, adding an API, status codes, log layout. Update it in the same change whenever behavior, config keys, routes or deployment steps change. Read `docs/adr/` before changing config loading, logging, the handler contract or dependencies; use the terms in `GLOSSARY.md`.

## Compile check

`java`/`javac` on PATH is Java 8 and cannot build this. Use the STS-bundled Java 21 with `--release 17` (Git Bash):

```bash
J="/d/IDE/sts-4.30.0.RELEASE/plugins/org.eclipse.justj.openjdk.hotspot.jre.full.win32.x86_64_21.0.6.v20250130-0529/jre/bin"
rm -rf .verify-bin && "$J/javac" --release 17 -encoding UTF-8 -cp "lib/*" -d .verify-bin $(find src -name '*.java') && cp src/logback-apiserver.xml .verify-bin/
```

- Write compiler output to `.verify-bin/` or `run-bin/`. `bin/` belongs to Eclipse; leave it alone.
- Java 17 APIs only. Sources are UTF-8 and contain Chinese.
- No test suite. Smoke-test by running `com.eitc.apiserver.ApiServer <port>` with `-cp "D:/backend/ApiServer/.verify-bin;D:/backend/ApiServer/lib/*"` (Windows-style paths) from a scratch directory holding a test `.env`; add `-Dstdout.encoding=UTF-8` to read Chinese errors. A corporate proxy intercepts localhost: use `curl --noproxy '*'`.
- A new jar goes in `lib/` **and** in `.classpath`, otherwise the exported jar lacks it.

## Architecture

- **Framework**: `core` (HTTP, routing, params, error mapping), `core.config` (`.env`, Config.ini), `core.db` (named connections), `core.logging`, `gui`. **Endpoints**: `api/Routes.java` (the only route list) plus `api/<category>/` (handler + repository). Keep endpoint work inside `api/`. Framework changes are for framework features.
- `ApiHttpServer.start()` does everything per start, in order: `AppConfig.load()` (decrypts passwords) → `LogConfigurator.apply` → `Databases.fromConfig` (reads Config.ini) → `Routes.register` + `ClientAuthorizer`. Any misconfiguration throws `IllegalStateException` with a Traditional Chinese message, and the start fails. Config errors surface at start, never on first request.
- Every request is checked in `ApiHttpServer` before the handler, in this order: TCP peer not in `AUTH_TRUSTED_PROXIES` or no `X-Forwarded-For` → 401; unknown route → 404; client IP (right-most `X-Forwarded-For`) has no active `WPWB_APIC` scope for the path → 403; method → 405 ([ADR 0007](docs/adr/0007-client-ip-authorization.md)). Scopes are `/api/<category>/` or an exact route path; queried per request. Handlers never deal with authorization.
- Handlers get `ApiRequest`, return `ApiResult`, and never see `HttpExchange`. Error mapping happens only in `ApiHttpServer`: `IllegalArgumentException` → 400 (message goes to the client), SQLException code 1 → 409, else generic 500. Responses never carry SQL, stack traces or credentials.
- Logging: MDC `apiRoute` is set while a handler runs, and the SiftingAppender writes to `logs/api/<category>/<service>.log`. The config file is `logback-apiserver.xml`; it is deliberately not `logback.xml` ([ADR 0002](docs/adr/0002-one-log-file-per-route.md)).
- `.env` lives in the working directory. Every key is parsed and validated in `AppConfig`. The GUI settings tab edits through `EnvFile` and validates with `AppConfig.from`, so a new key needs `AppConfig`, `SettingsPanel`, `.env.example` and the README table.
- Keys ending in `_PASSWORD` are stored as `ENC(...)` (AES-256-GCM, fixed key in `core.config.SecretCipher`, [ADR 0006](docs/adr/0006-env-password-encryption.md)). `AppConfig` decrypts; the GUI encrypts on save and keeps unchanged ciphertext. Never log, print or display a decrypted password, and never change `SecretCipher.KEY` unless asked: it invalidates every deployed `.env`.
- CLI (`ApiServer`) and GUI (`gui.SwingApplication` → `ServerFrame`) share one `ApiHttpServer` and differ only in their `ServerEventListener`. The GUI runs start/stop and network I/O in `SwingWorker` and updates Swing on the EDT.
- Responses are `ApiResult<T>`, serialized by the single Gson in `core.JsonUtil` to `{code, message, data}` ([ADR 0005](docs/adr/0005-api-result-envelope-with-gson.md)). Handlers use only `success()`, `success(data)`, `success(message, data)`, `error(message)` (400) and `error(status, message)`. `code` is 0 or 1; the HTTP status stays meaningful; success is always 200. Framework messages are Traditional Chinese. Never hand-build JSON.
- Response data is a `record` in `api/<category>/`. Repositories map rows to records and read dates with `getObject(col, LocalDate.class)` / `LocalDateTime.class`, never `java.sql.Date`/`Timestamp`. SQL lives only in repositories: `PreparedStatement`, try-with-resources, one connection per operation.

## Agent skills

### Issue tracker

Issues are tracked in GitHub Issues (`LDLKevin/ApiServer_JDK`) via `curl` + REST API (`gh` is blocked here; token in `GITHUB_TOKEN`). See `docs/agents/issue-tracker.md`.

### Triage labels

Uses the five default triage labels (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`). See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: one `GLOSSARY.md` and `docs/adr/` at the repo root. See `docs/agents/domain.md`.
