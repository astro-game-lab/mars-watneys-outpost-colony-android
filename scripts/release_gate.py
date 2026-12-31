"""Verify an exact qualified main commit; no secrets or release writes."""
import json
import os
import re
import subprocess

REPO = "astro-game-lab/mars-watneys-outpost-colony-android"
ID = 1518842101
JOBS = {
    "build", "Android qualification gate",
    "emulator (google-tv, system-images;android-36;google-tv;x86_64, tv_1080p, 1920x1080, 240)",
    "emulator (tablet, system-images;android-35;google_apis;x86_64, pixel_tablet, 2560x1600, 320)",
    "emulator (phone, system-images;android-35;google_apis;x86_64, pixel_6, 1080x2400, 420)",
}


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def verify(env, get):
    sha = env["GITHUB_SHA"]
    require(env["GITHUB_REPOSITORY"] == REPO and int(env["GITHUB_REPOSITORY_ID"]) == ID, "wrong repo")
    require(env["GITHUB_REF"] == "refs/heads/main" and env["GITHUB_EVENT_NAME"] == "workflow_dispatch", "manual main only")
    require(re.fullmatch(r"[0-9a-f]{40}", sha) and env["EXPECTED_SHA"] == sha, "wrong SHA")
    meta = get("")
    require(meta["id"] == ID and meta["full_name"] == REPO and meta["visibility"] == "public"
            and meta["private"] is False and meta["fork"] is False, "original public repository only")
    require(get("git/ref/heads/main")["object"]["sha"] == sha, "main moved")
    path = "actions/workflows/check.yml"
    workflow = get(path)
    require(workflow["state"] == "active" and workflow["path"] == ".github/workflows/check.yml", "wrong workflow")
    for event in ("workflow_dispatch", "push"):
        runs = get(f"{path}/runs?branch=main&event={event}&head_sha={sha}&per_page=1")["workflow_runs"]
        if not runs or runs[0]["conclusion"] != "success":
            continue
        run = runs[0]
        require(run["workflow_id"] == workflow["id"] and run["event"] == event
                and run["repository"]["id"] == run["head_repository"]["id"] == ID
                and run["head_sha"] == sha and run["head_branch"] == "main"
                and run["status"] == "completed", "invalid qualification run")
        jobs = get(f"actions/runs/{run['id']}/attempts/{run['run_attempt']}/jobs")
        require(jobs["total_count"] == len(jobs["jobs"]) == len(JOBS), "unexpected job count")
        require({j["name"] for j in jobs["jobs"]} == JOBS and all(j["conclusion"] == "success" and j["head_sha"] == sha
                for j in jobs["jobs"]), "incomplete device qualification")
        return run["id"]
    raise ValueError("no passing main qualification")


if __name__ == "__main__":
    def api(path):
        full = "repos/" + os.environ["GITHUB_REPOSITORY"] + ("/" + path if path else "")
        return json.loads(subprocess.check_output(["gh", "api", full]))
    print(verify(os.environ, api))
