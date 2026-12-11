#!/usr/bin/env python3
"""Compact delivery-lead session snapshot (read-only).

Prints a short markdown brief plus a JSON flags block so the agent can
recommend next moves without re-deriving git/AIDLC/doc facts via LLM.

Optional Atlassian (same basic-auth style as REST docs):
  ATLASSIAN_EMAIL + ATLASSIAN_API_TOKEN
If unset, prints ATLASSIAN_NEEDED and skips Jira/Confluence.
"""

from __future__ import annotations

import base64
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
CONFIG_PATH = Path(__file__).resolve().parents[1] / "config.json"


def run(cmd: list[str], cwd: Path | None = None) -> tuple[int, str]:
    p = subprocess.run(
        cmd,
        cwd=cwd or ROOT,
        text=True,
        capture_output=True,
        check=False,
    )
    out = (p.stdout or "").strip()
    err = (p.stderr or "").strip()
    return p.returncode, out if out else err


def days_ago(iso: str | None) -> str:
    if not iso:
        return "unknown"
    raw = iso.replace("Z", "+00:00")
    try:
        # Jira often returns 2026-11-15T13:55+0000
        if re.search(r"[+-]\d{4}$", raw):
            raw = raw[:-5] + raw[-5:-2] + ":" + raw[-2:]
        dt = datetime.fromisoformat(raw)
        if dt.tzinfo is None:
            dt = dt.replace(tzinfo=timezone.utc)
        delta = datetime.now(timezone.utc) - dt.astimezone(timezone.utc)
        d = max(0, delta.days)
        if d == 0:
            return "today"
        if d == 1:
            return "1 day ago"
        return f"{d} days ago"
    except ValueError:
        return iso


def git_section(flags: list[str]) -> dict:
    run(["git", "fetch", "--quiet"])
    _, branch = run(["git", "rev-parse", "--abbrev-ref", "HEAD"])
    _, status = run(["git", "status", "-sb", "--untracked-files=normal"])
    code, ab = run(["git", "rev-list", "--left-right", "--count", "@{u}...HEAD"])
    if code != 0:
        ahead, behind = None, None
        flags.append("git:no-upstream")
    else:
        behind_s, ahead_s = ab.split()
        ahead, behind = int(ahead_s), int(behind_s)
        if ahead:
            flags.append(f"git:ahead-{ahead}")
        if behind:
            flags.append(f"git:behind-{behind}")
    _, log = run(["git", "log", "-5", "--oneline", "--decorate"])
    _, last = run(["git", "log", "-1", "--format=%cI %s"])
    dirty = any(
        line.startswith((" M", "M ", "A ", "D ", "R ", "??", "MM", "AM"))
        for line in status.splitlines()[1:]
    ) or bool(status.splitlines()[1:])
    if dirty:
        flags.append("git:dirty")
    else:
        flags.append("git:clean")
    if ahead == 0 and behind == 0:
        flags.append("git:synced")
    return {
        "branch": branch,
        "status_sb": status,
        "ahead": ahead,
        "behind": behind,
        "dirty": dirty,
        "log": log.splitlines(),
        "last_commit": last,
        "last_commit_when": days_ago(last.split(" ", 1)[0] if last else None),
    }


def parse_aidlc_state(text: str) -> dict:
    def grab(label: str) -> str | None:
        m = re.search(rf"\*\*{re.escape(label)}\*\*:\s*(.+)", text)
        return m.group(1).strip() if m else None

    return {
        "current_stage": grab("Current Stage"),
        "last_completed": grab("Last Completed Stage"),
        "next_action": grab("Next Action"),
        "completed": grab("Completed"),
        "total_stages": grab("Total Stages"),
        "project": grab("Project"),
    }


