package com.nkls.nekovideo.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.helpers.HiddenItemsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun OrganizeFoldersContent(
    folderPath: String,
    isRootLevel: Boolean,
    isSecureMode: Boolean,
    showPrivateFolders: Boolean,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val folders by produceState<List<OrganizableFolder>?>(null, folderPath, showPrivateFolders) {
        value = withContext(Dispatchers.IO) {
            loadOrganizableFolders(context, folderPath, isRootLevel, isSecureMode, showPrivateFolders)
        }
    }
    val edits = remember { mutableStateMapOf<String, Boolean>() }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.action_organize_folders), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.organize_folders_description), style = MaterialTheme.typography.bodyMedium)
        }
        val listedFolders = folders
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(folderGridColumns(maxWidth)),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when {
                    listedFolders == null -> item(span = { GridItemSpan(maxLineSpan) }) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    listedFolders.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(stringResource(R.string.organize_folders_empty))
                    }
                    else -> items(listedFolders, key = { it.item.path }) { folder ->
                        val path = folder.item.path
                        OrganizableFolderCard(folder.item, checked = edits[path] ?: folder.visible, enabled = !saving) { visible ->
                            if (visible == folder.visible) edits.remove(path)
                            else edits[path] = visible
                        }
                    }
                }
            }
        }
        if (saveFailed) Text(stringResource(R.string.hidden_items_save_error),
            modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
        HorizontalDivider()
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClick = onClose, enabled = !saving) { Text(stringResource(R.string.cancel)) }
            Button(enabled = edits.isNotEmpty() && !saving, onClick = {
                saving = true
                val changes = edits.toMap()
                scope.launch {
                    val saved = withContext(Dispatchers.IO) { HiddenItemsStore.setFolderVisibility(context, changes) }
                    saving = false
                    saveFailed = !saved
                    if (saved) onClose()
                }
            }) { Text(stringResource(R.string.organize_folders_apply)) }
        }
    }
}
