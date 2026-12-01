# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

Lightweight API server on plain JDK: HTTP via `com.sun.net.httpserver.HttpServer`, Oracle via `lib/ojdbc8.jar`. No Spring, Maven, Gradle, or JSON library — do not introduce them without being asked. The app is mostly run through the Swing GUI; the user builds it in Eclipse and exports a runnable jar.

A framework refactor is in progress, tracked as GitHub issues #1–#5 (stages: framework → `.env` + Config.ini → Logback → GUI settings tab → docs). Read the open issues before larger changes. `README.md` (Traditional Chinese) is the user-facing doc; keep it in sync.

## Build (compile check)

The `java`/`javac` on PATH is **Java 8** and cannot be used. Use the Java 21 bundled with STS and compile with `--release 17` to match Eclipse. Collect sources recursively so new packages need no command change (Git Bash):

```bash
J="/d/IDE/sts-4.30.0.RELEASE/plugins/org.eclipse.justj.openjdk.hotspot.jre.full.win32.x86_64_21.0.6.v20250130-0529/jre/bin"
rm -rf .verify-bin && "$J/javac" --release 17 -encoding UTF-8 -cp "lib/*" -d .verify-bin $(find src -name '*.java') && cp src/logback-apiserver.xml .verify-bin/
"$J/java" -cp ".verify-bin;lib/*" com.eitc.apiserver.ApiServer 18080   # run from a dir with a test .env
```

- Output only to `.verify-bin/` or `run-bin/` (gitignored). **Never write to `bin/`** — that is Eclipse's output.
- Source must compile under Java 17; don't use newer APIs. Source is UTF-8; always pass `-encoding UTF-8`.
- A corporate proxy intercepts localhost HTTP: use `curl --noproxy '*'` for smoke tests.
- There is no test suite.
- Third-party jars live in `lib/` and must also be listed in Eclipse's `.classpath` (the user exports a runnable jar with "Package required libraries"). Current: `ojdbc8`, `slf4j-api` 2.0.17, `logback-core`/`logback-classic` 1.5.38.

Configuration comes from `.env` in the **working directory** (gitignored; template `.env.example`), loaded by `AppConfig` on every server start. `DB_CONFIG_INI_PATH` points at a DBA-maintained `Config.ini` whose sections hold `IP`/`PORT`/`SID`; `.env` holds named connections `DB_<NAME>_SECTION/USERNAME/PASSWORD` (at least `DEFAULT`). `Databases.fromConfig` reads Config.ini at start and builds `jdbc:oracle:thin:@IP:PORT:SID`. The section name is the lookup key and is not always the SID. Any config problem fails the start with a Traditional Chinese message naming the file/key/section. To smoke-test, run from a scratch directory containing a test `.env`.

## Architecture

Two areas with a hard boundary:

- **Framework** — `com.eitc.apiserver.core` (+ `core.db`) and `gui`. API maintainers should never need to touch it.
- **Endpoints** — `com.eitc.apiserver.api.Routes` (the only route list) and `com.eitc.apiserver.api.<category>` (handler + repository per endpoint). Adding an API = repository + handler + one `routes.add(...)` line.

Request flow: `ApiHttpServer` → route lookup → method check (405 + `Allow`) → `ApiRequest.parse` → `ApiHandler.handle(ApiRequest)` → `ApiResult` → response + `RequestLog` to the listener.

- `ApiHttpServer.start()` loads `AppConfig`, builds `Databases` and calls `Routes.register(...)` on every start; any misconfiguration fails the start.
- Routes must match `/api/{category}/{service}` (lower-case letters and digits), validated in `RouteRegistry.add`.
- Logging: SLF4J + Logback. `ApiHttpServer.start()` calls `LogConfigurator.apply`, which resets Logback and loads `src/logback-apiserver.xml` (bundled in the jar; deliberately not `logback.xml` so it isn't auto-loaded before `.env` is read) with `LOG_*` values from `.env`. While a handler runs, MDC `apiRoute` = `<category>/<service>` routes events to `logs/api/<category>/<service>.log` (SiftingAppender); everything else plus every ERROR goes to `logs/server/server.log`. One access line per request; 404/405 are logged in server.log. Handlers/repositories just use `LoggerFactory.getLogger(...)`.
- Handlers never see `HttpExchange`. Parameters: POST/PUT/PATCH read the form body (8 KiB cap, Content-Type must be form-urlencoded), other methods read the query string.
- Error mapping lives in `ApiHttpServer` only: `IllegalArgumentException` → 400 (message returned to client), `SQLException` with error code 1 → 409, anything else → generic 500. Never leak SQL, exception details, or credentials in responses.
- Repositories get a `ConnectionProvider` (`databases.getDefault()` or `databases.get("NAME")`), open a connection per operation, use `PreparedStatement` only and try-with-resources.
- JSON is hand-built; always pass dynamic values through `JsonUtil.quote()`.
- GUI "設定" tab (`gui/SettingsPanel`) edits `.env` through `EnvFile` (in-place updates, comments and unknown keys kept) and validates with `AppConfig.from` before saving; "測試連線" uses `Databases.testConnection`. Never add settings that only the GUI understands — new keys go through `AppConfig`.
- **One server core, two front ends**: CLI (`ApiServer` + `ConsoleServerEventListener`) and GUI (`SwingApplication` → `ServerFrame`) differ only in how they consume `ServerEventListener` events. The GUI starts/stops in `SwingWorker` and marshals callbacks onto the EDT.

## Agent skills

### Issue tracker

Issues are tracked in GitHub Issues (`LDLKevin/ApiServer_JDK`) via `curl` + REST API (`gh` is blocked here; token in `GITHUB_TOKEN`). See `docs/agents/issue-tracker.md`.

### Triage labels

Uses the five default triage labels (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`). See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: one `GLOSSARY.md` and `docs/adr/` at the repo root. See `docs/agents/domain.md`.