def aidlc_section(cfg: dict, flags: list[str]) -> dict:
    intent_path = ROOT / cfg["activeIntentPath"]
    if not intent_path.is_file():
        flags.append("aidlc:missing-active-intent")
        return {"intent": None, "error": "active-intent missing"}
    slug = intent_path.read_text(encoding="utf-8").strip()
    state_path = ROOT / cfg["intentStateTemplate"].format(slug=slug)
    if not state_path.is_file():
        flags.append("aidlc:missing-state")
        return {"intent": slug, "error": f"missing {state_path.relative_to(ROOT)}"}
    text = state_path.read_text(encoding="utf-8", errors="replace")
    parsed = parse_aidlc_state(text)
    if (parsed.get("next_action") or "").lower().startswith("workflow complete"):
        flags.append("aidlc:workflow-complete")
    else:
        flags.append("aidlc:in-progress")
    return {"intent": slug, "state_path": str(state_path.relative_to(ROOT)), **parsed}


def docs_section(cfg: dict, flags: list[str]) -> list[dict]:
    rows = []
    missing = 0
    for rel in cfg["repoDocs"]:
        path = ROOT / rel
        if not path.is_file():
            missing += 1
            rows.append({"path": rel, "present": False})
            continue
        st = path.stat()
        rows.append(
            {
                "path": rel,
                "present": True,
                "bytes": st.st_size,
                "mtime": datetime.fromtimestamp(st.st_mtime, timezone.utc)
                .date()
                .isoformat(),
            }
        )
    if missing:
        flags.append(f"docs:missing-{missing}")
    else:
        flags.append("docs:ok")
    return rows


def atlassian_auth_header() -> str | None:
    email = os.environ.get("ATLASSIAN_EMAIL", "").strip()
    token = os.environ.get("ATLASSIAN_API_TOKEN", "").strip()
    if not email or not token:
        return None
    raw = f"{email}:{token}".encode()
    return "Basic " + base64.b64encode(raw).decode()


def http_json(url: str, auth: str) -> dict | list:
    req = urllib.request.Request(
        url,
        headers={
            "Authorization": auth,
            "Accept": "application/json",
            "User-Agent": "uk-rail-tracker-delivery-lead/1.0",
        },
    )
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode())


def jira_section(cfg: dict, auth: str, flags: list[str]) -> dict:
    base = cfg["site"].rstrip("/")
    project = cfg["jiraProject"]

    def search(jql: str, max_results: int = 10) -> list[dict]:
        body = json.dumps(
            {
                "jql": jql,
                "maxResults": max_results,
                "fields": ["summary", "status", "priority", "updated", "assignee"],
            }
        ).encode()
        req = urllib.request.Request(
            f"{base}/rest/api/3/search",
            data=body,
            method="POST",
            headers={
                "Authorization": auth,
                "Accept": "application/json",
                "Content-Type": "application/json",
                "User-Agent": "uk-rail-tracker-delivery-lead/1.0",
            },
        )
        with urllib.request.urlopen(req, timeout=30) as resp:
            data = json.loads(resp.read().decode())
        return data.get("issues") or []

    open_issues = search(
        f"project = {project} AND statusCategory != Done "
        "ORDER BY priority DESC, updated DESC",
        25,
    )
    recent = search(f"project = {project} ORDER BY updated DESC", 5)

    def slim(issue: dict) -> dict:
        fields = issue.get("fields") or {}
        status = ((fields.get("status") or {}).get("name")) or "?"
        updated = fields.get("updated")
        return {
            "key": issue.get("key"),
            "summary": fields.get("summary"),
            "status": status,
            "updated": updated,
            "updated_rel": days_ago(updated),
        }

    open_slim = [slim(i) for i in open_issues]
    recent_slim = [slim(i) for i in recent]
    in_progress = [
        i
        for i in open_slim
        if i["status"].lower() in {"in progress", "in development"}
        or "progress" in i["status"].lower()
    ]
    stale_days = int(cfg.get("staleInProgressDays", 7))
    stale = []
    for i in in_progress:
        rel = i.get("updated_rel") or ""
        m = re.match(r"(\d+) days ago", rel)
        if m and int(m.group(1)) > stale_days:
            stale.append(i["key"])
    if not open_slim:
        flags.append("jira:empty-open")
    if all(
        (i.get("summary") or "").lower().startswith("task ")
        or (i.get("summary") or "").lower().startswith("subtask ")
        for i in open_slim
    ) and open_slim:
        flags.append("jira:placeholder-summaries")
    if stale:
        flags.append("jira:stale-in-progress")
    else:
        flags.append("jira:ok" if open_slim else "jira:checked")
    return {
        "open_count": len(open_slim),
        "in_progress": in_progress,
        "stale_in_progress": stale,
        "open": open_slim[:15],
        "recent": recent_slim,
    }


