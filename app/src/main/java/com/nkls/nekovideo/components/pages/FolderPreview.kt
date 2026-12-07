package com.nkls.nekovideo.components

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.helpers.FilesManager.SecureFoldersVisibility
import com.nkls.nekovideo.components.helpers.FolderLockManager
import com.nkls.nekovideo.components.helpers.FolderVisibilityOverrides
import com.nkls.nekovideo.components.helpers.FolderVisibilityPolicy
import com.nkls.nekovideo.components.helpers.LockedFileEntry
import com.nkls.nekovideo.components.helpers.LockedPlaybackSession
import com.nkls.nekovideo.components.helpers.NomediaVisibilitySettings
import com.nkls.nekovideo.components.helpers.PortableVideoStore
import com.nkls.nekovideo.components.helpers.hides
import com.nkls.nekovideo.components.helpers.supportedVideoExtensions
import com.nkls.nekovideo.services.FolderInfo
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_PREVIEW_THUMBNAILS = 4

internal data class FolderPreviewAccess(val visibilityVersion: Long, val credentialVersion: Long) {
    fun isCurrent(context: Context): Boolean =
        SecureFoldersVisibility.visibilityVersion == visibilityVersion &&
            SecureFoldersVisibility.areSecureFoldersVisible(context) &&
            LockedPlaybackSession.credentialVersion == credentialVersion &&
            LockedPlaybackSession.sessionPassword != null
}

internal fun folderPreviewVideoPaths(
    path: String,
    folderInfo: FolderInfo?,
    sortType: SortType,
    policy: FolderVisibilityPolicy,
    untaggedPaths: Set<String>?,
    lockedFiles: Map<String, LockedFileEntry>? = null
): List<String> {
    val folder = File(path)
    if (!policy.canAccess(folder)) return emptyList()

    val indexedVideos = folderInfo?.videos.orEmpty()
    val candidates = if (lockedFiles == null && indexedVideos.isNotEmpty()) {
        indexedVideos.map {
            MediaItem(it.path, it.uri, isFolder = false, lastModified = it.lastModified, sizeInBytes = it.sizeInBytes)
        }
    } else {
        folder.listFiles().orEmpty().mapNotNull { file ->
            val locked = lockedFiles?.get(file.name)
            if (locked == null && file.extension.lowercase() !in supportedVideoExtensions) return@mapNotNull null
            if (!file.isFile) return@mapNotNull null
            val name = locked?.originalName ?: file.name
            MediaItem(file.path, null, isFolder = false, name = name, displayName = name.removePrefix("."),
                lastModified = file.lastModified(), sizeInBytes = locked?.originalSize ?: file.length())
        }
    }
    return applySorting(candidates, sortType).asSequence()
        .map { File(it.path) }
        .filter { file ->
            file.parent == path && !policy.hiddenPaths.hides(file.path) &&
                (untaggedPaths == null || file.path in untaggedPaths) &&
                file.isFile && (lockedFiles?.containsKey(file.name) == true || !PortableVideoStore.hasRecoveryRecord(file))
        }
        .take(MAX_PREVIEW_THUMBNAILS)
        .map(File::getPath)
        .toList()
}

private data class FolderPreviewContent(
    val paths: List<String>,
    val lockedFiles: Map<String, LockedFileEntry>?,
    val requiresPrivateAccess: Boolean
)

