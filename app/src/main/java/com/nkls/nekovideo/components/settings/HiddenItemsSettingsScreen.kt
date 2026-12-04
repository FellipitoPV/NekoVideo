package com.nkls.nekovideo.components.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.helpers.FolderLockManager
import com.nkls.nekovideo.components.helpers.FolderVisibilityPolicy
import com.nkls.nekovideo.components.helpers.HiddenItemsStore
import com.nkls.nekovideo.components.helpers.LockedFolderManifest
import com.nkls.nekovideo.components.helpers.LockedPlaybackSession
import com.nkls.nekovideo.components.helpers.SortRowMessageCenter
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class HiddenItem(val path: String, val name: String)

@Composable
internal fun HiddenItemsSettingsScreen(showPrivateFolders: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val visibility by remember(context) { HiddenItemsStore.observe(context) }.collectAsState()
    val paths = visibility.hiddenPaths
    val password = LockedPlaybackSession.sessionPassword.takeIf { showPrivateFolders }
    val entries by key(password) {
        produceState<List<HiddenItem>?>(null, paths, context) {
            value = withContext(Dispatchers.IO) {
                val policy = FolderVisibilityPolicy(context, password != null)
                val manifests = mutableMapOf<String, LockedFolderManifest?>()
                paths.mapNotNull { path ->
                    val file = File(path)
                    val directory = file.parentFile ?: return@mapNotNull null
                    if (password == null && (policy.isPrivate(file) ||
                            (policy.settings.requireAuthentication && policy.isPlainNomedia(file)))) return@mapNotNull null
                    val manifest = if (password != null && FolderLockManager.isLocked(directory.path)) {
                        manifests.getOrPut(directory.path) { FolderLockManager.readManifestForLocalEdit(directory.path, password) }
                    } else null
                    val name = manifest?.files?.firstOrNull { it.obfuscatedName == file.name }?.originalName
                        ?: manifest?.subfolders?.firstOrNull { it.obfuscatedName == file.name }?.originalName
                        ?: password?.let { FolderLockManager.getRegistryEntry(context, path)?.originalFolderName }
                        ?: file.name
                    HiddenItem(path, name)
                }.sortedBy { it.name.lowercase() }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val visibleEntries = entries.orEmpty().filter { it.path in paths }
        if (entries != null && visibleEntries.isEmpty()) {
            item { Text(stringResource(R.string.hidden_items_empty), style = MaterialTheme.typography.bodyMedium) }
        }
        items(visibleEntries, key = { it.path }) { entry ->
            Row(modifier = Modifier.fillMaxWidth().testTag("hidden-item:${entry.path}"),
                verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(entry.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(entry.path, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                TextButton(onClick = {
                    scope.launch {
                        if (!withContext(Dispatchers.IO) { HiddenItemsStore.restore(context, entry.path) }) {
                            SortRowMessageCenter.showError(context.getString(R.string.hidden_items_save_error))
                        }
                    }
                }) { Text(stringResource(R.string.hidden_items_restore)) }
            }
        }
    }
}
