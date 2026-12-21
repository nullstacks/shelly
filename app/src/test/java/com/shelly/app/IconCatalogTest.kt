package com.shelly.app

import com.shelly.app.data.*
import com.shelly.app.ui.components.*
import org.junit.Assert.*
import org.junit.Test

class IconCatalogTest {
    @Test fun knownOperatingSystemsAndFallbacks() {
        val systems = mapOf("ubuntu" to OsType.UBUNTU, "debian" to OsType.DEBIAN,
            "rocky" to OsType.ROCKY, "kali" to OsType.KALI, "linuxmint" to OsType.MINT,
            "fedora" to OsType.FEDORA, "arch" to OsType.ARCH, "alpine" to OsType.ALPINE,
            "raspbian" to OsType.RASPI, "centos" to OsType.CENTOS, "almalinux" to OsType.ALMA,
            "rhel" to OsType.RHEL, "opensuse-leap" to OsType.SUSE)
        for ((id, expected) in systems) assertEquals(expected, OsDetector.parse("Linux\nID=\"$id\"\n"))
        assertEquals(OsType.LINUX, OsDetector.parse("Linux\nID=other"))
        assertEquals(OsType.MACOS, OsDetector.parse("Darwin"))
        assertEquals(OsType.FREEBSD, OsDetector.parse("FreeBSD"))
        assertEquals(OsType.WINDOWS, OsDetector.parse("", "SSH-2.0-OpenSSH_for_Windows_9.1"))
        assertEquals(OsType.UNKNOWN, OsDetector.parse("permission denied"))
        val host = Host("1", "demo", "host", detectedOs = OsType.DEBIAN)
        assertEquals(OsType.DEBIAN, host.displayOs)
        assertEquals(OsType.UBUNTU, host.copy(os = OsType.UBUNTU).displayOs)
    }

    @Test fun filesUseNamesBeforeExtensionsAndPermissions() {
        val cases = mapOf("archive.TAR.GZ" to FileKind.Archive, ".env.local" to FileKind.Env,
            ".gitignore" to FileKind.Git, "id_ed25519" to FileKind.PrivateKey,
            "id_ed25519.pub" to FileKind.PublicKey, "Dockerfile.dev" to FileKind.Docker,
            "compose.yaml" to FileKind.Compose, "nginx.conf" to FileKind.Nginx,
            "build.gradle.kts" to FileKind.Gradle, "app.tsx" to FileKind.React,
            "init.py" to FileKind.Python, "notes" to FileKind.Document, "journal.sqlite" to FileKind.SQLite)
        for ((name, expected) in cases) assertEquals(name, expected, FileIconResolver.resolve(RemoteFile(name, false)))
        assertEquals(FileKind.FolderSsh, FileIconResolver.resolve(RemoteFile(".ssh", true)))
        assertEquals(FileKind.Folder, FileIconResolver.resolve(RemoteFile("files.py", true)))
        assertEquals(FileKind.Executable, FileIconResolver.resolve(RemoteFile("run", false, permissions = "-rwxr-xr-x")))
        repeat(10000) { assertEquals(FileKind.Log, FileIconResolver.resolve(RemoteFile("server-$it.log", false))) }
    }
}