@Composable
internal fun rememberFolderPreview(
    context: Context,
    path: String,
    folderInfo: FolderInfo?,
    sortType: SortType,
    thumbnailSize: Int,
    revision: Long,
    visibility: FolderVisibilityOverrides,
    nomediaSettings: NomediaVisibilitySettings,
    privateAccess: FolderPreviewAccess?,
    untaggedPaths: Set<String>?
): List<Bitmap> {
    val thumbnails = remember(context, path, folderInfo, sortType, thumbnailSize, revision, visibility,
        nomediaSettings, privateAccess, untaggedPaths) {
        mutableStateOf<List<Bitmap>>(emptyList())
    }
    LaunchedEffect(thumbnails) {
        val content = withContext(Dispatchers.IO) {
            val folder = File(path)
            val authorized = privateAccess?.isCurrent(context) == true
            val policy = FolderVisibilityPolicy(context, privateVisible = authorized,
                settings = nomediaSettings.copy(requireAuthentication = true), overrides = visibility)
            val isPrivate = policy.isPrivate(folder) || policy.isPlainNomedia(folder) || folder.name.startsWith(".")
            val password = if (isPrivate && authorized) LockedPlaybackSession.sessionPassword else null
            if (!policy.canAccess(folder) || (isPrivate && password == null)) return@withContext null

            val lockedFiles = if (FolderLockManager.isLocked(path)) {
                val manifest = FolderLockManager.readManifestForLocalEdit(path, password ?: return@withContext null)
                    ?: return@withContext null
                manifest.files.associateBy { it.obfuscatedName }
            } else null
            val paths = folderPreviewVideoPaths(path, folderInfo, sortType, policy, untaggedPaths, lockedFiles)
            FolderPreviewContent(paths, lockedFiles, isPrivate)
        } ?: return@LaunchedEffect

        val legacyKey = lazy {
            val password = LockedPlaybackSession.sessionPassword ?: return@lazy null
            FolderLockManager.getSalt(path)?.let { FolderLockManager.deriveXorKey(password, it) }
        }
        fun canShow() = !content.requiresPrivateAccess || privateAccess?.isCurrent(context) == true
        val loaded = mutableListOf<Bitmap>()
        try {
            for (videoPath in content.paths) {
                if (!canShow()) return@LaunchedEffect
                val file = File(videoPath)
                val entry = content.lockedFiles?.get(file.name)
                val bitmap = if (entry == null) {
                    OptimizedThumbnailManager.loadThumbnailForFolderPreview(context, videoPath)
                } else {
                    OptimizedThumbnailManager.loadLockedThumbnailForFolderPreview(
                        file, thumbnailSize, entry, isAuthorized = ::canShow, legacyKey = { legacyKey.value }
                    )
                }
                if (bitmap != null) loaded += bitmap
            }
            if (canShow()) thumbnails.value = loaded
        } finally {
            if (legacyKey.isInitialized()) legacyKey.value?.fill(0)
        }
    }
    return thumbnails.value
}

@Composable
internal fun FolderPreviewGrid(
    thumbnails: List<Bitmap>,
    isPinned: Boolean,
    isLocked: Boolean,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(7.dp)
    val gap = 2.dp
    Box(modifier.fillMaxWidth().clip(shape)) {
        when (thumbnails.size) {
            0 -> Unit
            1 -> FolderPreviewTile(thumbnails[0], Modifier.fillMaxSize())
            2 -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                FolderPreviewTile(thumbnails[0], Modifier.weight(1f).fillMaxSize())
                FolderPreviewTile(thumbnails[1], Modifier.weight(1f).fillMaxSize())
            }
            3 -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                FolderPreviewTile(thumbnails[0], Modifier.weight(1f).fillMaxSize())
                Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    FolderPreviewTile(thumbnails[1], Modifier.weight(1f).fillMaxWidth())
                    FolderPreviewTile(thumbnails[2], Modifier.weight(1f).fillMaxWidth())
                }
            }
            else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                repeat(2) { row ->
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        FolderPreviewTile(thumbnails[row * 2], Modifier.weight(1f).fillMaxSize())
                        FolderPreviewTile(thumbnails[row * 2 + 1], Modifier.weight(1f).fillMaxSize())
                    }
                }
            }
        }
        val colors = MaterialTheme.colorScheme
        Icon(
            imageVector = when {
                isLocked -> Icons.Default.Lock
                isPinned -> Icons.Default.PushPin
                else -> Icons.Default.Folder
            },
            contentDescription = when {
                isLocked -> stringResource(R.string.locked_folder)
                isPinned -> stringResource(R.string.pinned_folders_title)
                else -> null
            },
            tint = when {
                isLocked -> colors.onError
                isPinned -> colors.onTertiary
                else -> colors.onPrimaryContainer
            },
            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(20.dp)
                .background(when {
                    isLocked -> colors.error
                    isPinned -> colors.tertiary
                    else -> colors.primaryContainer
                }, CircleShape).padding(4.dp)
        )
    }
}

@Composable
private fun FolderPreviewTile(bitmap: Bitmap, modifier: Modifier) {
    Image(bitmap.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
}