def confluence_section(cfg: dict, auth: str, flags: list[str]) -> dict:
    base = cfg["site"].rstrip("/")
    space = cfg["confluenceSpace"]
    cql = urllib.parse.quote(f'space = {space} AND type = page')
    data = http_json(
        f"{base}/wiki/rest/api/search?cql={cql}&limit=50&expand=content.history",
        auth,
    )
    results = data.get("results") if isinstance(data, dict) else []
    by_title: dict[str, dict] = {}
    for r in results:
        title = r.get("title") or (r.get("content") or {}).get("title")
        if not title:
            continue
        last = r.get("lastModified") or r.get("friendlyLastModified")
        excerpt = r.get("excerpt") or ""
        # rough word count from excerpt (search API doesn't always give body)
        words = len(re.findall(r"\w+", excerpt))
        by_title[title] = {
            "title": title,
            "last_modified": last,
            "excerpt_words": words,
            "url": (base + "/wiki" + r["url"]) if r.get("url", "").startswith("/") else r.get("url"),
        }

    threshold = int(cfg.get("thinPageWordThreshold", 120))
    expected_out = []
    gaps = []
    for exp in cfg["expectedConfluencePages"]:
        role = exp["role"]
        if "title" in exp:
            hit = by_title.get(exp["title"])
            if not hit:
                gaps.append(f"missing:{exp['title']}")
                expected_out.append({"role": role, "title": exp["title"], "status": "missing"})
                continue
            status = "ok"
            # excerpt-only heuristic: short excerpt may still be a rich page
            if role in {"overview", "usage"} and hit["excerpt_words"] < 40:
                status = "thin?"
                gaps.append(f"thin?:{exp['title']}")
            expected_out.append({**hit, "role": role, "status": status})
        else:
            prefix = exp["titlePrefix"]
            matches = [t for t in by_title if t.startswith(prefix)]
            if not matches:
                gaps.append(f"missing-prefix:{prefix}")
                expected_out.append(
                    {"role": role, "titlePrefix": prefix, "status": "missing"}
                )
            else:
                for t in matches:
                    expected_out.append({**by_title[t], "role": role, "status": "ok"})
    if gaps:
        flags.append("confluence:gaps")
    else:
        flags.append("confluence:ok")
    return {
        "page_count": len(by_title),
        "expected": expected_out,
        "gaps": gaps,
        "thin_word_threshold_note": threshold,
    }


def overall(flags: list[str]) -> str:
    if any(f.startswith("git:behind") for f in flags) and "git:dirty" in flags:
        return "🔴 blocked hygiene"
    if "git:dirty" in flags or "git:no-upstream" in flags:
        return "🟡 gaps"
    if any(
        f.startswith(("jira:placeholder", "jira:empty", "confluence:gaps", "aidlc:workflow-complete", "docs:missing"))
        for f in flags
    ):
        return "🟡 gaps"
    return "🟢 ready"


