"""Localhost stand-in for Tailscale SSH, for TailscaleLoginTest. Requires asyncssh.

It lets users in without a secret, as Tailscale does. It says nothing about a real tailnet.
"""
import asyncio
import asyncssh as ssh

LINK = "# Tailscale SSH requires an additional check.\n# To authenticate, visit: https://login.tailscale.com/a/test123\n"


class Login(ssh.SSHServer):
    def connection_made(self, conn):
        self.conn = conn

    async def begin_auth(self, username):
        if username == "denied":
            return True
        if username in ("check", "hold"):
            self.conn.send_auth_banner(LINK)
            await asyncio.sleep(18 if username == "check" else 120)
        return False

    def public_key_auth_supported(self):
        return True


def run(proc):
    proc.stdout.write("ok")
    proc.exit(0)


async def main():
    key = ssh.generate_private_key("ssh-ed25519")
    async with await ssh.listen("127.0.0.1", 39473, server_factory=Login, server_host_keys=[key],
                                process_factory=run, login_timeout=0):
        print("ready", flush=True)
        await asyncio.sleep(3600)


if __name__ == "__main__":
    asyncio.run(main())
