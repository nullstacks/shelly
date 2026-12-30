"""Run on Linux or WSL with python3 app/src/test/agent_approval.py. No agent account needed."""
import json
import os
from pathlib import Path
import subprocess
import tempfile
import time
import unittest

SCRIPT = Path(__file__).resolve().parents[1] / "main/assets/agents/agent.sh"


class Approval(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.home = Path(tmp.name)
        self.run_dir = self.home / ".shelly/run"
        # A synthetic Codex process and tmux pane. Never contact the user's tmux server.
        for cmd, out in [("ps", "11 1 pts/3 codex"), ("tmux", "42//:%1//:/dev/pts/3//:/demo//:demo"), ("herdr", "")]:
            path = self.home / cmd
            path.write_text(f"#!/bin/sh\necho '{out}'\n")
            path.chmod(0o700)
        self.env = dict(os.environ, HOME=tmp.name, TMUX="socket,42,0", TMUX_PANE="%1",
                        PATH=f"{tmp.name}:/usr/bin:/bin", CODEX_HOME=tmp.name)

    def request(self, agent="claude", extra=None):
        existing = set((self.run_dir / "ask").glob("*"))
        payload = dict(cwd="/demo", tool_name="Bash", tool_input={"command": "pwd"})
        payload.update(extra or {})
        p = subprocess.Popen(["sh", SCRIPT, "hook", agent, "PermissionRequest", "persistent"],
                             env=self.env, stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
        self.addCleanup(self.finish, p)
        p.stdin.write(json.dumps(payload, separators=(",", ":")))
        p.stdin.close()
        for _ in range(100):
            for path in (self.run_dir / "ask").glob("*"):
                if path not in existing and not path.name.endswith(".tmp") and path.is_file():
                    return p, path, self.run_dir / "answer" / path.name
            time.sleep(.03)
        self.fail("No pending request")

    def finish(self, p):
        if p.poll() is None:
            p.terminate()
        p.wait(timeout=4)
        p.stdout.close()

    def test_offline_codex(self):
        p, ask, answer = self.request("codex")
        # No phone when asked. Simulate an old lease and a reconnect after a night.
        old = time.time() - 12 * 3600
        os.utime(ask, (old, old))
        (self.run_dir / "lease").write_text(str(int(old)))
        time.sleep(2.3)
        self.assertTrue(ask.exists())
        watch = subprocess.Popen(["sh", SCRIPT, "watch", "codex"], env=self.env, stdout=subprocess.PIPE, text=True)
        self.addCleanup(self.finish, watch)
        snapshot = list(iter(watch.stdout.readline, ".\n"))
        self.assertIn(ask.name, "".join(snapshot))
        answer.write_text("decision")
        self.assertEqual(p.wait(timeout=4), 0)
        self.assertEqual(p.stdout.read(), "decision")
        self.assertFalse(ask.exists())
        self.assertFalse(answer.exists())

    def test_killed_hook_is_not_offered(self):
        p, ask, answer = self.request("codex")
        p.kill()
        p.wait(timeout=4)
        watch = subprocess.Popen(["sh", SCRIPT, "watch", "codex"], env=self.env, stdout=subprocess.PIPE, text=True)
        self.addCleanup(self.finish, watch)
        snapshot = list(iter(watch.stdout.readline, ".\n"))
        self.assertNotIn(ask.name, "".join(snapshot))
        self.assertFalse(ask.exists())

    def test_terminal_already_answered(self):
        log = self.home / "record"
        log.write_text('{"id":"a","name":"Bash","input":{"command":"pwd"}}\n')
        p, ask, answer = self.request(extra={"transcript_path": str(log)})
        with log.open("a") as f:
            f.write('{"tool_use_id":"a"}\n')
        answer.write_text("late decision")
        self.assertEqual(p.wait(timeout=4), 0)
        self.assertEqual(p.stdout.read(), "")
        self.assertFalse(ask.exists())

    def test_parallel_requests_keep_separate_decisions(self):
        first, _, first_answer = self.request(extra={"tool_use_id": "first"})
        second, second_ask, second_answer = self.request(extra={"tool_use_id": "second"})
        first_answer.write_text("deny")
        self.assertEqual(first.wait(timeout=4), 0)
        self.assertEqual(first.stdout.read(), "deny")
        time.sleep(2.2)
        self.assertIsNone(second.poll())
        self.assertTrue(second_ask.exists())
        second_answer.write_text("allow once")
        self.assertEqual(second.wait(timeout=4), 0)
        self.assertEqual(second.stdout.read(), "allow once")

    def test_stop_cancels(self):
        p, ask, answer = self.request()
        subprocess.run(["sh", SCRIPT, "hook", "claude", "Stop"], env=self.env, input=b"{}", check=True)
        self.assertEqual(p.wait(timeout=4), 0)
        self.assertFalse(ask.exists())
        self.assertEqual(p.stdout.read(), "")

    def test_terminal_handoff(self):
        p, ask, answer = self.request("codex")
        answer.touch()
        self.assertEqual(p.wait(timeout=4), 0)
        self.assertEqual(p.stdout.read(), "")
        self.assertFalse(ask.exists())


if __name__ == "__main__":
    unittest.main()
