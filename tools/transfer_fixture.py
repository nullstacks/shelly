"""Disposable localhost fixture for TransferFixtureTest. Requires asyncssh."""
import asyncio
import os
import pathlib
import tempfile
import asyncssh as ssh

ca = ssh.generate_private_key("ssh-ed25519")


class Login(ssh.SSHServer):
    def password_auth_supported(self):
        return True

    def validate_password(self, username, password):
        return (username, password) == ("agent", "shelly11")

    def public_key_auth_supported(self):
        return True

    def validate_ca_key(self, username, key):
        return username == "agent" and key == ca.convert_to_public()

    def connection_requested(self, host, port, *_):
        return host == "127.0.0.1" and port == 39472


async def shell(proc):
    # Only synthetic output. Never execute input on the workstation.
    if proc.command:
        proc.stdout.write("Linux\nID=alpine\n" if "uname" in proc.command else "ok")
    else:
        proc.stdout.write("Shelly QA ┌─┐ 雪 λ\r\n$ ")
        async for line in proc.stdin:
            if line.strip() == "exit":
                break
            proc.stdout.write("ok\r\n$ ")
    proc.exit(0)


class Files(ssh.SFTPServer):
    async def read(self, file_obj, offset, size):
        if os.fsdecode(file_obj.name).endswith("stall"):
            await asyncio.sleep(98)
        return super().read(file_obj, offset, size)


async def main():
    with tempfile.TemporaryDirectory() as folder:
        fixture = pathlib.Path(folder)
        root = fixture / "files"
        root.mkdir()
        (root / "stall").write_text("data")
        user = ssh.generate_private_key("ssh-ed25519")
        user.write_private_key(fixture / "user")
        cert = ca.generate_user_certificate(user, "agent", principals=["agent"])
        cert.write_certificate(fixture / "user-cert.pub")
        key = ssh.generate_private_key("ssh-ed25519")
        (fixture / "pin").write_text(key.get_fingerprint())
        async with await ssh.listen(
            "127.0.0.1", 39472, server_factory=Login, server_host_keys=[key],
            process_factory=shell, sftp_factory=lambda c: Files(c, chroot=os.fsencode(root))
        ):
            print(folder, flush=True)
            await asyncio.sleep(3600)


if __name__ == "__main__":
    asyncio.run(main())
