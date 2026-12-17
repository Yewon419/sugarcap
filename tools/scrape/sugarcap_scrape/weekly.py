"""Weekly catalog refresh on this PC: scrape, sign, push a branch and open a PR.

Usage:
    python -m sugarcap_scrape.weekly --repo <checkout used only by this job> --key <pem>

Runs from Windows Task Scheduler because GitHub runners (US datacenter IPs) are refused by
several brand sites (compose, twosome, hollys, theventi, baskin, amasvin, ie-insomnia;
2026-12-17). The checkout must be clean; it is moved to a detached `origin/main` first.
When menus or published values changed, the catalogs are signed with the local key and pushed
to `catalog/weekly-<time>` with the diff report as the PR body. When nothing changed but a
brand failed, the report goes to an issue instead. Exit code 1 when any brand failed.
"""

from __future__ import annotations

import argparse
import logging
import subprocess
import sys
import tempfile
from datetime import UTC, datetime
from pathlib import Path

from sugarcap_scrape.refresh import refresh_and_diff, render_report
from sugarcap_scrape.signing import load_private_key, sign_catalogs, verify_catalogs

log = logging.getLogger(__name__)
# GitHub rejects issue and PR bodies over 65,536 characters.
BODY_LIMIT = 60000
PR_HEAD = (
    "로컬 주간 수집(`sugarcap_scrape.weekly`)이 수집하고 서명까지 마친 카탈로그다. "
    "보고서를 보고 이상한 값이 없으면 머지한다.\n\n"
)


def run(cmd: list[str], cwd: Path) -> str:
    result = subprocess.run(cmd, cwd=cwd, capture_output=True, text=True, encoding="utf-8")
    if result.returncode != 0:
        raise RuntimeError(
            f"{' '.join(cmd)} (in {cwd}) exited {result.returncode}\n"
            f"stdout: {result.stdout}\nstderr: {result.stderr}"
        )
    return result.stdout


def body(head: str, report: str) -> str:
    limit = BODY_LIMIT - len(head)
    if len(report) > limit:
        report = report[:limit] + "\n\n… (잘림)\n"
    return head + report


def checkout_main(repo: Path) -> None:
    dirty = run(["git", "status", "--porcelain"], repo)
    if dirty:
        raise RuntimeError(f"{repo} has local changes, refusing to refresh:\n{dirty}")
    run(["git", "fetch", "--prune", "origin"], repo)
    run(["git", "checkout", "--detach", "origin/main"], repo)


def open_pr(repo: Path, stamp: str, report: str) -> str:
    branch = f"catalog/weekly-{stamp}"
    run(["git", "switch", "-c", branch], repo)
    run(["git", "add", "data"], repo)
    run(["git", "commit", "-m", f"Weekly catalog refresh {stamp}"], repo)
    run(["git", "push", "-u", "origin", branch], repo)
    title = f"Weekly catalog refresh {stamp}"
    args = ["pr", "create", "--base", "main", "--head", branch, "--title", title]
    url = gh(repo, args, body(PR_HEAD, report))
    run(["git", "checkout", "--detach", "origin/main"], repo)
    run(["git", "branch", "-D", branch], repo)
    return url


def gh(repo: Path, args: list[str], text: str) -> str:
    """`gh <args> --body-file <text>`; the body goes through a file (too long for argv)."""
    with tempfile.TemporaryDirectory() as tmp:
        body_file = Path(tmp) / "body.md"
        body_file.write_text(text, encoding="utf-8")
        return run(["gh", *args, "--body-file", str(body_file)], repo).strip()


def open_issue(repo: Path, stamp: str, failed: int, report: str) -> str:
    title = f"Weekly catalog refresh {stamp}: {failed} failed"
    text = body("메뉴 변경은 없고 수집 실패만 있었다.\n\n", report)
    return gh(repo, ["issue", "create", "--title", title], text)


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, required=True, help="clean checkout for this job")
    parser.add_argument("--key", type=Path, required=True, help="Ed25519 private key (PEM)")
    args = parser.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    repo: Path = args.repo.resolve()
    data = repo / "data"
    key = load_private_key(args.key)
    checkout_main(repo)
    failures, diffs = refresh_and_diff(data)
    report = render_report(failures, diffs)
    stamp = datetime.now(UTC).strftime("%Y%m%d-%H%M")
    if all(diff.is_empty() for diff in diffs):
        run(["git", "checkout", "--", "data"], repo)
        if failures:
            log.info(
                "no menu changes, %d failed: %s",
                len(failures),
                open_issue(repo, stamp, len(failures), report),
            )
        else:
            log.info("no menu changes")
    else:
        sign_catalogs(data, key)
        verify_catalogs(data)
        log.info("opened %s, %d brands failed", open_pr(repo, stamp, report), len(failures))
    return 1 if failures else 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
