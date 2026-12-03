# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

Lightweight API server on plain JDK (`com.sun.net.httpserver`), Oracle via ojdbc8, logging via SLF4J + Logback, JSON via Gson. Stay on plain JDK: new dependencies or build tools only when the user asks ([ADR 0004](docs/adr/0004-plain-jdk-no-build-tool.md)). The user runs the Swing GUI and deploys a runnable jar exported from Eclipse.

`README.md` (Traditional Chinese) is the user-facing doc: config keys, adding an API, status codes, log layout. Update it in the same change whenever behavior, config keys, routes or deployment steps change. Read `docs/adr/` before changing config loading, logging, the handler contract or dependencies; use the terms in `GLOSSARY.md`.

The project is being improved step by step. The rules below and in the docs describe the current design, not fixed limits: when a better design needs to break one, propose it, and update this file, the README and the ADR (new or superseding) in the same change.

## Compile check

`java`/`javac` on PATH is Java 8 and cannot build this. Use the STS-bundled Java 21 with `--release 17` (Git Bash):

```bash
J="/d/IDE/sts-4.30.0.RELEASE/plugins/org.eclipse.justj.openjdk.hotspot.jre.full.win32.x86_64_21.0.6.v20250130-0529/jre/bin"
rm -rf .verify-bin && "$J/javac" --release 17 -encoding UTF-8 -cp "lib/*" -d .verify-bin $(find src -name '*.java') && cp src/logback-apiserver.xml .verify-bin/
```

- Write compiler output to `.verify-bin/` or `run-bin/`. `bin/` belongs to Eclipse; leave it alone.
- Java 17 APIs only. Sources are UTF-8 and contain Chinese.
- No test suite. Smoke-test by running `com.eitc.apiserver.ApiServer <port>` with `-cp "D:/backend/ApiServer/.verify-bin;D:/backend/ApiServer/lib/*"` (Windows-style paths) from a scratch directory holding a test `.env` (copy the project `.env` without printing it and set `API_CATEGORIES`); add `-Dstdout.encoding=UTF-8` to read Chinese errors. A corporate proxy intercepts localhost: use `curl --noproxy '*'`.
- A new jar goes in `lib/` **and** in `.classpath`, otherwise the exported jar lacks it.

## Architecture

