# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

Lightweight API server built on plain JDK only: HTTP via `com.sun.net.httpserver.HttpServer`, Oracle access via `lib/ojdbc8.jar`. No Spring, Maven, Gradle, or third-party JSON library — do not introduce them without being asked. `README.md` (Traditional Chinese) is the detailed design doc; keep it in sync when changing routes, behavior, or build steps.

## Build & Run

There is no build tool and no test suite. Compile with `javac` directly. The `java`/`javac` on PATH is **Java 8**, which cannot build or run this setup; use the Java 21 bundled with STS (it includes `javac`) and compile with `--release 17` to match Eclipse (PowerShell):

```powershell
$env:JAVA_HOME = "D:\IDE\sts-4.30.0.RELEASE\plugins\org.eclipse.justj.openjdk.hotspot.jre.full.win32.x86_64_21.0.6.v20250130-0529\jre"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
New-Item -ItemType Directory -Path run-bin -Force
javac --release 17 -encoding UTF-8 -cp "lib\ojdbc8.jar" -d run-bin `
  src/com/eitc/apiserver/*.java `
  src/com/eitc/apiserver/db/*.java `
  src/com/eitc/apiserver/handlers/*.java `
  src/com/eitc/apiserver/server/*.java `
  src/com/eitc/apiserver/gui/*.java

# CLI (default port 8080, optional port arg)
java -cp "run-bin;lib\ojdbc8.jar" com.eitc.apiserver.ApiServer 9090
# Swing GUI
java -cp "run-bin;lib\ojdbc8.jar" com.eitc.apiserver.gui.SwingApplication
```

- Command-line output goes to `run-bin/` (or `.verify-bin/` for compile checks); all three output dirs are gitignored. **Never write to `bin/`** — that is Eclipse's Java 17 output and would conflict.
- Source must compile under Java 17 (`--release 17`); don't use APIs newer than 17.
- Source files are UTF-8 and contain non-ASCII (Chinese route paths); always pass `-encoding UTF-8`.

Required environment variables: `DB_URL` (e.g. `jdbc:oracle:thin:@//host:1521/service`), `DB_USER`, `DB_PASSWORD`. `TestHandler`'s constructor reads them, and routes are built inside `ApiHttpServer.start()`, so the server fails to start if any is missing.

## Architecture

Request flow: `ApiHttpServer` (routing, method check, request/response logging) → `ApiHandler` implementation in `handlers/` (input validation, CRUD dispatch) → Repository in `db/` (all SQL, `PreparedStatement` only) → `OracleConnectionFactory` → `WPS1.API_TEST`.

- **One server core, two front ends.** CLI (`ApiServer` + `ConsoleServerEventListener`) and GUI (`SwingApplication` → `ServerFrame`) both drive the same `ApiHttpServer` and differ only in how they consume `ServerEventListener` events (start/stop, `RequestLog`, errors). Put server behavior in `ApiHttpServer`, not in a front end. The GUI performs start/stop in `SwingWorker` and marshals listener callbacks onto the EDT.
- **Routing** is an exact-path map in `ApiHttpServer.createRoutes()` under a single `/api` context. The current routes are `/api/關務1`, `/api/關務2`, `/api/關務3`, `/api/其他1`, `/api/其他2`, all mapped to `TestHandler`. Unknown path → 404; a method outside `handler.methods()` → 405 with an `Allow` header.
- **Handlers** implement `ApiHandler` (`methods()` + `handle()` returning `ApiResult(status, jsonBody)`). Convention: `IllegalArgumentException` → 400, Oracle error code 1 (unique constraint) → 409, anything else propagates and `ApiHttpServer` returns a generic 500. Never leak SQL, exception details, or credentials in responses; detailed errors go only to the listener (console/GUI log).
- **Parameters**: `RequestParameters` parses the query string and `application/x-www-form-urlencoded` bodies (8 KiB cap). It stashes the raw body in a `ThreadLocal` for request logging, masking fields whose names contain `password`/`token`/`secret`; `ApiHttpServer` clears it per request.
- **JSON** is built by hand with string concatenation; always pass dynamic values through `JsonUtil.quote()`.
- JDBC resources always use try-with-resources.

### Adding an endpoint

1. Create a Repository that holds the SQL.
2. Create a class in `com.eitc.apiserver.handlers` implementing `ApiHandler`, declaring allowed methods in `methods()`.
3. Validate input and return an `ApiResult` from `handle()`.
4. Register the path in `ApiHttpServer.createRoutes()`.
5. Add the new source directory to the `javac` command if it's a new package.

## Data notes

`WPS1.API_TEST.NAME` is `VARCHAR2(10 BYTE)` and treated as the unique key. `TestHandler` checks only ≤10 Java characters, so multibyte input can still exceed the 10-byte DB limit.

## Agent skills

### Issue tracker

Issues are tracked in GitHub Issues (`LDLKevin/ApiServer_JDK`) via `curl` + REST API (`gh` is blocked here; token in `GITHUB_TOKEN`). See `docs/agents/issue-tracker.md`.

### Triage labels

Uses the five default triage labels (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`). See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: one `GLOSSARY.md` and `docs/adr/` at the repo root. See `docs/agents/domain.md`.
