# Issue tracker: GitHub (REST API via curl)

Issues and specs for this repo live as GitHub issues in `LDLKevin/ApiServer_JDK`. **The `gh` CLI is not available on this machine** (blocked by corporate endpoint security; do not try to install or work around it). Use `curl` against the GitHub REST API from the Bash tool, and `python -X utf8` for building and reading JSON (`jq` is not installed).

## Setup

- Auth: a Personal Access Token in the env var `GITHUB_TOKEN` (fine-grained, scoped to this repo, with **Issues: Read and write**). Never print, echo, log, or commit it. If it is unset, stop and ask the user to set it; don't ask them to paste it into the chat.
- Use these shell variables in every command:

```bash
API=https://api.github.com/repos/LDLKevin/ApiServer_JDK
H=(-sS --ssl-revoke-best-effort -H "Authorization: Bearer $GITHUB_TOKEN" -H "Accept: application/vnd.github+json" -H "X-GitHub-Api-Version: 2022-11-28")
```

- `--ssl-revoke-best-effort` is required: the corporate network blocks certificate revocation (CRL/OCSP) lookups, so Windows Schannel otherwise fails with `CRYPT_E_NO_REVOCATION_CHECK`. It keeps full certificate-chain verification. Never use `-k`/`--insecure`.
- Build request bodies with Python so quotes, newlines, and Chinese text are escaped correctly; pipe them to `curl --data-binary @-`. Never hand-concatenate JSON.
- `-X utf8` is required: issue text contains Traditional Chinese and Windows Python otherwise uses a non-UTF-8 console encoding.

## Conventions

- **Create an issue** (body from a heredoc):

```bash
python -X utf8 -c 'import json,sys; print(json.dumps({"title": sys.argv[1], "body": sys.stdin.read(), "labels": sys.argv[2:]}))' "Issue title" needs-triage <<'EOF' \
  | curl "${H[@]}" -X POST "$API/issues" --data-binary @- \
  | python -X utf8 -c 'import json,sys; d=json.load(sys.stdin); print(d.get("number"), d.get("html_url") or d)'
Multi-line body here.
EOF
```

- **Read an issue**:

```bash
curl "${H[@]}" "$API/issues/<n>" | python -X utf8 -c 'import json,sys; d=json.load(sys.stdin); print(json.dumps({k: d[k] for k in ("number","title","state","body")} | {"labels": [l["name"] for l in d["labels"]]}, ensure_ascii=False, indent=2))'
curl "${H[@]}" "$API/issues/<n>/comments?per_page=100" | python -X utf8 -c 'import json,sys; [print("---", c["user"]["login"], "\n", c["body"]) for c in json.load(sys.stdin)]'
```

- **List issues**: `curl "${H[@]}" "$API/issues?state=open&per_page=100&labels=<label>"`, then summarize with Python. This endpoint also returns PRs; drop entries that have a `pull_request` key.
- **Make an issue a sub-issue of a parent**: `curl "${H[@]}" -X POST "$API/issues/<parent>/sub_issues" -d '{"sub_issue_id": <child-db-id>}'`. `<child-db-id>` is the child's numeric database id (`.id` from **Read an issue**), not its `#number`. If sub-issues are unavailable, put `Part of #<parent>` at the top of the child body.
- **Comment on an issue**: `python -X utf8 -c 'import json,sys; print(json.dumps({"body": sys.stdin.read()}))' <<'EOF' | curl "${H[@]}" -X POST "$API/issues/<n>/comments" --data-binary @-`
- **Apply a label**: `curl "${H[@]}" -X POST "$API/issues/<n>/labels" -d '{"labels": ["<label>"]}'`
- **Remove a label**: `curl "${H[@]}" -X DELETE "$API/issues/<n>/labels/<label>"`
- **Close**: comment first (as above), then `curl "${H[@]}" -X PATCH "$API/issues/<n>" -d '{"state": "closed"}'`
- **Create a label**: `curl "${H[@]}" -X POST "$API/labels" -d '{"name": "<label>", "color": "ededed"}'` (HTTP 422 `already_exists` means it's already there).

Check every response: an error response is a JSON object with a `message` field. Report it instead of assuming success.

## Pull requests as a triage surface

**PRs as a request surface: no.** _(Set to `yes` if this repo treats external PRs as feature requests; `/triage` reads this flag.)_

When set to `yes`, PRs run through the same labels and states as issues. Labels and comments on a PR use the same `/issues/<n>/...` endpoints. Read a PR with `curl "${H[@]}" "$API/pulls/<n>"` and its diff with `curl "${H[@]}" -H "Accept: application/vnd.github.diff" "$API/pulls/<n>"`. For external PRs, list `"$API/pulls?state=open"` and keep entries whose `author_association` is not `OWNER`, `MEMBER`, or `COLLABORATOR`.

GitHub shares one number space across issues and PRs, so a bare `#42` may be either: read `"$API/issues/42"`. If it has a `pull_request` key, it's a PR.

## When a skill says "publish to the issue tracker"

Create a GitHub issue.

## When a skill says "fetch the relevant ticket"

Read it as in **Read an issue** above.

## Wayfinding operations

Used by `/wayfinder`. The **map** is a single issue with **child** issues as tickets.

- **Map**: a single issue labelled `wayfinder:map`, holding the Notes / Decisions-so-far / Fog body. Create it as in **Create an issue** with the `wayfinder:map` label.
- **Child ticket**: an issue linked to the map as a GitHub sub-issue (see **Make an issue a sub-issue of a parent**). Where sub-issues aren't enabled, add the child to a task list in the map body and put `Part of #<map>` at the top of the child body. Labels: `wayfinder:<type>` (`research`/`prototype`/`grilling`/`task`). Once claimed, the ticket is assigned to the driving dev.
- **Blocking**: GitHub's **native issue dependencies**. Add an edge with `curl "${H[@]}" -X POST "$API/issues/<child>/dependencies/blocked_by" -d '{"issue_id": <blocker-db-id>}'`, where `<blocker-db-id>` is the blocker's numeric database id. `.issue_dependencies_summary.blocked_by` on the issue counts open blockers (the live gate). Where dependencies aren't available, fall back to a `Blocked by: #<n>, #<n>` line at the top of the child body. A ticket is unblocked when every blocker is closed.
- **Frontier query**: list the map's open children (`"$API/issues/<map>/sub_issues"`, or the map's task list), drop any with an open blocker or an assignee; first in map order wins.
- **Claim**: `curl "${H[@]}" -X POST "$API/issues/<n>/assignees" -d '{"assignees": ["<login>"]}'` as the session's first write. Get `<login>` from `curl "${H[@]}" https://api.github.com/user`.
- **Resolve**: comment with the answer, close the issue, then append a context pointer (gist + link) to the map's Decisions-so-far by PATCHing the map's `body`.
