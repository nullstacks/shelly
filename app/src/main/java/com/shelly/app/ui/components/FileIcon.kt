package com.shelly.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shelly.app.data.RemoteFile
import com.shelly.app.ui.theme.ShellColors

/** No network or content sniffing. Exact names precede suffixes and permissions. */
internal object FileIconResolver {
    fun resolve(file: RemoteFile): FileKind {
        val name = file.name.lowercase()
        if (file.isDir) return when (name) {
            ".ssh", ".gnupg" -> FileKind.FolderSsh
            ".git", ".github" -> FileKind.FolderGit
            "etc", ".config", "config" -> FileKind.FolderSettings
            "var", "log", "logs" -> FileKind.FolderLogs
            "home", "users" -> FileKind.FolderHome
            "root" -> FileKind.FolderRoot
            "downloads" -> FileKind.FolderDownloads
            "documents", "docs" -> FileKind.FolderDocuments
            "node_modules", "vendor", "lib" -> FileKind.FolderModules
            "photos", "pictures", "images" -> FileKind.FolderImages
            "music" -> FileKind.FolderMusic
            "src", "source" -> FileKind.FolderSource
            "bin", "sbin" -> FileKind.FolderBin
            "cloud", "icloud", "dropbox" -> FileKind.FolderCloud
            else -> FileKind.Folder
        }
        if (file.permissions.startsWith('l')) return FileKind.Link
        return when {
            name == ".env" || name.startsWith(".env.") -> FileKind.Env
            name == "dockerfile" || name.startsWith("dockerfile.") -> FileKind.Docker
            name in compose -> FileKind.Compose
            name == "nginx.conf" -> FileKind.Nginx
            name == "kubeconfig" || name in cluster -> FileKind.Cluster
            name in git -> FileKind.Git
            name in scripts -> FileKind.Shell
            name in keys -> FileKind.PrivateKey
            name == "authorized_keys" || name == "known_hosts" -> FileKind.PublicKey
            name == "readme" || name == "license" -> FileKind.Text
            name.endsWith(".gradle.kts") || name == "gradlew" -> FileKind.Gradle
            name.endsWith(".tar.gz") || name.endsWith(".tar.xz") -> FileKind.Archive
            else -> fileExtension(name.substringAfterLast('.', "")) ?:
                if ('x' in file.permissions) FileKind.Executable else FileKind.Document
        }
    }
    private val compose = setOf("compose.yml","compose.yaml","docker-compose.yml","docker-compose.yaml")
    private val cluster = setOf("kubernetes.yml","kubernetes.yaml","k8s.yml","k8s.yaml","deployment.yaml","deployment.yml")
    private val git = setOf(".gitignore",".gitattributes",".gitconfig",".gitmodules",".gitkeep")
    private val scripts = setOf(".bashrc",".profile",".zshrc",".bash_profile")
    private val keys = setOf("id_rsa","id_ed25519","id_ecdsa","id_dsa")
}

private fun shape(d: String): Path = PathParser().parsePathString(d).toPath()
private val paper = shape("M10 2H24L33 11V34Q33 38 29 38H10Q6 38 6 34V6Q6 2 10 2Z")
private val fold = shape("M24 2V8Q24 11 27 11H33Z")
private val folder = shape("M2 10Q2 6 6 6H15L19 10H34Q38 10 38 14V30Q38 34 34 34H6Q2 34 2 30Z")
private val face = shape("M2 16Q2 13 5 13H35Q38 13 38 16V30Q38 34 34 34H6Q2 34 2 30Z")

@Composable
internal fun FileIcon(file: RemoteFile, side: Dp = 40.dp) {
    val kind = remember(file.name, file.isDir, file.permissions) { FileIconResolver.resolve(file) }
    val dark = ShellColors.dark
    val tint = if (file.isDir) Color(0xFF065B9E) else if (dark) lerp(kind.color, Color.White, .49f) else kind.color
    val mark = kind.glyph()
    if (side < 28.dp && mark != null) {
        ShellIcon(ShellIcons.compact(mark), null, Modifier.size(side), tint)
        return
    }
    Box(Modifier.size(side).drawBehind {
        scale(size.width / 40f, pivot = Offset.Zero) {
            if (file.isDir) {
                drawPath(folder, Color(0xFF167DE2))
                drawPath(face, Color(0xFF70C7FF))
            } else {
                drawPath(paper, tint.copy(alpha = if (dark) .19f else .13f))
                drawPath(fold, tint.copy(alpha = .6f))
            }
        }
    }, contentAlignment = Alignment.Center) {
        if (mark != null) ShellIcon(mark, null, Modifier.offset(y = side * .075f).size(side * IconTokens.badgeScale), tint)
    }
}