def render(
    git: dict,
    aidlc: dict,
    docs: list[dict],
    jira: dict | None,
    conf: dict | None,
    flags: list[str],
    atlassian_needed: bool,
) -> str:
    lines: list[str] = []
    lines.append("# Session re-entry — UK Rail Tracker")
    lines.append("")
    away = git.get("last_commit_when") or "unknown"
    if jira and jira.get("recent"):
        away = f"{away} (git); Jira {jira['recent'][0].get('updated_rel')}"
    lines.append(f"**Away since:** {away}")
    lines.append(f"**Overall:** {overall(flags)}")
    lines.append("")
    lines.append("## Recent work (reminder)")
    if jira and jira.get("recent"):
        for i in jira["recent"]:
            lines.append(
                f"- {i['key']} — {i['summary']} ({i['status']}, {i['updated_rel']})"
            )
    elif atlassian_needed:
        lines.append("- _(Atlassian not queried — set ATLASSIAN_EMAIL + ATLASSIAN_API_TOKEN, or use MCP)_")
    else:
        lines.append("- _(none)_")
    lines.append("")
    lines.append("## Hygiene")
    sync = "synced"
    if git["ahead"] is None:
        sync = "no upstream"
    elif git["ahead"] or git["behind"]:
        sync = f"ahead {git['ahead']} / behind {git['behind']}"
    dirty = "dirty" if git["dirty"] else "clean"
    lines.append(f"- Git: `{git['branch']}`; {dirty}; {sync}")
    lines.append(f"- Last commit: {git.get('last_commit')}")
    if aidlc.get("intent"):
        lines.append(
            f"- AIDLC: `{aidlc['intent']}`; stage={aidlc.get('current_stage')}; "
            f"next={aidlc.get('next_action')}"
        )
    else:
        lines.append(f"- AIDLC: {aidlc.get('error') or 'unknown'}")
    lines.append("")
    lines.append("## Board")
    if jira:
        ip = ", ".join(i["key"] for i in jira.get("in_progress") or []) or "none"
        stale = ", ".join(jira.get("stale_in_progress") or []) or "none"
        lines.append(
            f"- Open: {jira['open_count']} · In progress: {ip} · Stale IP: {stale}"
        )
    else:
        lines.append("- _(skipped)_")
    lines.append("")
    lines.append("## Docs")
    if conf:
        gap_s = ", ".join(conf.get("gaps") or []) or "none"
        lines.append(f"- Confluence URT: {conf['page_count']} pages · gaps: {gap_s}")
        for p in conf.get("expected") or []:
            title = p.get("title") or p.get("titlePrefix")
            lines.append(f"  - [{p.get('status')}] {p.get('role')}: {title}")
    else:
        lines.append("- Confluence: _(skipped)_")
    missing_docs = [d["path"] for d in docs if not d.get("present")]
    if missing_docs:
        lines.append(f"- Repo docs missing: {', '.join(missing_docs)}")
    else:
        lines.append(f"- Repo docs: OK ({len(docs)} checked)")
    lines.append("")
    lines.append("## Flags")
    lines.append("```")
    lines.append(json.dumps(flags, indent=2))
    lines.append("```")
    if atlassian_needed:
        lines.append("")
        lines.append("ATLASSIAN_NEEDED")
    lines.append("")
    lines.append("## Agent fill-in")
    lines.append("- Recommended next move: _(judge from flags)_")
    lines.append("- Gaps (ask before fixing): _(list)_")
    lines.append("")
    lines.append("<details><summary>raw</summary>")
    lines.append("")
    lines.append("```json")
    lines.append(
        json.dumps(
            {
                "git": {
                    **git,
                    "status_sb": git["status_sb"].splitlines()[:30],
                },
                "aidlc": aidlc,
                "docs": docs,
                "jira": jira,
                "confluence": conf,
                "flags": flags,
            },
            indent=2,
            default=str,
        )
    )
    lines.append("```")
    lines.append("")
    lines.append("</details>")
    return "\n".join(lines)


def main() -> int:
    cfg = json.loads(CONFIG_PATH.read_text(encoding="utf-8"))
    flags: list[str] = []
    git = git_section(flags)
    aidlc = aidlc_section(cfg, flags)
    docs = docs_section(cfg, flags)

    auth = atlassian_auth_header()
    jira = conf = None
    atlassian_needed = auth is None
    if auth:
        try:
            jira = jira_section(cfg, auth, flags)
            conf = confluence_section(cfg, auth, flags)
        except (urllib.error.URLError, urllib.error.HTTPError, TimeoutError, json.JSONDecodeError) as e:
            flags.append(f"atlassian:error:{type(e).__name__}")
            atlassian_needed = True
            print(f"# Atlassian query failed: {e}", file=sys.stderr)

    print(render(git, aidlc, docs, jira, conf, flags, atlassian_needed))
    return 0


if __name__ == "__main__":
    sys.exit(main())
