package com.shelly.app.ui.library

import com.shelly.app.ui.design.*

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.data.Host
import com.shelly.app.data.KnownHost
import com.shelly.app.data.ShellRepository
import com.shelly.app.data.Snippet
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun SnippetsScreen(repo: ShellRepository, onBack: () -> Unit) {
    val snippets by repo.snippets.collectAsStateWithLifecycle()
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    val scope = rememberCoroutineScope()
    val snackbars = remember { SnackbarHostState() }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var folder by remember{mutableStateOf("")}
    var tags by remember{mutableStateOf("")}
    var favorite by remember{mutableStateOf(false)}
    var folderFilter by remember{mutableStateOf("")}
    var title by rememberSaveable { mutableStateOf("") }
    var command by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Snippet?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var newestFirst by rememberSaveable { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    val shown = remember(snippets, query, newestFirst,folderFilter) {
        val matching = snippets.filter { (folderFilter.isEmpty()||it.folder==folderFilter)&&listOf(it.title,it.command,it.folder,it.tags).any{s->s.contains(query.trim(),true)} }
        (if (newestFirst) matching.asReversed() else matching.sortedBy { it.title.lowercase() }).sortedByDescending{it.favorite}
    }
    var error by remember { mutableStateOf<String?>(null) }

    fun edit(snippet: Snippet?) {
        folder=snippet?.folder.orEmpty()
        tags=snippet?.tags.orEmpty()
        favorite=snippet?.favorite==true
        title = snippet?.title.orEmpty()
        command = snippet?.command.orEmpty()
        editing = snippet?.id ?: UUID.randomUUID().toString()
        error = null
    }

    ScreenScaffold(
        "Snippets",
        compact = true,
        navigationIcon = { WorkspaceBack(onBack) },
        actions = {
            if (snippets.isNotEmpty()) {
                ShellyIconButton({ searching = !searching; if (!searching) query = "" }) {
                    ShellIcon(if (searching) ShellIcons.Close else ShellIcons.Search,
                        if (searching) "Close search" else "Search snippets")
                }
                Box {
                    ShellyIconButton({ sortMenu = true }) { ShellIcon(ShellIcons.Sort, "Sort snippets") }
                    ShellyMenu(sortMenu, { sortMenu = false }) {
                        ShellyMenuItem({ Text("Name") }, { newestFirst = false; sortMenu = false })
                        ShellyMenuItem({ Text("Recently saved") }, { newestFirst = true; sortMenu = false })
                    }
                }
            }
        },
        floatingActionButton = { ShellFab("New snippet", ShellIcons.Add, { edit(null) }) },
        snackbarHost = { ShellySnackbarHost(snackbars) },
    ) {
        if (snippets.isEmpty()) {
            WorkspaceEmpty(Pose.Snippets, "Save your first snippet",
                "Keep a command handy so you can copy it or run it from a terminal session.",
                Modifier.align(Alignment.Center).padding(bottom = 64.dp))
        } else {
            LazyColumn(contentPadding = PaddingValues(start = PageGutter, top = DetailTopInset, end = PageGutter, bottom = LocalDockInset.current + 100.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if(snippets.any{it.folder.isNotBlank()})item{
                    com.shelly.app.ui.navigation.Actions{
                        for(f in (listOf("")+snippets.map{it.folder}).distinct()) ShellyFilter(folderFilter==f,{folderFilter=f},{Text(f.ifBlank{"All"})})
                    }
                }
                if (searching) item { ShellySearchBar(query, { query = it }, "Search snippets") }
                if (shown.isEmpty()) item {
                    WorkspaceEmpty(ShellIcons.SearchOff, "No matching snippets", "Try a different name or command.")
                }
                items(shown, key = Snippet::id) { snippet ->
                    SurfaceCard {
                        Row(
                            Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            IconTile(ShellIcons.DataObject, ShellColors.Lilac, 39.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(snippet.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (snippet.favorite || snippet.tags.isNotBlank() || snippet.folder.isNotBlank()) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (snippet.favorite) ShellIcon(ShellIcons.compact(ShellIcons.Star), "Favorite", Modifier.size(16.dp), tint = ShellColors.Amber)
                                        Text((snippet.folder + " " + snippet.tags).trim(), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                Text(snippet.command, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                                    color = ShellColors.TextLo, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            ShellyIconButton({
                                clipboard.setPrimaryClip(ClipData.newPlainText(snippet.title, snippet.command))
                                scope.launch { snackbars.showSnackbar("Command copied.") }
                            }) { ShellIcon(ShellIcons.ContentCopy, "Copy ${snippet.title}") }
                            var menu by remember { mutableStateOf(false) }
                            Box {
                                ShellyIconButton({ menu = true }) { ShellIcon(ShellIcons.MoreVert, "Options for ${snippet.title}") }
                                ShellyMenu(menu, { menu = false }) {
                                    ShellyMenuItem({ Text("Edit") }, { menu = false; edit(snippet) })
                                    ShellyMenuItem({ Text("Delete", color = ShellColors.Danger) }, { menu = false; deleting = snippet })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { id ->
        ShellyAlert(presentation = Presentation.Form,
            onDismissRequest = { if (!busy) editing = null },
            title = { Text(if (snippets.any { it.id == id }) "Edit snippet" else "New snippet") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    ShellTextField(title, { title = it.take(80) }, "Name", enabled = !busy)
                    ShellTextField(folder,{folder=it.take(60)},"Folder")
                    ShellTextField(tags,{tags=it.take(120)},"Tags")
                    Row(verticalAlignment=Alignment.CenterVertically){ShellyCheck(favorite,{favorite=it});Text("Favorite")}
                    ShellyField(command, { command = it.take(16000) }, label = { Text("Command") },
                        enabled = !busy, minLines = 2, maxLines = 6,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono))
                    error?.let { Text(it, color = ShellColors.Danger) }
                }
            },
            confirmButton = {
                ShellyTextButton({
                    busy = true
                    val snippet = Snippet(id,title.trim(),command.trimEnd(),folder.trim(),tags.trim(),favorite)
                    scope.launch {
                        try {
                            repo.saveSnippet(snippet)
                            editing = null
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = failure.message ?: "Could not save this snippet."
                        } finally {
                            busy = false
                        }
                    }
                }, enabled = !busy && title.isNotBlank() && command.isNotBlank()) { Text("Save") }
            },
            dismissButton = { ShellyTextButton({ editing = null }, enabled = !busy) { Text("Cancel") } },
        )
    }
    deleting?.let { snippet ->
        ShellyAlert(presentation = Presentation.Destructive,
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${snippet.title}?") },
            confirmButton = {
                ShellyTextButton({
                    deleting = null
                    scope.launch {
                        runCatching { repo.deleteSnippet(snippet.id) }
                            .onFailure { if (it !is CancellationException) snackbars.showSnackbar(it.message ?: "Could not delete this snippet.") }
                    }
                }) { Text("Delete", color = ShellColors.Danger) }
            },
            dismissButton = { ShellyTextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun KnownHostsScreen(repo: ShellRepository, onBack: () -> Unit) {
    val known by repo.knownHosts.collectAsStateWithLifecycle()
    var forgetting by remember { mutableStateOf<KnownHost?>(null) }
    val snackbars = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    ScreenScaffold("Known hosts", compact = true, navigationIcon = { WorkspaceBack(onBack) }, snackbarHost = { ShellySnackbarHost(snackbars) }) {
        if (known.isEmpty()) {
            WorkspaceEmpty(ShellIcons.Fingerprint, "No trusted fingerprints",
                "Fingerprints appear here after you verify a server for the first time.", Modifier.align(Alignment.Center))
        } else {
            LazyColumn(contentPadding = PaddingValues(start = PageGutter, top = DetailTopInset, end = PageGutter, bottom = LocalDockInset.current + 20.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                items(known, key = KnownHost::endpoint) { host ->
                    SurfaceCard {
                        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            IconTile(ShellIcons.Fingerprint, ShellColors.Accent, 40.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(host.endpoint, style = MaterialTheme.typography.titleMedium)
                                SelectionContainer {
                                    Text(host.fingerprint, color = ShellColors.TextLo,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono))
                                }
                            }
                            ShellyIconButton({ forgetting = host }) { ShellIcon(ShellIcons.DeleteOutline, "Forget ${host.endpoint}") }
                        }
                    }
                }
            }
        }
    }
    forgetting?.let { host ->
        ShellyAlert(presentation = Presentation.Destructive,
            onDismissRequest = { forgetting = null },
            title = { Text("Forget this fingerprint?") },
            text = { Text("Shelly will ask you to verify ${host.endpoint} again on its next connection.") },
            confirmButton = {
                ShellyTextButton({
                    forgetting = null
                    scope.launch {
                        runCatching { repo.forgetHost(host.endpoint) }
                            .onFailure { if (it !is CancellationException) snackbars.showSnackbar(it.message ?: "Could not forget this fingerprint.") }
                    }
                }) { Text("Forget", color = ShellColors.Danger) }
            },
            dismissButton = { ShellyTextButton({ forgetting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun RecentActivityScreen(hosts: List<Host>, onConnect: (String) -> Unit, onBack: () -> Unit) {
    val recent = remember(hosts) {
        hosts.filter { it.lastConnected != null }.sortedByDescending(Host::lastConnectedAt)
    }
    ScreenScaffold("Recent activity", compact = true, navigationIcon = { WorkspaceBack(onBack) }) {
        if (recent.isEmpty()) {
            WorkspaceEmpty(Pose.Recent, "No connections yet",
                "Your saved hosts will appear here after you connect.", Modifier.align(Alignment.Center))
        } else {
            LazyColumn(contentPadding = PaddingValues(start = PageGutter, top = DetailTopInset, end = PageGutter, bottom = LocalDockInset.current + 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(recent, key = Host::id) { host ->
                    WorkspaceRow(host.label, "Last connected ${host.lastConnected}", ShellIcons.History) { onConnect(host.id) }
                }
            }
        }
    }
}