- **Framework**: `core` (HTTP, routing, params, error mapping), `core.config` (`.env`, Config.ini), `core.db` (named connections), `core.logging`, `gui`. **Endpoints**: `api/Routes.java` (the only route list) plus `api/<category>/v<N>/XxxHandler.java`: one file per endpoint holding its response record, HTTP handling and SQL ([ADR 0010](docs/adr/0010-one-file-per-endpoint.md)). Keep endpoint work inside `api/`. Framework changes are for framework features.
- Paths are `/api/{category}/v{version}/{service}` ([ADR 0009](docs/adr/0009-versioned-routes.md)). A category is a group of customers behind one WAF entry, not a business domain. Production runs one process per entry (same jar, own folder and `.env`); each serves only the categories in `API_CATEGORIES`, others are 404 ([ADR 0008](docs/adr/0008-one-process-per-entry.md)). There is no source/IP check in the app: the host firewall must admit only the WAF.
- `Routes.register(RouteRegistry)` declares `path → db -> handler` factories; no DB is needed to list categories (the GUI check boxes use `RouteRegistry.declaredCategories()`). Factories run only for served categories.
- `ApiHttpServer.start()` runs per start: `AppConfig.load()` (decrypts passwords) → `ServerAssembly.assemble` (`LogConfigurator.apply` → every `API_CATEGORIES` entry has routes → `Databases.fromConfig` reads Config.ini → handlers of served categories → `RequestDispatcher`) → bind the port. Any misconfiguration throws `IllegalStateException` with a Traditional Chinese message, and the start fails. Config errors surface at start, never on first request.
- `ApiHttpServer` is only the HTTP adapter: it copies each `HttpExchange` into an `IncomingRequest` and writes the `OutgoingResponse`. Everything else about a request lives in `RequestDispatcher.dispatch` (never throws, no network): unknown route (incl. unserved category) → 404; method → 405; parse; handler; error mapping; access log and listener. Check request behavior in memory by building `IncomingRequest`s against a `RequestDispatcher` (same package), no socket or DB needed.
- Handlers get `ApiRequest`, return `ApiResult`, and never see `HttpExchange`. POST/PUT/PATCH bodies may be form, JSON or multipart ([ADR 0011](docs/adr/0011-request-body-form-json-multipart.md)): flat params come from any of them; `body(Class)` binds JSON to records (check required fields with `core.Validate`), `file`/`requireFile`/`files` return `UploadedFile`s. Other Content-Types → 415, bodies over `REQUEST_MAX_*_SIZE` → 413. Error mapping happens only in `RequestDispatcher`: `IllegalArgumentException` → 400 (message goes to the client), ORA-00001 → 409, constraint violations from client data (ORA-01400/01407/01438/02290/02291/12899) → 400 with fixed messages, else generic 500. Handlers read params with `ApiRequest.xxx(name)` (optional: `null` when absent or blank) and `requireXxx(name)` (400 when absent); malformed values are 400, unread params are ignored. Lengths and allowed values are left to table constraints. Responses never carry SQL, stack traces or credentials.
- Logging: MDC `clientIp` (right-most `X-Forwarded-For`, else the TCP peer) is set for every request and `apiRoute` while a handler runs; the SiftingAppender writes to `logs/api/<category>/<version>/<service>.log`. The config file is `logback-apiserver.xml`; it is deliberately not `logback.xml` ([ADR 0002](docs/adr/0002-one-log-file-per-route.md)).
- `.env` lives in the working directory. Every key is parsed and validated in `AppConfig`. The GUI settings tab edits through `EnvFile` and validates with `AppConfig.from`. Defaults and integer ranges are written only in `AppConfig` (`DEFAULTS`, `INT_RANGES`); `SettingsPanel` reads them through `defaultValue`/`valueOrDefault`/`intOrDefault`/`intRange` and never repeats a default. A new key needs `AppConfig`, a field in `SettingsPanel`, `.env.example` and the README table.
- Keys ending in `_PASSWORD` are stored as `ENC(...)` (AES-256-GCM, fixed key in `core.config.SecretCipher`, [ADR 0006](docs/adr/0006-env-password-encryption.md)). `AppConfig` decrypts; the GUI encrypts on save and keeps unchanged ciphertext. Never log, print or display a decrypted password, and never change `SecretCipher.KEY` unless asked: it invalidates every deployed `.env`.
- CLI (`ApiServer`) and GUI (`gui.SwingApplication` → `ServerFrame`) share one `ApiHttpServer` and differ only in their `ServerEventListener`. The GUI runs start/stop and network I/O in `SwingWorker` and updates Swing on the EDT.
- Responses are `ApiResult<T>`, serialized by the single Gson in `core.JsonUtil` to `{code, message, data}` ([ADR 0005](docs/adr/0005-api-result-envelope-with-gson.md)). Handlers use only `success()`, `success(data)`, `success(message, data)`, `found(optional)` (200 or 404 "查無資料"), `error(message)` (400) and `error(status, message)`. `code` is 0 or 1; the HTTP status stays meaningful; success is always 200. Framework messages are Traditional Chinese. Never hand-build JSON.
- Response data is normally a `public record` nested in its handler; use a `Map` when the keys are data (e.g. `eitcweb.v1.FinancialHandler` keys files by year). Company tables store dates as `VARCHAR2` (`YYYYMMDD`, `YYYY/MM/DD HH24:MI:SS`): handlers convert only through `core.db.DbDates` to `LocalDate`/`LocalDateTime` (JSON is ISO), never `java.sql.Date`/`Timestamp`. A malformed stored date throws `IllegalStateException` (→ 500, logged), never `IllegalArgumentException` (that would leak to the client). New tables follow `WPWB_<4 letters>` with columns prefixed by the same 4 letters, DDL in `docs/sql/`; existing company tables (e.g. `WPWBFILE`, `WPWBTABL`) keep their names and have no DDL here. SQL lives in the handler's private methods, as a text block inside the method: `PreparedStatement`, try-with-resources, one connection per operation. Write methods are `insertRow`/`updateRow`/`deleteRow` so they don't clash with HTTP's `delete(request)`.

## Agent skills

### Issue tracker

Issues are tracked in GitHub Issues (`LDLKevin/ApiServer_JDK`) via `curl` + REST API (`gh` is blocked here; token in `GITHUB_TOKEN`). See `docs/agents/issue-tracker.md`.

### Triage labels

Uses the five default triage labels (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`). See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: one `GLOSSARY.md` and `docs/adr/` at the repo root. See `docs/agents/domain.md`.
