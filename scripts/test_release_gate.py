import unittest
from release_gate import verify, REPO, ID, JOBS

SHA = "a" * 40
ENV = dict(GITHUB_REPOSITORY=REPO, GITHUB_REPOSITORY_ID=str(ID), GITHUB_SHA=SHA,
           EXPECTED_SHA=SHA, GITHUB_REF="refs/heads/main", GITHUB_EVENT_NAME="workflow_dispatch")


def check(change=lambda p, d: None, **env):
    def api(path):
        if not path:
            value = dict(id=ID, full_name=REPO, visibility="public", private=False, fork=False)
        elif path.startswith("git/"):
            value = {"object": {"sha": SHA}}
        elif path.startswith("actions/runs/"):
            value = dict(total_count=len(JOBS), jobs=[dict(name=name, conclusion="success", head_sha=SHA) for name in sorted(JOBS)])
        elif "?" not in path:
            value = dict(state="active", path=".github/workflows/check.yml", id=1)
        else:
            value = dict(workflow_runs=[dict(workflow_id=1, id=10, event="workflow_dispatch", repository=dict(id=ID),
                      head_repository=dict(id=ID), head_sha=SHA, head_branch="main", status="completed",
                      conclusion="success", run_attempt=1)]) if "event=workflow_dispatch" in path else dict(workflow_runs=[])
        change(path, value)
        return value
    return verify(ENV | env, api)


class Gate(unittest.TestCase):
    def test_pass(self):
        self.assertEqual(check(), 10)

    def test_wrong_environment(self):
        for key in ENV:
            with self.subTest(key=key), self.assertRaises(ValueError):
                check(**{key: "0"})

    def test_failed_evidence(self):
        changes = [
            lambda p,d: not p and d.update(private=True),
            lambda p,d: not p and d.update(fork=True),
            lambda p,d: "object" in d and d["object"].update(sha="b"*40),
            lambda p,d: "jobs" in d and d["jobs"][0].update(conclusion="skipped"),
            lambda p,d: "jobs" in d and d["jobs"][0].update(head_sha="b"*40),
            lambda p,d: "jobs" in d and d["jobs"][0].update(name="other"),
            lambda p,d: "jobs" in d and d.update(total_count=4),
            lambda p,d: "workflow_runs" in d and d.update(workflow_runs=[]),
        ]
        for i, change in enumerate(changes):
            with self.subTest(i=i), self.assertRaises(ValueError):
                check(change)


if __name__ == "__main__":
    unittest.main()
