@file:OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)

package com.nkls.nekovideo.components

import androidx.compose.animation.ExperimentalAnimationApi

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.util.LruCache
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.nkls.nekovideo.components.helpers.ContinueWatchingEntry
import com.nkls.nekovideo.components.helpers.ContinueWatchingStore
import com.nkls.nekovideo.components.helpers.FolderVisibilityPolicy
import com.nkls.nekovideo.components.helpers.HiddenItemsStore
import com.nkls.nekovideo.components.helpers.hides
import com.nkls.nekovideo.components.helpers.NomediaVisibilitySettings
import com.nkls.nekovideo.components.helpers.SHOW_NOMEDIA_FOLDERS_KEY
import com.nkls.nekovideo.components.helpers.NOMEDIA_REQUIRE_AUTH_KEY
import com.nkls.nekovideo.components.helpers.FilesManager
import com.nkls.nekovideo.components.helpers.FolderLockManager
import com.nkls.nekovideo.components.helpers.PortablePrivateFolders
import com.nkls.nekovideo.components.helpers.PortableVideoStore
import com.nkls.nekovideo.components.helpers.LockedPlaybackSession
import com.nkls.nekovideo.components.helpers.VideoProgressEntry
import com.nkls.nekovideo.components.helpers.VideoProgressStore
import com.nkls.nekovideo.components.helpers.PinnedFoldersStore
import com.nkls.nekovideo.components.helpers.formatStoredVideoDuration
import com.nkls.nekovideo.components.helpers.formatVideoTime
import com.nkls.nekovideo.components.helpers.supportedVideoExtensions
import com.nkls.nekovideo.components.helpers.VideoTagStore
import com.nkls.nekovideo.components.helpers.VideoTagCountCache
import com.nkls.nekovideo.components.helpers.PrivateFolderSummaryCache
import com.nkls.nekovideo.components.helpers.LocalFolderUpdates
import com.nkls.nekovideo.components.helpers.readFolderChildren
import com.nkls.nekovideo.components.helpers.sortedByName
import com.nkls.nekovideo.components.settings.SHOW_ALL_FOLDERS_KEY
import com.nkls.nekovideo.services.FolderVideoScanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import kotlin.random.Random
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import com.nkls.nekovideo.R
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nkls.nekovideo.services.FolderInfo
import com.nkls.nekovideo.components.helpers.DLNACastManager
import com.nkls.nekovideo.components.player.MediaControllerManager

enum class SortType { NAME_ASC, NAME_DESC, DATE_NEWEST, DATE_OLDEST, SIZE_LARGEST, SIZE_SMALLEST }

private const val SORT_TYPE_PREFERENCE_KEY = "folder_sort_type"

@Composable
fun PermissionRequestScreen() {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.FolderOpen,
            contentDescription = null,
            modifier = Modifier.size(80.dp),
            tint = MaterialTheme.colorScheme.primary
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = stringResource(R.string.permission_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.permission_description),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = MaterialTheme.typography.bodyMedium.lineHeight
        )

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text(
                text = stringResource(R.string.permission_button),
                style = MaterialTheme.typography.labelLarge
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.permission_instructions),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

fun hasManageExternalStoragePermission(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        // Para versões anteriores ao Android 11, não precisa dessa permissão específica
        true
    }
}

// SIMPLIFICADO - Data class do item
@Immutable
data class MediaItem(
    val path: String,
    val uri: Uri?,
    val isFolder: Boolean,
    val name: String = File(path).name,
    val displayName: String = if (File(path).name.startsWith(".")) File(path).name.drop(1) else File(path).name,
    val lastModified: Long = 0L,
    val sizeInBytes: Long = 0L,
    val videoCount: Int = 0,
    val subfolderCount: Int = 0,
    val isInsidePrivateFolder: Boolean = false,
    val durationHint: String? = null,
    val isPinned: Boolean = false,
    val showPinnedPathHint: Boolean = false,
    val isStorageRoot: Boolean = false
)

// SIMPLIFICADO - Cache e constantes
private val colorCache = LruCache<String, Color>(500)

private val defaultAndroidFolders = setOf("DCIM", "Download", "Downloads", "Movies")
private val internalFolderNames = setOf(".nekovideo", ".neko_thumbs")

// SIMPLIFICADO - Gerador de cores
private fun getRandomColor(path: String): Color {
    return colorCache.get(path) ?: run {
        val colors = listOf(
            Color(0xFF1B1D2E), Color(0xFF1E1B2E), Color(0xFF2E1B1E),
            Color(0xFF2E1B1B), Color(0xFF1B2E1B), Color(0xFF1B252E)
        )
        val color = colors[Random(path.hashCode()).nextInt(colors.size)]
        colorCache.put(path, color)
        color
    }
}

// SIMPLIFICADO - Função principal de carregamento
internal fun loadFolderContent(
    context: Context,
    folderPath: String,
    sortType: SortType,
    isSecureMode: Boolean,
    isRootLevel: Boolean,
    showPrivateFolders: Boolean,
    privateFolderSummaries: PrivateFolderSummaryCache = PrivateFolderSummaryCache(),
    onPrivateFolderUnavailable: () -> Unit = {},
    reuseLoadedContent: Boolean = false,
    showAllFolders: Boolean = false,
    nomediaSettings: NomediaVisibilitySettings = NomediaVisibilitySettings.read(context)
): List<MediaItem> {
    val policy = FolderVisibilityPolicy(context, showPrivateFolders, nomediaSettings)
    val folder = File(folderPath)
    if (!policy.canAccess(folder)) return emptyList()
    val plainNomedia = policy.isPlainNomedia(folder)
    val credential = LockedPlaybackSession.credentialVersion
    val revision = LocalFolderUpdates.revision(folderPath)
    val includeAllFolders = showAllFolders && (!isSecureMode || plainNomedia)
    val previous = if (reuseLoadedContent) {
        FolderContentCache.find(folderPath, showPrivateFolders, isSecureMode, includeAllFolders, nomediaSettings, policy.overrides)
    } else null
    val localEdit = previous != null && revision > previous.localRevision
    if (previous != null && !localEdit && previous.stamp == FolderContentCache.stamp(folderPath)) {
        return applySorting(previous.items, sortType)
    }
    val unchangedItems = if (localEdit) previous?.items else null
    val changedFolders = if (localEdit) LocalFolderUpdates.changedSince(checkNotNull(previous).localRevision) else emptySet()
    val restored = if (localEdit) emptyList() else PortablePrivateFolders.restoreExternalArrivals(context, folderPath)
    if (FolderLockManager.isLocked(folderPath) && !showPrivateFolders) return emptyList()
    val items = if ((isSecureMode && !plainNomedia && restored.isEmpty()) || FolderLockManager.isLocked(folderPath)) {
        loadSecureContent(context, folderPath, sortType, privateFolderSummaries, onPrivateFolderUnavailable, unchangedItems, changedFolders)
    } else {
        loadNormalContentFromCache(context, folderPath, sortType, isRootLevel, showPrivateFolders,
            includeAllFolders, policy, restored.isNotEmpty(), unchangedItems, changedFolders)
    }.filterNot { policy.hiddenPaths.hides(it.path) }
    FolderContentCache.save(folderPath, items, showPrivateFolders, isSecureMode, credential, revision,
        includeAllFolders, nomediaSettings, policy.overrides)
    return items
}

// SIMPLIFICADO - Carregamento secure
private fun loadSecureContent(
    context: Context,
    folderPath: String,
    sortType: SortType,
    summaries: PrivateFolderSummaryCache,
    onPrivateFolderUnavailable: () -> Unit,
    previousItems: List<MediaItem>? = null,
    changedFolders: Set<String> = emptySet()
): List<MediaItem> {
    val folder = File(folderPath)
    if (!folder.exists() || !folder.isDirectory) return emptyList()

    // Refresh after external moves/renames; reading never rewrites an existing index.
    if (FolderLockManager.isLocked(folderPath)) {
        val password = LockedPlaybackSession.sessionPassword
        val credentialVersion = LockedPlaybackSession.credentialVersion
        if (password != null) {
            val refreshed = if (previousItems != null) FolderLockManager.readManifestForLocalEdit(folderPath, password)
                else FolderLockManager.readManifest(folderPath, password)
            val salt = FolderLockManager.getSalt(folderPath)
            if (LockedPlaybackSession.sessionPassword != password ||
                LockedPlaybackSession.credentialVersion != credentialVersion) return emptyList()
            if (refreshed != null && salt != null) {
                val key = FolderLockManager.deriveXorKey(password, salt)
                try {
                    if (LockedPlaybackSession.sessionPassword != password ||
                        LockedPlaybackSession.credentialVersion != credentialVersion) return emptyList()
                    LockedPlaybackSession.start(key, refreshed, folderPath, password)
                } finally { key.fill(0) }
                val registered = FolderLockManager.getRegistryEntry(context, folderPath)
                if (registered == null || registered.fileCount != refreshed.files.size ||
                    registered.originalFolderName != refreshed.originalFolderName) {
                    FolderLockManager.noteUnlockedFolder(context, folderPath, refreshed)
                }
            } else {
                LockedPlaybackSession.removeSession(folderPath)
                onPrivateFolderUnavailable()
            }
        }
        if (!LockedPlaybackSession.hasSessionForFolder(folderPath)) return emptyList()
    }

    // Check if this is a locked folder with an active session
    if (FolderLockManager.isLocked(folderPath) && LockedPlaybackSession.isActive &&
        LockedPlaybackSession.hasSessionForFolder(folderPath)) {
        val manifest = LockedPlaybackSession.getManifestForFolder(folderPath) ?: return emptyList()
        val items = mutableListOf<MediaItem>()
        val previous = previousItems.orEmpty().associateBy { it.path }
        val directoryEntries = folder.listFiles().orEmpty()
        val namesOnDisk = directoryEntries.mapTo(HashSet()) { it.name }

        // Add videos from manifest
        items.addAll(manifest.files.filter { it.obfuscatedName in namesOnDisk }.map { entry ->
            val obfuscatedFile = File(folder, entry.obfuscatedName)
            val cached = previous[obfuscatedFile.path]
            MediaItem(
                path = obfuscatedFile.absolutePath,
                uri = null,
                isFolder = false,
                name = entry.originalName,
                displayName = entry.originalName,
                lastModified = cached?.takeIf { it.displayName == entry.originalName }?.lastModified ?: obfuscatedFile.lastModified(),
                sizeInBytes = entry.originalSize,
                durationHint = entry.duration?.let(::formatStoredVideoDuration)
            )
        })

        // External plaintext arrivals stay ordinary files and receive no private playback key.
        val indexedNames = manifest.files.mapTo(HashSet()) { it.obfuscatedName }
        directoryEntries.filter {
            it.name !in indexedNames && it.extension.lowercase() in supportedVideoExtensions && it.isFile &&
                !com.nkls.nekovideo.components.helpers.PortableVideoStore.hasRecoveryRecord(it)
        }.forEach { plain ->
            items.add(MediaItem(plain.absolutePath, null, false, lastModified = plain.lastModified(), sizeInBytes = plain.length()))
        }

        // Add subdirectories using manifest subfolder entries for display names
        val knownVideoPaths = items.mapTo(HashSet()) { it.path }
        directoryEntries.forEach { file ->
            if (file.path in knownVideoPaths || file.name in internalFolderNames || !file.isDirectory) return@forEach
            val subEntry = manifest.subfolders.orEmpty().find { it.obfuscatedName != null && it.obfuscatedName == file.name }
            val displayName = subEntry?.originalName ?: file.name
            val subIsLocked = FolderLockManager.isLocked(file.absolutePath)
            val cached = previous[file.path]?.takeIf { it.isFolder && file.path !in changedFolders }
            if (cached != null) { items += cached.copy(name = displayName, displayName = displayName); return@forEach }
            val summary = summaries.read(file, subIsLocked)
            items.add(MediaItem(
                path = file.absolutePath,
                uri = null,
                isFolder = true,
                name = displayName,
                displayName = displayName,
                lastModified = file.lastModified(),
                sizeInBytes = summary.sizeInBytes,
                videoCount = summary.videoCount,
                subfolderCount = summary.subfolderCount,
                isInsidePrivateFolder = true,
                isPinned = PinnedFoldersStore.isPinned(file.absolutePath)
            ))
        }

        return applySorting(items, sortType)
    }

    val items = folder.listFiles()?.mapNotNull { file ->
        when {
            file.name in listOf(".nekovideo", ".neko_locked", ".neko_manifest.enc",
                ".neko_lock_in_progress", ".nomedia", "recovery_hint.txt", ".neko_thumbs") -> null
            file.isDirectory -> {
                    val subIsLocked = FolderLockManager.isLocked(file.absolutePath)
                    val summary = summaries.read(file, subIsLocked)
                    MediaItem(
                        path = file.absolutePath,
                        uri = null,
                        isFolder = true,
                        lastModified = file.lastModified(),
                        sizeInBytes = summary.sizeInBytes,
                        videoCount = summary.videoCount,
                        subfolderCount = summary.subfolderCount,
                        isInsidePrivateFolder = true,
                        isPinned = PinnedFoldersStore.isPinned(file.absolutePath)
                    )
                }
            file.isFile && file.extension.lowercase() in supportedVideoExtensions -> MediaItem(file.absolutePath, null, false, lastModified = file.lastModified(), sizeInBytes = file.length())
            else -> null
        }
    } ?: emptyList()

    return applySorting(items, sortType)
}

private fun hasSecureSubfolderInCache(
    folderPath: String,
    folderCache: Map<String, FolderInfo>  // ✅ Remove "FolderVideoScanner." aqui
): Boolean {
    return folderCache.values.any { folderInfo ->
        folderInfo.path.startsWith("$folderPath/") &&
                folderInfo.isSecure &&
                folderInfo.hasVideos
    }
}

private fun shouldCountVisibleSubfolder(
    child: File,
    folderCache: Map<String, FolderInfo>,
    showPrivateFolders: Boolean
): Boolean {
    if (!child.isDirectory || child.name in internalFolderNames) return false
    if (showPrivateFolders) return true

    val childInfo = folderCache[child.absolutePath]
    val isPrivate = child.name.startsWith(".") ||
        File(child, ".nomedia").exists() ||
        File(child, ".nekovideo").exists() ||
        childInfo?.isSecure == true ||
        childInfo?.isLocked == true ||
        FolderLockManager.isLocked(child.absolutePath)

    return !isPrivate
}

private fun canShowOrdinaryFolderWithoutVideos(folder: File, folderInfo: FolderInfo?): Boolean =
    folderInfo?.isSecure != true && folderInfo?.isLocked != true && !File(folder, ".secure").exists()

private fun shouldShowNormalSubfolder(
    folder: File,
    folderCache: Map<String, FolderInfo>,
    isRootLevel: Boolean,
    showPrivateFolders: Boolean,
    showAllFolders: Boolean,
    policy: FolderVisibilityPolicy,
    isLocked: Boolean = FolderLockManager.isLocked(folder.absolutePath),
    isSecure: Boolean = File(folder, ".nomedia").exists()
): Boolean {
    if (!policy.canAccess(folder) || folder.name in internalFolderNames) return false
    if (isRootLevel && folder.name == "Android") return false
    if (policy.isExplicitlyShown(folder)) return true

    val folderInfo = folderCache[folder.absolutePath]
    val hasVideos = folderInfo?.hasVideos == true
    val canShowPrivateFolders = !isRootLevel || showPrivateFolders
    return when {
        isLocked -> showPrivateFolders
        policy.isPlainNomedia(folder) && isSecure -> true
        isRootLevel && folder.name in defaultAndroidFolders -> true
        File(folder, ".nekovideo").exists() -> !folder.name.startsWith(".") || showPrivateFolders
        folder.name.startsWith(".") -> canShowPrivateFolders &&
            ((showAllFolders && showPrivateFolders) ||
                hasVideos || hasSecureSubfolderInCache(folder.absolutePath, folderCache))
        hasVideos -> true
        policy.hasVisibleNomediaDescendant(folder, folderCache) -> true
        isSecure -> canShowPrivateFolders
        !isRootLevel && showAllFolders && canShowOrdinaryFolderWithoutVideos(folder, folderInfo) -> true
        hasSecureSubfolderInCache(folder.absolutePath, folderCache) -> canShowPrivateFolders
        else -> showAllFolders && canShowOrdinaryFolderWithoutVideos(folder, folderInfo)
    }
}

internal data class OrganizableFolder(val item: MediaItem, val visible: Boolean)

internal fun folderGridColumns(width: Dp): Int = (width.value.toInt() / 130).coerceAtLeast(2)

internal fun loadOrganizableFolders(
    context: Context,
    folderPath: String,
    isRootLevel: Boolean,
    isSecureMode: Boolean,
    showPrivateFolders: Boolean
): List<OrganizableFolder> {
    val parent = File(folderPath)
    val policy = FolderVisibilityPolicy(context, showPrivateFolders)
    if (!policy.canAccess(parent) || !policy.canOrganize(parent)) return emptyList()

    val locked = FolderLockManager.isLocked(folderPath)
    val manifest = if (locked) {
        val password = LockedPlaybackSession.sessionPassword ?: return emptyList()
        FolderLockManager.readManifestForLocalEdit(folderPath, password) ?: return emptyList()
    } else null
    val originalNames = manifest?.subfolders.orEmpty().associate { it.obfuscatedName to it.originalName }
    val usesSecureListing = locked || (isSecureMode && !policy.isPlainNomedia(parent))
    val showAllFolders = context.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)
        .getBoolean(SHOW_ALL_FOLDERS_KEY, false)
    val folderCache = FolderVideoScanner.cache.value
    val loadedFolders = FolderContentCache.loadedItems(folderPath).orEmpty()
        .filter { it.isFolder }.associateBy { it.path }
    return parent.listFiles().orEmpty().asSequence()
        .filter { it.isDirectory && it.name !in internalFolderNames && !(isRootLevel && it.name == "Android") }
        .filter(policy::canOrganize)
        .map { folder ->
            val visible = if (usesSecureListing) !policy.hiddenPaths.hides(folder.path) else {
                shouldShowNormalSubfolder(folder, folderCache, isRootLevel, showPrivateFolders, showAllFolders, policy)
            }
            val item = loadedFolders[folder.path] ?: run {
                val originalName = originalNames[folder.name]
                    ?: FolderLockManager.getRegistryEntry(context, folder.path)?.originalFolderName
                MediaItem(
                    path = folder.path, uri = null, isFolder = true,
                    name = originalName ?: folder.name,
                    displayName = originalName ?: folder.name.removePrefix("."),
                    videoCount = folderCache[folder.path]?.videoCount ?: 0,
                    isInsidePrivateFolder = usesSecureListing,
                    isPinned = PinnedFoldersStore.isPinned(folder.path)
                )
            }
            OrganizableFolder(item, visible)
        }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.item.displayName })
        .toList()
}

private data class UntaggedFolderCount(val videos: Int, val subfolders: Int = 0)

private suspend fun loadVideoPathsForFolderCounts(
    context: Context,
    itemsByPath: Map<String, List<MediaItem>>,
    folderCache: Map<String, FolderInfo>,
    showPrivateFolders: Boolean,
    showAllFolders: Boolean,
    nomediaSettings: NomediaVisibilitySettings
): Map<String, Set<String>> {
    val jobContext = kotlin.coroutines.coroutineContext
    val visibleFolders = itemsByPath.values.asSequence().flatten().filter { it.isFolder }
        .map { File(it.path) }.toSet()
    if (visibleFolders.isEmpty()) return emptyMap()

    val cachedChildren = (folderCache.keys.map(::File) + visibleFolders).distinct()
        .groupBy { it.parent }
    val policy = FolderVisibilityPolicy(context, showPrivateFolders, nomediaSettings)
    val password = LockedPlaybackSession.sessionPassword?.takeIf { showPrivateFolders }
    val videoPathsByFolder = mutableMapOf<String, Set<String>>()

    fun collect(folder: File) {
        jobContext.ensureActive()
        val path = folder.path
        if (path in videoPathsByFolder || !policy.canAccess(folder) || !folder.isDirectory) return
        val info = folderCache[path]
        val locked = info?.isLocked == true || FolderLockManager.isLocked(path)
        if (locked && password == null) return
        val loadedItems = itemsByPath[path]
        val manifestPaths = if (locked && loadedItems == null) {
            val manifest = FolderLockManager.readManifestForLocalEdit(path, checkNotNull(password)) ?: return
            manifest.files.mapTo(mutableSetOf()) { File(folder, it.obfuscatedName).path }
        } else emptySet()
        val privateChildren = if (locked && loadedItems == null) readFolderChildren(folder, manifestPaths) else null
        val videoPaths = when {
            loadedItems != null -> loadedItems.asSequence().filterNot { it.isFolder }
                .map { it.path }.toSet()
            info != null && !locked -> info.videos.mapTo(mutableSetOf()) { it.path }
            else -> (privateChildren?.entries ?: folder.listFiles()?.toList().orEmpty()).asSequence().filter { file ->
                file.path !in manifestPaths && file.extension.lowercase() in supportedVideoExtensions && file.isFile &&
                    !PortableVideoStore.hasRecoveryRecord(file)
            }.map { it.path }.toCollection(manifestPaths.toMutableSet())
        }
        videoPathsByFolder[path] = videoPaths.filterNotTo(mutableSetOf(), policy.hiddenPaths::hides)

        val children = privateChildren?.subfolders ?: cachedChildren[path].orEmpty()
        children.forEach { child ->
            val canShow = if (locked) {
                child.name !in internalFolderNames
            } else {
                shouldShowNormalSubfolder(child, folderCache, isRootLevel = false,
                    showPrivateFolders, showAllFolders, policy)
            }
            if (canShow) collect(child)
        }
    }

    visibleFolders.forEach(::collect)
    return videoPathsByFolder
}

private fun countUntaggedVideosByFolder(
    videoPathsByFolder: Map<String, Set<String>>,
    videoTagCounts: Map<String, Int>
): Map<String, UntaggedFolderCount> {
    val counts = videoPathsByFolder.mapValuesTo(mutableMapOf()) { (_, videos) ->
        UntaggedFolderCount(videos.count { videoTagCounts[it] == 0 })
    }
    // Each matching branch contributes once to its immediate parent, even for deeper videos.
    counts.keys.sortedByDescending { it.length }.forEach { path ->
        val count = counts.getValue(path)
        if (count.videos == 0 && count.subfolders == 0) return@forEach
        val parent = File(path).parent ?: return@forEach
        val parentCount = counts[parent] ?: return@forEach
        counts[parent] = parentCount.copy(subfolders = parentCount.subfolders + 1)
    }
    return counts
}

private fun loadNormalContentFromCache(
    context: Context,
    folderPath: String,
    sortType: SortType,
    isRootLevel: Boolean,
    showPrivateFolders: Boolean,
    showAllFolders: Boolean,
    policy: FolderVisibilityPolicy,
    refreshFiles: Boolean = false,
    previousItems: List<MediaItem>? = null,
    changedFolders: Set<String> = emptySet()
): List<MediaItem> {
    val items = mutableListOf<MediaItem>()
    val folder = File(folderPath)
    val folderCache = FolderVideoScanner.cache.value
    val folderInfo = folderCache[folderPath]
    val previous = previousItems.orEmpty().associateBy { it.path }
    val directoryEntries = folder.listFiles().orEmpty().toList()
    val names = directoryEntries.mapTo(HashSet()) { it.name }
    val cachedVideos = if (refreshFiles) emptyList() else folderInfo?.videos.orEmpty().filter {
        File(it.path).let { file -> file.name in names &&
            (previous[it.path]?.isFolder == false || (file.isFile && !PortableVideoStore.hasRecoveryRecord(file))) }
    }
    val knownVideos = cachedVideos.mapTo(HashSet()) { it.path } + previousItems.orEmpty().filterNot { it.isFolder }.map { it.path }
    val children = com.nkls.nekovideo.components.helpers.FolderChildren(directoryEntries,
        directoryEntries.filter { it.path !in knownVideos && it.isDirectory })

    // Carregar pastas usando o cache
    children.subfolders.forEach { subfolder ->
        if (subfolder.name in internalFolderNames) return@forEach
        if (isRootLevel && subfolder.name == "Android") return@forEach
        val cachedItem = previous[subfolder.path]?.takeIf { it.isFolder && subfolder.path !in changedFolders }
        if (cachedItem != null) { items += cachedItem; return@forEach }

        val folderInfo = folderCache[subfolder.absolutePath]
        val isSecure = File(subfolder, ".nomedia").exists()
        val isFolderLocked = FolderLockManager.isLocked(subfolder.absolutePath)
        val lockedRegistryEntry = if (isFolderLocked) {
            FolderLockManager.getRegistryEntry(context, subfolder.absolutePath)
        } else {
            null
        }
        val shouldShow = shouldShowNormalSubfolder(
            subfolder, folderCache, isRootLevel, showPrivateFolders, showAllFolders, policy,
            isLocked = isFolderLocked, isSecure = isSecure
        )

        if (shouldShow) {
            val subfolderChildren by lazy(LazyThreadSafetyMode.NONE) { subfolder.listFiles() }
            // Para pastas seguras/privadas: conta direto do filesystem (cache pode estar desatualizado)
            // Para pastas normais: usa o cache do scanner (MediaStore mantém atualizado)
            val directVideoCount = when {
                isFolderLocked -> FolderLockManager.getRegistryEntry(context, subfolder.absolutePath)?.fileCount ?: 0
                isSecure -> try {
                    subfolderChildren?.count {
                        it.isFile && it.extension.lowercase() in supportedVideoExtensions
                    } ?: 0
                } catch (e: Exception) { folderInfo?.videoCount ?: 0 }
                else -> folderInfo?.videoCount ?: 0
            }
            val directSubfolderCount = when {
                isFolderLocked -> try {
                    subfolderChildren?.count { child ->
                        shouldCountVisibleSubfolder(child, folderCache, showPrivateFolders)
                    } ?: 0
                } catch (e: Exception) { 0 }
                isSecure || showAllFolders -> subfolderChildren?.count { child ->
                    child.isDirectory && shouldShowNormalSubfolder(
                        child, folderCache, isRootLevel = false, showPrivateFolders, showAllFolders, policy
                    )
                } ?: 0
                else -> folderCache.count { (cachedPath, _) ->
                    File(cachedPath).parent == subfolder.absolutePath && shouldShowNormalSubfolder(
                        File(cachedPath), folderCache, isRootLevel = false, showPrivateFolders, showAllFolders, policy
                    )
                }
            }
            val totalFolderSize = when {
                isFolderLocked -> try {
                    subfolderChildren?.filter { it.isFile && !it.name.startsWith(".") }?.sumOf { it.length() } ?: 0L
                } catch (e: Exception) { 0L }
                isSecure -> try {
                    subfolderChildren?.filter { it.isFile && it.extension.lowercase() in supportedVideoExtensions }?.sumOf { it.length() } ?: 0L
                } catch (e: Exception) { folderInfo?.videos?.sumOf { it.sizeInBytes } ?: 0L }
                else -> folderInfo?.videos?.sumOf { it.sizeInBytes } ?: 0L
            }
            items.add(
                MediaItem(
                    subfolder.absolutePath,
                    null,
                    true,
                    name = lockedRegistryEntry?.originalFolderName ?: subfolder.name,
                    displayName = lockedRegistryEntry?.originalFolderName
                        ?: if (subfolder.name.startsWith(".")) subfolder.name.drop(1) else subfolder.name,
                    lastModified = folderInfo?.lastModified ?: subfolder.lastModified(),
                    sizeInBytes = totalFolderSize,
                    videoCount = directVideoCount,
                    subfolderCount = directSubfolderCount,
                    isPinned = PinnedFoldersStore.isPinned(subfolder.absolutePath)
                )
            )
        }
    }

    // Carregar vídeos: usa cache do scanner; se vazio, lê direto do filesystem
    if (cachedVideos.isNotEmpty()) {
        cachedVideos.forEach { videoInfo ->
            items.add(
                previous[videoInfo.path] ?: MediaItem(
                    path = videoInfo.path,
                    uri = videoInfo.uri,
                    isFolder = false,
                    lastModified = videoInfo.lastModified,
                    sizeInBytes = videoInfo.sizeInBytes
                )
            )
        }
    }
    val addedVideos = items.filterNot { it.isFolder }.mapTo(HashSet()) { it.path }
    children.entries.forEach { videoFile ->
            val cached = previous[videoFile.path]?.takeIf { !it.isFolder }
            if (videoFile.path !in addedVideos && cached != null) {
                items += cached
            } else if (videoFile.path !in addedVideos && videoFile.extension.lowercase() in supportedVideoExtensions &&
                videoFile.isFile && !PortableVideoStore.hasRecoveryRecord(videoFile)) {
                items.add(
                    MediaItem(
                        path = videoFile.absolutePath,
                        uri = Uri.fromFile(videoFile),
                        isFolder = false,
                        lastModified = videoFile.lastModified(),
                        sizeInBytes = videoFile.length()
                    )
                )
            }
    }

    val sortedItems = applySorting(items, sortType)
    if (!isRootLevel) {
        return sortedItems
    }

    val storageItems = loadRemovableStorageItems(context, folderCache)
    val existingPaths = (items + storageItems).map { it.path }.toSet()
    val pinnedItems = PinnedFoldersStore.entries.value.mapNotNull { entry ->
        buildPinnedFolderItem(
            context = context,
            path = entry.path,
            folderCache = folderCache,
            existingPaths = existingPaths,
            showPrivateFolders = showPrivateFolders,
            showAllFolders = showAllFolders,
            policy = policy
        )
    }

    return pinnedItems + storageItems + sortedItems
}

private fun loadRemovableStorageItems(
    context: Context,
    folderCache: Map<String, FolderInfo>
): List<MediaItem> {
    val storageManager = context.getSystemService(StorageManager::class.java)
    return storageManager.storageVolumes.mapNotNull { volume ->
        val directory = volume.directory
        val isMounted = volume.state == Environment.MEDIA_MOUNTED ||
            volume.state == Environment.MEDIA_MOUNTED_READ_ONLY
        if (volume.isPrimary || !volume.isRemovable || !isMounted || directory == null || !directory.exists()) {
            return@mapNotNull null
        }

        val folderInfo = folderCache[directory.absolutePath]
        MediaItem(
            path = directory.absolutePath,
            uri = null,
            isFolder = true,
            name = volume.getDescription(context),
            displayName = volume.getDescription(context),
            lastModified = directory.lastModified(),
            videoCount = folderInfo?.videoCount ?: 0,
            subfolderCount = runCatching { directory.listFiles()?.count { it.isDirectory } ?: 0 }.getOrDefault(0),
            isStorageRoot = true
        )
    }.distinctBy { it.path }
}

private fun buildPinnedFolderItem(
    context: Context,
    path: String,
    folderCache: Map<String, FolderInfo>,
    existingPaths: Set<String>,
    showPrivateFolders: Boolean,
    showAllFolders: Boolean,
    policy: FolderVisibilityPolicy
): MediaItem? {
    val folder = File(path)
    if (!policy.canAccess(folder) || folder.name in internalFolderNames || !folder.isDirectory || path in existingPaths) return null

    val folderInfo = folderCache[path]
    val isSecure = File(folder, ".nomedia").exists()
    val isAppManagedFolder = File(folder, ".nekovideo").exists()
    val isLocked = FolderLockManager.isLocked(path)
    val lockedRegistryEntry = if (isLocked) FolderLockManager.getRegistryEntry(context, path) else null
    val children = runCatching { folder.listFiles() }.getOrNull().orEmpty()
    val hasVideos = folderInfo?.hasVideos ?: children.any { child ->
        child.isFile && child.extension.lowercase() in supportedVideoExtensions
    }
    val hasSecureSubfolders = hasSecureSubfolderInCache(path, folderCache)

    val shouldShow = when {
        policy.isExplicitlyShown(folder) -> true
        isLocked -> showPrivateFolders
        policy.isPlainNomedia(folder) && isSecure -> true
        isAppManagedFolder -> if (folder.name.startsWith(".")) showPrivateFolders else true
        folder.name.startsWith(".") -> showPrivateFolders && (showAllFolders || hasVideos || hasSecureSubfolders)
        hasVideos -> true
        policy.hasVisibleNomediaDescendant(folder, folderCache) -> true
        isSecure -> showPrivateFolders
        hasSecureSubfolders -> showPrivateFolders
        else -> showAllFolders && canShowOrdinaryFolderWithoutVideos(folder, folderInfo)
    }

    if (!shouldShow) return null

    val videoCount = if (isLocked) {
        lockedRegistryEntry?.fileCount ?: 0
    } else {
        folderInfo?.videoCount ?: children.count { child ->
            child.isFile && child.extension.lowercase() in supportedVideoExtensions
        }
    }
    val subfolderCount = children.count { child ->
        if (!isLocked) {
            child.isDirectory && shouldShowNormalSubfolder(
                child, folderCache, isRootLevel = false, showPrivateFolders, showAllFolders, policy
            )
        } else {
            shouldCountVisibleSubfolder(child, folderCache, showPrivateFolders)
        }
    }
    val totalFolderSize = if (isLocked) {
        0L
    } else {
        folderInfo?.videos?.sumOf { it.sizeInBytes } ?: children
            .filter { child -> child.isFile && !child.name.startsWith(".") }
            .sumOf { child -> child.length() }
    }

    return MediaItem(
        path = path,
        uri = null,
        isFolder = true,
        name = lockedRegistryEntry?.originalFolderName ?: folder.name,
        displayName = PinnedFoldersStore.resolveDisplayName(context, path),
        lastModified = folderInfo?.lastModified ?: folder.lastModified(),
        sizeInBytes = totalFolderSize,
        videoCount = videoCount,
        subfolderCount = subfolderCount,
        isInsidePrivateFolder = folder.name.startsWith("."),
        isPinned = true,
        showPinnedPathHint = true
    )
}


internal fun applySorting(items: List<MediaItem>, sortType: SortType): List<MediaItem> {
    val (folders, videos) = items.partition { it.isFolder }
    fun sortGroup(group: List<MediaItem>): List<MediaItem> = when (sortType) {
        SortType.NAME_ASC -> group.sortedByName { it.displayName }
        SortType.NAME_DESC -> group.sortedByName(descending = true) { it.displayName }
        SortType.DATE_NEWEST -> group.sortedByDescending { it.lastModified }
        SortType.DATE_OLDEST -> group.sortedBy { it.lastModified }
        SortType.SIZE_LARGEST -> group.sortedByDescending { it.sizeInBytes }
        SortType.SIZE_SMALLEST -> group.sortedBy { it.sizeInBytes }
    }

    return sortGroup(folders) + sortGroup(videos)
}

@Composable
fun SortRow(
    currentSort: SortType,
    onSortChange: (SortType) -> Unit,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    searchQuery: String = "",
    isSearchExpanded: Boolean = false,
    onSearchQueryChange: (String) -> Unit = {},
    onSearchExpandChange: (Boolean) -> Unit = {},
    showUntaggedOnly: Boolean = false,
    onUntaggedOnlyChange: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE) }

    var showTutorial by remember { mutableStateOf(!prefs.getBoolean("pull_to_refresh_tutorial_shown", false)) }
    var tutorialAlpha by remember { mutableStateOf(0f) }
    var showDropdown by remember { mutableStateOf(false) }
    var pullOffsetTarget by remember { mutableStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var isReadyToRefresh by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val refreshThreshold = with(density) { 80.dp.toPx() }
    val pullOffset by animateFloatAsState(
        targetValue = pullOffsetTarget,
        animationSpec = if (isDragging) snap() else spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "pullOffset"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (pullOffsetTarget > 0f) (pullOffsetTarget / refreshThreshold).coerceIn(0.4f, 1.1f) else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "iconScale"
    )
    val iconRotation by animateFloatAsState(
        targetValue = (pullOffsetTarget / refreshThreshold * 180f).coerceIn(0f, 180f),
        animationSpec = tween(200),
        label = "iconRotation"
    )

    val searchFocusRequester = remember { FocusRequester() }
    LaunchedEffect(isSearchExpanded) {
        if (isSearchExpanded) {
            delay(250)
            try { searchFocusRequester.requestFocus() } catch (_: Exception) { }
        }
    }

    LaunchedEffect(showTutorial) {
        if (showTutorial && tutorialAlpha == 0f) {
            for (i in 0..10) {
                tutorialAlpha = i / 10f
                delay(30)
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(isRefreshing) {
                if (!isRefreshing) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (isReadyToRefresh) {
                                onRefresh()
                                if (showTutorial) {
                                    kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.Main) {
                                        for (i in 10 downTo 0) {
                                            tutorialAlpha = i / 10f
                                            delay(20)
                                        }
                                        showTutorial = false
                                        prefs
                                            .edit()
                                            .putBoolean("pull_to_refresh_tutorial_shown", true)
                                            .apply()
                                    }
                                }
                            }
                            isDragging = false
                            pullOffsetTarget = 0f
                            isReadyToRefresh = false
                        },
                        onDragCancel = {
                            isDragging = false
                            pullOffsetTarget = 0f
                            isReadyToRefresh = false
                        },
                        onVerticalDrag = { _, dragAmount ->
                            isDragging = true
                            if (dragAmount > 0) {
                                pullOffsetTarget = (pullOffsetTarget + dragAmount * 0.5f).coerceIn(0f, refreshThreshold * 1.5f)
                                isReadyToRefresh = pullOffsetTarget >= refreshThreshold
                            } else if (dragAmount < 0 && pullOffsetTarget > 0) {
                                pullOffsetTarget = (pullOffsetTarget + dragAmount * 0.5f).coerceAtLeast(0f)
                                isReadyToRefresh = pullOffsetTarget >= refreshThreshold
                            }
                        }
                    )
                }
            }
    ) {
        @Suppress("UnusedBoxWithConstraintsScope")
        val isCompact = this.maxWidth > 600.dp

        Column {
            if (!isCompact && !isRefreshing && pullOffsetTarget == 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f))
                    )
                }
            }

            if (pullOffset > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(with(density) { pullOffset.toDp() }),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .scale(iconScale)
                            .background(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(
                                    alpha = (pullOffsetTarget / refreshThreshold).coerceIn(0f, 0.9f)
                                ),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(20.dp)
                                    .rotate(iconRotation)
                            )
                        }
                    }
                }
            }

            // Linha de sort/busca — troca de modo animada
            AnimatedContent(
                targetState = isSearchExpanded,
                transitionSpec = {
                    if (targetState) {
                        (slideInHorizontally(tween(300)) { it / 3 } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(250)) { -it / 3 } + fadeOut(tween(150)))
                    } else {
                        (slideInHorizontally(tween(300)) { -it / 3 } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(250)) { it / 3 } + fadeOut(tween(150)))
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = if (isCompact) 4.dp else 8.dp),
                label = "sortSearchToggle"
            ) { inSearch ->
                if (inSearch) {
                    // Modo busca: row vira barra de pesquisa
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(onClick = {
                            onSearchQueryChange("")
                            onSearchExpandChange(false)
                        }) {
                            Icon(
                                Icons.Default.ArrowBack,
                                contentDescription = "Fechar busca",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = onSearchQueryChange,
                                    modifier = Modifier
                                        .weight(1f)
                                        .focusRequester(searchFocusRequester),
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    decorationBox = { innerTextField ->
                                        Box {
                                            if (searchQuery.isEmpty()) {
                                                Text(
                                                    text = "Buscar...",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                )
                                            }
                                            innerTextField()
                                        }
                                    }
                                )
                                AnimatedVisibility(
                                    visible = searchQuery.isNotEmpty(),
                                    enter = fadeIn(tween(150)) + expandHorizontally(tween(150)),
                                    exit = fadeOut(tween(150)) + shrinkHorizontally(tween(150))
                                ) {
                                    IconButton(
                                        onClick = { onSearchQueryChange("") },
                                        modifier = Modifier.size(20.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Clear,
                                            contentDescription = "Limpar",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Modo normal: ordenação e filtro no menu, busca ao lado
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box {
                            Surface(
                                onClick = { showDropdown = true },
                                shape = RoundedCornerShape(50),
                                color = if (showUntaggedOnly) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                            ) {
                                val chipContentColor = if (showUntaggedOnly) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSecondaryContainer
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Sort,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = chipContentColor
                                    )
                                    Text(
                                        text = when (currentSort) {
                                            SortType.NAME_ASC -> stringResource(R.string.sort_name_asc)
                                            SortType.NAME_DESC -> stringResource(R.string.sort_name_desc)
                                            SortType.DATE_NEWEST -> stringResource(R.string.sort_date_newest)
                                            SortType.DATE_OLDEST -> stringResource(R.string.sort_date_oldest)
                                            SortType.SIZE_LARGEST -> stringResource(R.string.sort_size_largest)
                                            SortType.SIZE_SMALLEST -> stringResource(R.string.sort_size_smallest)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = chipContentColor
                                    )
                                    if (showUntaggedOnly) {
                                        Icon(
                                            Icons.Default.FilterAlt,
                                            contentDescription = stringResource(R.string.filter_no_tags),
                                            modifier = Modifier.size(16.dp),
                                            tint = chipContentColor
                                        )
                                    }
                                    Icon(
                                        Icons.Default.ArrowDropDown,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = chipContentColor
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showDropdown,
                                onDismissRequest = { showDropdown = false }
                            ) {
                                SortType.values().forEach { sort ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                when (sort) {
                                                    SortType.NAME_ASC -> stringResource(R.string.sort_name_asc)
                                                    SortType.NAME_DESC -> stringResource(R.string.sort_name_desc)
                                                    SortType.DATE_NEWEST -> stringResource(R.string.sort_date_newest)
                                                    SortType.DATE_OLDEST -> stringResource(R.string.sort_date_oldest)
                                                    SortType.SIZE_LARGEST -> stringResource(R.string.sort_size_largest)
                                                    SortType.SIZE_SMALLEST -> stringResource(R.string.sort_size_smallest)
                                                }
                                            )
                                        },
                                        onClick = {
                                            onSortChange(sort)
                                            showDropdown = false
                                        },
                                        leadingIcon = if (currentSort == sort) {
                                            { Icon(Icons.Default.Check, contentDescription = null) }
                                        } else null
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.filter_no_tags)) },
                                    onClick = {
                                        onUntaggedOnlyChange(!showUntaggedOnly)
                                        showDropdown = false
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.FilterAlt, contentDescription = null)
                                    },
                                    trailingIcon = if (showUntaggedOnly) {
                                        { Icon(Icons.Default.Check, contentDescription = null) }
                                    } else null
                                )
                            }
                        }
                        IconButton(onClick = { onSearchExpandChange(true) }) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = "Buscar",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Indicador de scan persistente — visível enquanto isRefreshing = true
            AnimatedVisibility(
                visible = isRefreshing,
                enter = expandVertically(animationSpec = tween(200)) + fadeIn(animationSpec = tween(200)),
                exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(animationSpec = tween(200))
            ) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }

        // Tutorial
        if (showTutorial && tutorialAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = with(density) { pullOffset.toDp() })
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .alpha(tutorialAlpha)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .border(
                            width = 3.dp,
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .background(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwipeDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(28.dp)
                                .offset(y = (tutorialAlpha * 8).dp)
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        Text(
                            text = stringResource(R.string.pull_to_refresh_tutorial),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}


@Composable
fun FolderScreen(
    folderPath: String,
    onFolderClick: (String, SortType, Boolean) -> Unit,
    onContinueWatchingClick: (ContinueWatchingEntry) -> Unit = {},
    selectedItems: MutableList<String>,
    onSelectionChange: (List<String>) -> Unit,
    onVisibleItemsChange: (List<String>) -> Unit = {},
    renameTrigger: Int,
    deletedVideoPath: String? = null,
    isSecureMode: Boolean = false,
    isRootLevel: Boolean = false,
    showPrivateFolders: Boolean = false,
    isPlayerOverlayVisible: Boolean = false,
    isMoveMode: Boolean = false,
    itemsToMove: List<String> = emptyList(),
    onEditVideoTags: (String) -> Unit = {},
    organizingFolders: Boolean = false,
    onCloseFolderOrganizer: () -> Unit = {}
) {
    var hasPermission by remember { mutableStateOf(hasManageExternalStoragePermission()) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = hasManageExternalStoragePermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val context = LocalContext.current
    var storageVolumesVersion by remember { mutableIntStateOf(0) }
    val coroutineScope = rememberCoroutineScope()
    val continueWatchingEntry by ContinueWatchingStore.entry.collectAsStateWithLifecycle()
    val hasActivePlayback by ContinueWatchingStore.hasActivePlayback.collectAsStateWithLifecycle()
    val pinnedFolders by PinnedFoldersStore.entries.collectAsStateWithLifecycle()
    val visibility by remember(context) { HiddenItemsStore.observe(context) }.collectAsStateWithLifecycle()
    val hiddenPaths = visibility.hiddenPaths
    val videoProgressVersion by VideoProgressStore.changeVersion.collectAsStateWithLifecycle()
    val tagChange by VideoTagStore.tagChanges.collectAsStateWithLifecycle()
    val castManager = remember { DLNACastManager.getInstance(context) }
    var hasActiveCastPlayback by remember {
        mutableStateOf(castManager.isConnected && castManager.currentTitle.isNotBlank())
    }

    DisposableEffect(context) {
        val storageManager = context.getSystemService(StorageManager::class.java)
        val callback = object : StorageManager.StorageVolumeCallback() {
            override fun onStateChanged(volume: StorageVolume) {
                storageVolumesVersion++
            }
        }
        storageManager.registerStorageVolumeCallback(context.mainExecutor, callback)
        onDispose { storageManager.unregisterStorageVolumeCallback(callback) }
    }

    fun reloadContinueWatching() {
        if (isRootLevel) {
            ContinueWatchingStore.get(context)
        }
    }

    // Cache de items por pasta para evitar flicker durante transições
    var itemsByPath by remember { mutableStateOf<Map<String, List<MediaItem>>>(emptyMap()) }
    var loadingPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var tagCountCache by remember { mutableStateOf(VideoTagCountCache()) }
    val cachedVideoPaths = remember(itemsByPath) {
        itemsByPath.values.asSequence().flatten()
            .filterNot { it.isFolder }.map { it.path }.toSet()
    }
    val displayPrefs = remember(context) { context.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE) }
    var sortType by remember(displayPrefs) {
        val savedSort = displayPrefs.getString(SORT_TYPE_PREFERENCE_KEY, null)
        mutableStateOf(SortType.entries.firstOrNull { it.name == savedSort } ?: SortType.NAME_ASC)
    }

    val scannerCache by FolderVideoScanner.cache.collectAsState()
    val localVersion by LocalFolderUpdates.version.collectAsState()
    val folderContentRevision = remember(folderPath, localVersion) { LocalFolderUpdates.revision(folderPath) }
    val fullScanVersion by FolderVideoScanner.fullScanVersion.collectAsState()
    val rootRefreshVersion by FolderVideoScanner.rootRefreshVersion.collectAsState()
    val isScanning by FolderVideoScanner.isScanning.collectAsState()
    var thumbnailSize by remember(context) { mutableIntStateOf(OptimizedThumbnailManager.getCurrentThumbnailSize(context)) }
    var showDurations by remember { mutableStateOf(displayPrefs.getBoolean("show_durations", true)) }
    var showFileSizes by remember { mutableStateOf(displayPrefs.getBoolean("show_file_sizes", false)) }
    var showAllFolders by remember(displayPrefs) { mutableStateOf(displayPrefs.getBoolean(SHOW_ALL_FOLDERS_KEY, false)) }
    var nomediaSettings by remember(displayPrefs) { mutableStateOf(NomediaVisibilitySettings.read(context)) }

    DisposableEffect(displayPrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                SORT_TYPE_PREFERENCE_KEY -> {
                    val savedSort = displayPrefs.getString(key, null)
                    sortType = SortType.entries.firstOrNull { it.name == savedSort } ?: SortType.NAME_ASC
                }
                ThumbnailQuality.KEY -> thumbnailSize = OptimizedThumbnailManager.getCurrentThumbnailSize(context)
                "show_durations" -> showDurations = displayPrefs.getBoolean(key, true)
                "show_file_sizes" -> showFileSizes = displayPrefs.getBoolean(key, false)
                SHOW_ALL_FOLDERS_KEY -> showAllFolders = displayPrefs.getBoolean(key, false)
                SHOW_NOMEDIA_FOLDERS_KEY, NOMEDIA_REQUIRE_AUTH_KEY -> nomediaSettings = NomediaVisibilitySettings.read(context)
            }
        }
        displayPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { displayPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val visibleContinueWatchingEntry = remember(continueWatchingEntry, nomediaSettings, showPrivateFolders, visibility) {
        continueWatchingEntry?.takeIf {
            !hiddenPaths.hides(it.videoPath.removePrefix("locked://").removePrefix("file://")) &&
                FolderVisibilityPolicy(context, showPrivateFolders, nomediaSettings, visibility).canAccess(File(it.folderPath))
        }
    }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var showUntaggedOnly by rememberSaveable { mutableStateOf(false) }
    var previousShowPrivateFolders by remember { mutableStateOf(showPrivateFolders) }
    var pendingPrivateFolderReveal by remember(folderPath) { mutableStateOf(false) }
    var visiblePathsBeforePrivateReveal by remember(folderPath) { mutableStateOf<Set<String>>(emptySet()) }
    var privateFolderRevealPaths by remember(folderPath) { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(showPrivateFolders, folderPath) {
        if (showPrivateFolders && !previousShowPrivateFolders) {
            visiblePathsBeforePrivateReveal = itemsByPath[folderPath]
                ?.map { it.path }
                ?.toSet()
                .orEmpty()
            pendingPrivateFolderReveal = true
        } else if (!showPrivateFolders) {
            pendingPrivateFolderReveal = false
            visiblePathsBeforePrivateReveal = emptySet()
            privateFolderRevealPaths = emptySet()
        }

        previousShowPrivateFolders = showPrivateFolders
    }

    val privateFolderSummaries = remember { PrivateFolderSummaryCache() }
    DisposableEffect(lifecycleOwner, privateFolderSummaries) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) privateFolderSummaries.clear()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Refresh manual continua global independente da pasta atual
    fun performRefresh() {
        privateFolderSummaries.clear()
        FolderVideoScanner.startScan(context, forceRefresh = true)
    }

    var silentRefreshVersion by remember { mutableIntStateOf(0) }
    suspend fun refreshCurrentFolderSilently() {
        if (!hasPermission) return
        if (isRootLevel) {
            FolderVideoScanner.reconcileRootEntry(context, File(folderPath))
        } else if (FolderVideoScanner.reconcileFolderEntry(context, folderPath)) {
            silentRefreshVersion++
        }
    }

    LaunchedEffect(lifecycleOwner, folderPath, isRootLevel, hasPermission) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (isRootLevel) {
                reloadContinueWatching()
            }
            delay(500)
            // Also cover children that received files while the parent itself did not change.
            snapshotFlow { folderPath in itemsByPath && folderPath !in loadingPaths }.first { it }
            refreshCurrentFolderSilently()

            awaitCancellation()
        }
    }

    LaunchedEffect(isRootLevel) {
        if (isRootLevel) {
            PinnedFoldersStore.pruneMissing(context)
        }
    }

    LaunchedEffect(isRootLevel, renameTrigger, scannerCache, pinnedFolders) {
        if (isRootLevel) {
            reloadContinueWatching()
        }
    }

    LaunchedEffect(isRootLevel, castManager) {
        if (!isRootLevel) return@LaunchedEffect

        while (true) {
            hasActiveCastPlayback = castManager.isConnected && castManager.currentTitle.isNotBlank()
            delay(500)
        }
    }

    val hasVisiblePlaybackSession = hasActivePlayback || hasActiveCastPlayback

    if (!hasPermission) {
        PermissionRequestScreen()
        return
    }

    if (organizingFolders) {
        OrganizeFoldersContent(folderPath, isRootLevel, isSecureMode, showPrivateFolders, onCloseFolderOrganizer)
        return
    }

    // Carrega items para a pasta atual e mantém cache das anteriores
    var loadedFolderPath by remember { mutableStateOf<String?>(null) }
    var loadedStorageVersion by remember { mutableIntStateOf(-1) }
    LaunchedEffect(folderPath, isSecureMode, showPrivateFolders, showAllFolders, nomediaSettings, visibility,
        folderContentRevision, fullScanVersion, if (isRootLevel) rootRefreshVersion else 0L,
        storageVolumesVersion, silentRefreshVersion) {
        val validateAfterDisplay = loadedFolderPath != folderPath || loadedStorageVersion != storageVolumesVersion
        // Keep the current list/empty state visible during a silent revalidation.
        if (folderPath !in itemsByPath) loadingPaths = loadingPaths + folderPath

        var privateFolderUnavailable = false
        val loadedItems = withContext(Dispatchers.IO) {
            val allItems = loadFolderContent(
                context, folderPath, SortType.NAME_ASC, isSecureMode, isRootLevel, showPrivateFolders,
                privateFolderSummaries,
                onPrivateFolderUnavailable = { privateFolderUnavailable = true },
                reuseLoadedContent = loadedFolderPath == folderPath && loadedStorageVersion == storageVolumesVersion,
                showAllFolders = showAllFolders,
                nomediaSettings = nomediaSettings
            )
            allItems
        }

        if (privateFolderUnavailable) {
            com.nkls.nekovideo.components.helpers.SortRowMessageCenter.showError(
                context.getString(com.nkls.nekovideo.R.string.invalid_password_or_corrupted))
        }

        if (pendingPrivateFolderReveal) {
            privateFolderRevealPaths = loadedItems
                .filter { item -> item.isFolder && item.path !in visiblePathsBeforePrivateReveal }
                .map { it.path }
                .toSet()
            pendingPrivateFolderReveal = false
        }

        // Atualiza o cache mantendo apenas pastas relevantes (limita memória)
        val parentPath = File(folderPath).parent ?: ""
        itemsByPath = itemsByPath
            .filterKeys { path ->
                path == folderPath ||
                path == parentPath ||
                folderPath.startsWith("$path/")
            }
            .toMutableMap()
            .apply { put(folderPath, loadedItems) }

        loadedFolderPath = folderPath
        loadedStorageVersion = storageVolumesVersion

        loadingPaths = loadingPaths - folderPath

        // Cached folders must be usable before awaiting an ongoing startup scan.
        if (validateAfterDisplay) refreshCurrentFolderSilently()
    }

    val credentialVersion = LockedPlaybackSession.credentialVersion
    val folderPreviewAccess = if (showPrivateFolders && LockedPlaybackSession.sessionPassword != null) {
        FolderPreviewAccess(FilesManager.SecureFoldersVisibility.visibilityVersion, credentialVersion)
    } else null
    var folderVideoPaths by remember(showUntaggedOnly, showPrivateFolders, nomediaSettings, credentialVersion) {
        mutableStateOf<Map<String, Set<String>>>(emptyMap())
    }
    LaunchedEffect(showUntaggedOnly, itemsByPath, scannerCache, showPrivateFolders, showAllFolders, nomediaSettings,
        visibility, credentialVersion) {
        if (!showUntaggedOnly) return@LaunchedEffect
        folderVideoPaths = withContext(Dispatchers.IO) {
            loadVideoPathsForFolderCounts(context, itemsByPath, scannerCache,
                showPrivateFolders, showAllFolders, nomediaSettings)
        }
    }

    var untaggedFolderCounts by remember(folderVideoPaths) {
        mutableStateOf<Map<String, UntaggedFolderCount>>(emptyMap())
    }
    // Tag edits update only affected counts; the folder contents stay cached.
    LaunchedEffect(cachedVideoPaths, folderVideoPaths, tagChange) {
        val currentCache = tagCountCache
        val currentFolderVideos = folderVideoPaths
        val (updatedCache, updatedFolderCounts) = withContext(Dispatchers.IO) {
            val pathsForTagCounts = if (currentFolderVideos.isEmpty()) cachedVideoPaths else buildSet {
                addAll(cachedVideoPaths)
                currentFolderVideos.values.forEach { addAll(it) }
            }
            val refreshed = currentCache.refresh(pathsForTagCounts, tagChange, 0) { paths ->
                VideoTagStore.getTagCountsForVideoPaths(context, paths)
            }
            refreshed to countUntaggedVideosByFolder(currentFolderVideos, refreshed.counts)
        }
        tagCountCache = updatedCache
        untaggedFolderCounts = updatedFolderCounts
    }

    LaunchedEffect(deletedVideoPath) {
        deletedVideoPath?.let { path ->
            // Atualiza o cache removendo o item deletado
            itemsByPath = itemsByPath.mapValues { (_, itemList) ->
                itemList.filterNot { it.path == path }
            }
            selectedItems.remove(path)
            onSelectionChange(selectedItems.toList())
        }
    }

    // Root shortcuts change independently of the directory's physical contents.
    LaunchedEffect(folderPath, pinnedFolders, showPrivateFolders, showAllFolders, nomediaSettings, visibility, folderContentRevision,
        itemsByPath[folderPath]?.map { it.path }) {
        if (!isRootLevel) return@LaunchedEffect
        val current = itemsByPath[folderPath] ?: return@LaunchedEffect
        val pinnedPaths = pinnedFolders.mapTo(HashSet()) { it.path }
        fun retain(items: List<MediaItem>) = items.filter {
            !hiddenPaths.hides(it.path) && (!it.showPinnedPathHint || it.path in pinnedPaths)
        }
        val retained = retain(current)
        val existing = retained.mapTo(HashSet()) { it.path }
        val additions = withContext(Dispatchers.IO) {
            val policy = FolderVisibilityPolicy(context, showPrivateFolders, nomediaSettings)
            pinnedFolders.filter { it.path !in existing }.mapNotNull {
                buildPinnedFolderItem(context, it.path, scannerCache, existing, showPrivateFolders, showAllFolders, policy)
            }
        }
        if (LocalFolderUpdates.revision(folderPath) != folderContentRevision) return@LaunchedEffect
        val latest = itemsByPath[folderPath] ?: return@LaunchedEffect
        val latestRetained = retain(latest)
        val latestPaths = latestRetained.mapTo(HashSet()) { it.path }
        val updated = additions.filterNot { it.path in latestPaths } + latestRetained
        if (updated != latest) itemsByPath = itemsByPath + (folderPath to updated)
    }

    // ✅ Loading inicial grande (primeira vez)
    if (scannerCache.isEmpty() && isScanning && folderPath !in itemsByPath) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(48.dp),
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.indexing_videos),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    } else {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            @Suppress("UnusedBoxWithConstraintsScope")
            val gridColumns = folderGridColumns(maxWidth)
            Log.d("FolderGrid", "maxWidth=${this.maxWidth}, gridColumns=$gridColumns")

            Column(modifier = Modifier.fillMaxSize()) {
                SortRow(
                    currentSort = sortType,
                    onSortChange = { selectedSort ->
                        sortType = selectedSort
                        displayPrefs.edit().putString(SORT_TYPE_PREFERENCE_KEY, selectedSort.name).apply()
                    },
                    isRefreshing = isScanning,
                    onRefresh = { performRefresh() },
                    searchQuery = searchQuery,
                    isSearchExpanded = isSearchExpanded,
                    onSearchQueryChange = { searchQuery = it },
                    onSearchExpandChange = { isSearchExpanded = it },
                    showUntaggedOnly = showUntaggedOnly,
                    onUntaggedOnlyChange = { showUntaggedOnly = it }
                )

                // AnimatedContent para transição suave entre pastas
                AnimatedContent(
                    targetState = folderPath,
                    transitionSpec = {
                        // Determina a direção baseada na profundidade do path
                        val isGoingDeeper = targetState.length > initialState.length

                        if (isGoingDeeper) {
                            // Navegando para subpasta: slide da direita
                            (slideInHorizontally(
                                animationSpec = tween(250),
                                initialOffsetX = { fullWidth -> fullWidth / 3 }
                            ) + fadeIn(animationSpec = tween(200))) togetherWith
                            (slideOutHorizontally(
                                animationSpec = tween(250),
                                targetOffsetX = { fullWidth -> -fullWidth / 3 }
                            ) + fadeOut(animationSpec = tween(150)))
                        } else {
                            // Voltando para pasta anterior: slide da esquerda
                            (slideInHorizontally(
                                animationSpec = tween(250),
                                initialOffsetX = { fullWidth -> -fullWidth / 3 }
                            ) + fadeIn(animationSpec = tween(200))) togetherWith
                            (slideOutHorizontally(
                                animationSpec = tween(250),
                                targetOffsetX = { fullWidth -> fullWidth / 3 }
                            ) + fadeOut(animationSpec = tween(150)))
                        }
                    },
                    label = "FolderTransition"
                ) { targetPath ->
                    val cachedItems = itemsByPath[targetPath].orEmpty()
                    val pathItems = remember(cachedItems, showUntaggedOnly, tagCountCache.counts, sortType, searchQuery, pinnedFolders, hiddenPaths) {
                        val visible = cachedItems.filter { item ->
                            !hiddenPaths.hides(item.path) &&
                                (!showUntaggedOnly || item.isFolder || tagCountCache.counts[item.path] == 0) &&
                                (searchQuery.isEmpty() || item.name.contains(searchQuery, ignoreCase = true)) &&
                                (!item.showPinnedPathHint || pinnedFolders.any { it.path == item.path })
                        }.map { item -> if (item.isFolder) item.copy(isPinned = pinnedFolders.any { it.path == item.path }) else item }
                        applySorting(visible.filter { !it.showPinnedPathHint && !it.isStorageRoot }, sortType).let { sorted ->
                            visible.filter { it.showPinnedPathHint || it.isStorageRoot } + sorted
                        }
                    }
                    val isPathLoading = targetPath in loadingPaths ||
                        (targetPath == folderPath && targetPath !in itemsByPath) ||
                        (showUntaggedOnly && cachedItems.any { !it.isFolder && it.path !in tagCountCache.counts })
                    val listState = rememberSaveable(targetPath, saver = LazyListState.Saver) {
                        LazyListState()
                    }

                    LaunchedEffect(targetPath, folderPath, pathItems) {
                        if (targetPath == folderPath) {
                            onVisibleItemsChange(pathItems.map { it.path })
                        }
                    }

                    var overlayRestoreAnchorPath by rememberSaveable(targetPath) {
                        mutableStateOf<String?>(null)
                    }
                    var overlayRestoreScrollOffset by rememberSaveable(targetPath) {
                        mutableStateOf(0)
                    }

                    LaunchedEffect(isPlayerOverlayVisible, targetPath) {
                        if (!isPlayerOverlayVisible || targetPath != folderPath || pathItems.isEmpty()) {
                            return@LaunchedEffect
                        }

                        val anchorIndex = (listState.firstVisibleItemIndex * gridColumns)
                            .coerceIn(0, pathItems.lastIndex)
                        overlayRestoreAnchorPath = pathItems[anchorIndex].path
                        overlayRestoreScrollOffset = listState.firstVisibleItemScrollOffset
                    }

                    LaunchedEffect(isPlayerOverlayVisible, targetPath, pathItems, gridColumns) {
                        if (isPlayerOverlayVisible || targetPath != folderPath) {
                            return@LaunchedEffect
                        }

                        val anchorPath = overlayRestoreAnchorPath ?: return@LaunchedEffect
                        val itemIndex = pathItems.indexOfFirst { it.path == anchorPath }
                        if (itemIndex >= 0) {
                            listState.scrollToItem(
                                index = itemIndex / gridColumns,
                                scrollOffset = overlayRestoreScrollOffset
                            )
                        }
                        overlayRestoreAnchorPath = null
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        var progressByPath by remember(targetPath) {
                            mutableStateOf<Map<String, VideoProgressEntry>>(emptyMap())
                        }

                        LaunchedEffect(targetPath, pathItems, videoProgressVersion) {
                            progressByPath = withContext(Dispatchers.IO) {
                                pathItems
                                    .asSequence()
                                    .filterNot { it.isFolder }
                                    .mapNotNull { item ->
                                        VideoProgressStore.get(context, item.path)?.let { item.path to it }
                                    }
                                    .toMap()
                            }
                        }

                        val hintPrefs = remember { context.getSharedPreferences("neko_prefs", android.content.Context.MODE_PRIVATE) }
                        var showPrivateFolderHint by remember {
                            mutableStateOf(
                                isRootLevel &&
                                !hintPrefs.getBoolean("private_folder_hint_shown", false) &&
                                FolderLockManager.getAllLockedFolders(context).isEmpty()
                            )
                        }
                        var hintAlpha by remember { mutableStateOf(0f) }

                        LaunchedEffect(showPrivateFolderHint) {
                            if (showPrivateFolderHint) {
                                delay(600)
                                for (i in 0..10) { hintAlpha = i / 10f; delay(30) }
                            }
                        }

                        val hasOverlayContent =
                            (showPrivateFolderHint && hintAlpha > 0f) ||
                            (isRootLevel && !hasVisiblePlaybackSession && visibleContinueWatchingEntry != null)

                        val shouldShowEmptyState = !isPathLoading && pathItems.isEmpty() && !hasOverlayContent

                        Box(modifier = Modifier.fillMaxSize()) {
                            when {
                                isPathLoading && pathItems.isEmpty() -> {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(32.dp),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                shouldShowEmptyState -> {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center,
                                            modifier = Modifier.padding(32.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(96.dp)
                                                    .background(
                                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                        shape = CircleShape
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.FolderOpen,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(48.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(24.dp))
                                            Text(
                                                text = stringResource(
                                                    if (showUntaggedOnly) R.string.filter_no_tags_empty
                                                    else R.string.empty_folder_title
                                                ),
                                                style = MaterialTheme.typography.headlineSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center
                                            )
                                            if (!showUntaggedOnly) {
                                                Spacer(modifier = Modifier.height(12.dp))
                                                Text(
                                                    text = stringResource(R.string.empty_folder_message),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                    }
                                }

                                else -> {
                                    LazyColumn(
                                        state = listState,
                                        contentPadding = PaddingValues(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        if (showPrivateFolderHint && hintAlpha > 0f) {
                                            item(key = "private_folder_hint") {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .alpha(hintAlpha)
                                                        .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(
                                                            imageVector = Icons.Default.Lock,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(12.dp))
                                                        Text(
                                                            text = stringResource(R.string.private_folders_hint),
                                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        IconButton(
                                                            onClick = {
                                                                coroutineScope.launch {
                                                                    for (i in 10 downTo 0) { hintAlpha = i / 10f; delay(20) }
                                                                    showPrivateFolderHint = false
                                                                    hintPrefs.edit().putBoolean("private_folder_hint_shown", true).apply()
                                                                }
                                                            },
                                                            modifier = Modifier.size(24.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Close,
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        if (isRootLevel && !hasVisiblePlaybackSession) {
                                            visibleContinueWatchingEntry?.let { entry ->
                                                item(key = "continue_watching") {
                                                    ContinueWatchingCard(
                                                        entry = entry,
                                                        thumbnailSize = thumbnailSize,
                                                        onClick = { onContinueWatchingClick(entry) }
                                                    )
                                                }
                                            }
                                        }

                                        items(pathItems.chunked(gridColumns), key = { chunk -> "${targetPath}_${chunk.joinToString { it.path }}" }) { rowItems ->
                                            MediaRow(
                                                items = rowItems,
                                                sortType = sortType,
                                                gridColumns = gridColumns,
                                                renameTrigger = renameTrigger,
                                                isPlayerOverlayVisible = isPlayerOverlayVisible,
                                                selectedItems = selectedItems,
                                                showQuickTagAction = showUntaggedOnly && !isMoveMode,
                                                showUntaggedOnly = showUntaggedOnly,
                                                untaggedFolderCounts = untaggedFolderCounts,
                                                showThumbnails = true,
                                                thumbnailSize = thumbnailSize,
                                                folderPreview = { item ->
                                                    if (item.isStorageRoot) {
                                                        emptyList()
                                                    } else {
                                                        val revision = remember(item.path, localVersion) {
                                                            LocalFolderUpdates.revision(item.path)
                                                        }
                                                        val untaggedPaths = if (showUntaggedOnly) {
                                                            folderVideoPaths[item.path].orEmpty()
                                                                .filterTo(HashSet()) { tagCountCache.counts[it] == 0 }
                                                        } else null
                                                        rememberFolderPreview(context, item.path, scannerCache[item.path],
                                                            sortType, thumbnailSize, revision, visibility, nomediaSettings,
                                                            folderPreviewAccess, untaggedPaths)
                                                    }
                                                },
                                                showDurations = showDurations,
                                                showFileSizes = showFileSizes,
                                                isSecureMode = isSecureMode,
                                                isMoveMode = isMoveMode,
                                                itemsToMove = itemsToMove,
                                                privateFolderRevealPaths = privateFolderRevealPaths,
                                                progressByPath = progressByPath,
                                                tagCountsByPath = tagCountCache.counts,
                                                onFolderClick = onFolderClick,
                                                onSelectionChange = onSelectionChange,
                                                onPrivateFolderRevealFinished = { path ->
                                                    privateFolderRevealPaths = privateFolderRevealPaths - path
                                                },
                                                onEditVideoTags = onEditVideoTags
                                            )
                                        }
                                    }
                                }
                            }

                        }
                    }
                }
            }

        }
    }

}

// SIMPLIFICADO - Row de items
@Composable
private fun MediaRow(
    items: List<MediaItem>,
    sortType: SortType,
    gridColumns: Int,
    thumbnailSize: Int,
    folderPreview: @Composable (MediaItem) -> List<Bitmap>,
    renameTrigger: Int,
    isPlayerOverlayVisible: Boolean,
    selectedItems: MutableList<String>,
    showQuickTagAction: Boolean,
    showUntaggedOnly: Boolean,
    untaggedFolderCounts: Map<String, UntaggedFolderCount>,
    showThumbnails: Boolean,
    showDurations: Boolean,
    showFileSizes: Boolean,
    isSecureMode: Boolean,
    isMoveMode: Boolean,
    itemsToMove: List<String>,
    privateFolderRevealPaths: Set<String>,
    progressByPath: Map<String, VideoProgressEntry>,
    tagCountsByPath: Map<String, Int>,
    onFolderClick: (String, SortType, Boolean) -> Unit,
    onSelectionChange: (List<String>) -> Unit,
    onPrivateFolderRevealFinished: (String) -> Unit,
    onEditVideoTags: (String) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach { item ->
            MediaCard(
                item = item,
                renameTrigger = renameTrigger,
                tagCount = tagCountsByPath[item.path] ?: 0,
                isPlayerOverlayVisible = isPlayerOverlayVisible,
                isSelected = item.path in selectedItems,
                isBeingMoved = isMoveMode && item.path in itemsToMove,
                shouldRevealAnimate = item.path in privateFolderRevealPaths,
                showQuickTagAction = showQuickTagAction,
                showUntaggedOnly = showUntaggedOnly,
                untaggedFolderCount = untaggedFolderCounts[item.path],
                showThumbnails = showThumbnails,
                thumbnailSize = thumbnailSize,
                folderPreview = if (item.isFolder) folderPreview(item) else emptyList(),
                showDurations = showDurations,
                showFileSizes = showFileSizes,
                gridColumns = gridColumns,
                isSecureMode = isSecureMode,
                progressEntry = progressByPath[item.path],
                modifier = Modifier.weight(1f),
                onTap = {
                    if (item.isStorageRoot) {
                        if (selectedItems.isEmpty()) {
                            onFolderClick(item.path, sortType, true)
                        }
                    } else if (selectedItems.isNotEmpty()) {
                        if (item.path in selectedItems) selectedItems.remove(item.path) else selectedItems.add(item.path)
                        onSelectionChange(selectedItems.toList())
                    } else {
                        onFolderClick(item.path, sortType, item.isFolder)
                    }
                },
                onLongPress = {
                    if (!item.isStorageRoot) {
                        if (item.path in selectedItems) selectedItems.remove(item.path) else selectedItems.add(item.path)
                        onSelectionChange(selectedItems.toList())
                    }
                },
                onRevealAnimationFinished = {
                    onPrivateFolderRevealFinished(item.path)
                },
                onEditVideoTags = {
                    onEditVideoTags(item.path)
                }
            )
        }
        repeat(gridColumns - items.size) { Box(modifier = Modifier.weight(1f)) }
    }
}

@Composable
private fun ContinueWatchingCard(
    entry: ContinueWatchingEntry,
    thumbnailSize: Int,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var thumbnail by remember(entry.videoPath, thumbnailSize) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(entry.videoPath, thumbnailSize) {
        thumbnail = withContext(Dispatchers.IO) {
            OptimizedThumbnailManager.getCachedThumbnail(context, entry.videoPath)
                ?: OptimizedThumbnailManager.loadThumbnailFromDiskSync(context, entry.videoPath)
                ?: OptimizedThumbnailManager.getOrGenerateThumbnailSync(context, entry.videoPath)
        }
    }
    val progressFraction = entry.durationMs.takeIf { it > 0L }?.let { durationMs ->
        (entry.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 132.dp, height = 78.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail!!.asImageBitmap(),
                        contentDescription = entry.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.PlayCircleOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp)
                    )
                }

                progressFraction?.let { fraction ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color.Black.copy(alpha = 0.45f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fraction)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(
                        R.string.playback_continue_watching_stopped_at,
                        formatVideoTime(entry.positionMs)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.folderPath,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// SIMPLIFICADO - Card do item
@Composable
private fun MediaCard(
    item: MediaItem,
    renameTrigger: Int,
    tagCount: Int,
    isPlayerOverlayVisible: Boolean,
    isSelected: Boolean,
    isBeingMoved: Boolean = false,
    shouldRevealAnimate: Boolean = false,
    showQuickTagAction: Boolean,
    showUntaggedOnly: Boolean,
    untaggedFolderCount: UntaggedFolderCount?,
    showThumbnails: Boolean,
    showDurations: Boolean,
    showFileSizes: Boolean,
    thumbnailSize: Int,
    folderPreview: List<Bitmap>,
    gridColumns: Int,
    isSecureMode: Boolean,
    progressEntry: VideoProgressEntry?,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onRevealAnimationFinished: () -> Unit = {},
    onEditVideoTags: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var thumbnail by remember(item.path, thumbnailSize) { mutableStateOf<Bitmap?>(null) }
    var duration by remember(item.path, item.durationHint) { mutableStateOf(item.durationHint) }
    var fileSize by remember(item.path) { mutableStateOf<String?>(null) }
    var isLoading by remember(item.path) { mutableStateOf(false) }
    var job by remember(item.path) { mutableStateOf<Job?>(null) }

    // ✅ NOVO: Estado para controlar tentativas de regeneração
    var retryCount by remember(item.path) { mutableStateOf(0) }
    var hasError by remember(item.path) { mutableStateOf(false) }
    val revealScale = remember(item.path, shouldRevealAnimate) {
        Animatable(if (shouldRevealAnimate) 0.9f else 1f)
    }
    val revealAlpha = remember(item.path, shouldRevealAnimate) {
        Animatable(if (shouldRevealAnimate) 0.75f else 1f)
    }

    LaunchedEffect(shouldRevealAnimate, item.path) {
        if (shouldRevealAnimate) {
            launch {
                revealAlpha.animateTo(1f, animationSpec = tween(220))
            }
            revealScale.animateTo(1.03f, animationSpec = tween(260))
            revealScale.animateTo(1f, animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            ))

            onRevealAnimationFinished()
        }
    }

    val randomColor = remember(item.path) {
        if (!item.isFolder) getRandomColor(item.path) else Color.Transparent
    }

    // ✅ FUNÇÃO PARA LIMPAR CACHE E REGENERAR
    fun regenerateThumbnail() {
        if (retryCount < 2) { // Máximo 2 tentativas
            // Limpa cache do ThumbnailManager
            OptimizedThumbnailManager.clearCacheForPath(context, item.path)

            // Limpa estado local
            thumbnail = null
            duration = item.durationHint
            fileSize = null
            hasError = false
            retryCount++

            // Força recarregamento
            isLoading = true
        } else {
            hasError = true
            isLoading = false
        }
    }

    LaunchedEffect(item.path, showThumbnails, showDurations, showFileSizes, thumbnailSize, retryCount) {
        if (!item.isFolder && (showThumbnails || showDurations || showFileSizes) && !hasError) {
            job?.cancel()
            isLoading = true

            job = coroutineScope.launch(Dispatchers.IO) {
                try {
                    delay(100)

                    // Check for saved thumbnail from locked folder
                    if (showThumbnails) {
                        // 1. Verifica RAM antes de ir ao disco
                        val cachedThumb = OptimizedThumbnailManager.getCachedThumbnail(context, item.path)
                        if (cachedThumb != null) {
                            withContext(Dispatchers.Main) { thumbnail = cachedThumb }
                            // Só retorna cedo se não precisar de duração/tamanho
                            if (!showDurations && !showFileSizes) {
                                withContext(Dispatchers.Main) { isLoading = false }
                                return@launch
                            }
                        } else {
                            // 2. Lê/gera via gerenciador central, incluindo pasta segura
                            val lockedThumb = if (isSecureMode) {
                                OptimizedThumbnailManager.loadThumbnailFromDiskSync(context, item.path)
                                    ?: OptimizedThumbnailManager.generateThumbnailSync(context, item.path)
                            } else null
                            if (lockedThumb != null) {
                                withContext(Dispatchers.Main) { thumbnail = lockedThumb }
                                if (!showDurations && !showFileSizes) {
                                    withContext(Dispatchers.Main) { isLoading = false }
                                    return@launch
                                }
                            }
                        }
                    }

                    val videoUri = if (isSecureMode) Uri.fromFile(File(item.path)) else item.uri

                    videoUri?.let { uri ->
                        OptimizedThumbnailManager.loadVideoMetadataWithDelay(
                            context = context,
                            videoUri = uri,
                            videoPath = item.path,
                            imageLoader = null,
                            delayMs = 0L,
                            onMetadataLoaded = { metadata ->
                                // ✅ VERIFICAÇÃO DUPLA: Válido E não reciclado
                                if (showThumbnails && metadata.thumbnail != null && !metadata.thumbnail.isRecycled) {
                                    thumbnail = metadata.thumbnail
                                } else if (showThumbnails && metadata.thumbnail?.isRecycled == true) {
                                    // ✅ DETECTOU BITMAP RECICLADO → REGENERAR
                                    regenerateThumbnail()
                                    return@loadVideoMetadataWithDelay
                                }

                                if (showDurations) duration = metadata.duration ?: item.durationHint
                                if (showFileSizes) fileSize = metadata.fileSize
                                isLoading = false
                            },
                            onCancelled = {
                                thumbnail = null
                                duration = item.durationHint
                                fileSize = null
                                isLoading = false
                            },
                            onStateChanged = { }
                        )
                    }
                } catch (e: CancellationException) {
                    // Cancelamento normal de coroutine (ex: scroll rápido) — não tratar como erro
                    isLoading = false
                    throw e
                } catch (e: Exception) {
                    // ✅ EM CASO DE ERRO → TENTAR REGENERAR
                    if (retryCount < 2) {
                        regenerateThumbnail()
                    } else {
                        hasError = true
                        thumbnail = null
                        duration = item.durationHint
                        fileSize = null
                        isLoading = false
                    }
                }
            }
        }
    }

    DisposableEffect(item.path) {
        onDispose {
            job?.cancel()
        }
    }

    MediaTile(
        modifier = modifier
            .aspectRatio(1f)
            .scale(revealScale.value)
            .alpha(revealAlpha.value)
            .combinedClickable(onClick = onTap, onLongClick = onLongPress)
            .border(
                width = when {
                    isSelected -> 2.dp
                    isBeingMoved -> 2.dp
                    else -> 0.dp
                },
                color = when {
                    isSelected -> MaterialTheme.colorScheme.primary
                    isBeingMoved -> MaterialTheme.colorScheme.tertiary
                    else -> Color.Transparent
                },
                shape = RoundedCornerShape(12.dp)
            )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (item.isFolder) {
                FolderContent(item, showUntaggedOnly, untaggedFolderCount, preview = folderPreview)
            } else {
                VideoContent(
                    item = item,
                    thumbnail = thumbnail,
                    duration = duration,
                    fileSize = fileSize,
                    tagCount = tagCount,
                    progressEntry = progressEntry,
                    isLoading = isLoading,
                    isSelected = isSelected,
                    isBeingMoved = isBeingMoved,
                    showQuickTagAction = showQuickTagAction,
                    showThumbnails = showThumbnails,
                    randomColor = randomColor,
                    gridColumns = gridColumns,
                    hasError = hasError,
                    retryCount = retryCount,
                    onRetry = { regenerateThumbnail() },
                    onEditVideoTags = onEditVideoTags
                )
            }

        }
    }
}

@Composable
private fun MediaTile(modifier: Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) { content() }
}

@Composable
internal fun OrganizableFolderCard(item: MediaItem, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    MediaTile(Modifier.aspectRatio(1f).toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)) {
        Box(modifier = Modifier.fillMaxSize()) {
            FolderContent(item, showUntaggedOnly = false, untaggedCount = null, contentAlpha = if (checked) 1f else 0.65f)
            Checkbox(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(24.dp)
            )
        }
    }
}

// SIMPLIFICADO - Conteúdo da pasta
@Composable
private fun FolderContent(
    item: MediaItem,
    showUntaggedOnly: Boolean,
    untaggedCount: UntaggedFolderCount?,
    contentAlpha: Float = 1f,
    preview: List<Bitmap> = emptyList()
) {
    val isSecure = item.name.startsWith(".") || item.isInsidePrivateFolder
    val isLocked = FolderLockManager.isLocked(item.path)
    val pinnedSubtitle = remember(item.path, item.showPinnedPathHint) {
        if (item.showPinnedPathHint) PinnedFoldersStore.resolveSubtitle(item.path) else null
    }
    val videoCount = if (showUntaggedOnly) untaggedCount?.videos ?: 0 else item.videoCount
    val subfolderCount = if (showUntaggedOnly) untaggedCount?.subfolders ?: 0 else item.subfolderCount

    Column(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.1f)),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (preview.isNotEmpty()) {
            FolderPreviewGrid(
                thumbnails = preview,
                isPinned = item.isPinned,
                isLocked = isLocked,
                modifier = Modifier.weight(1f).padding(5.dp).alpha(contentAlpha)
            )
        } else Box(
            modifier = Modifier.size(40.dp).weight(1f).alpha(contentAlpha),
            contentAlignment = Alignment.Center
        ) {
            if (isLocked) {
                // Locked folder: folder icon with lock badge
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(40.dp)
                )
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onError,
                    modifier = Modifier
                        .size(16.dp)
                        .align(Alignment.Center)
                        .offset(y = 3.dp)
                )
            } else {
                Icon(
                    imageVector = when {
                        item.isStorageRoot -> Icons.Default.SdStorage
                        isSecure -> Icons.Default.FolderSpecial
                        else -> Icons.Default.Folder
                    },
                    contentDescription = null,
                    tint = when {
                        item.isStorageRoot -> MaterialTheme.colorScheme.tertiary
                        item.isPinned -> MaterialTheme.colorScheme.tertiary
                        isSecure -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(40.dp)
                )
            }

            if (item.isPinned && !isLocked) {
                Icon(
                    imageVector = Icons.Default.PushPin,
                    contentDescription = stringResource(R.string.pinned_folders_title),
                    tint = MaterialTheme.colorScheme.onTertiary,
                    modifier = Modifier
                        .size(16.dp)
                        .align(Alignment.Center)
                        .offset(y = 3.dp)
                )
            }
        }

        val nekoPrivatePath = FilesManager.SecureStorage.getNekoPrivateFolderPath()
        val folderDisplayName = if (item.path == nekoPrivatePath)
            stringResource(R.string.neko_private_folder_name)
        else
            item.displayName

        Text(
            text = folderDisplayName,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp).alpha(contentAlpha)
        )

        if (item.showPinnedPathHint && pinnedSubtitle != null) {
            Text(
                text = pinnedSubtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Clip,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .basicMarquee(iterations = Int.MAX_VALUE)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
        if ((showUntaggedOnly || pinnedSubtitle == null) && (videoCount > 0 || subfolderCount > 0)) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 6.dp)
            ) {
                if (videoCount > 0) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(10.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        "$videoCount",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
                if (videoCount > 0 && subfolderCount > 0) {
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "·",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                    )
                    Spacer(Modifier.width(5.dp))
                }
                if (subfolderCount > 0) {
                    Icon(
                        Icons.Default.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(10.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        "$subfolderCount",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}

// SIMPLIFICADO - Conteúdo do vídeo
@Composable
private fun VideoContent(
    item: MediaItem,
    thumbnail: Bitmap?,
    duration: String?,
    fileSize: String?,
    tagCount: Int,
    progressEntry: VideoProgressEntry?,
    isLoading: Boolean,
    isSelected: Boolean,
    isBeingMoved: Boolean,
    showQuickTagAction: Boolean,
    showThumbnails: Boolean,
    randomColor: Color,
    gridColumns: Int,
    hasError: Boolean = false,
    retryCount: Int = 0,
    onRetry: () -> Unit = {},
    onEditVideoTags: () -> Unit = {}
) {
    val textSize = when {
        gridColumns <= 2 -> 12.sp
        gridColumns <= 3 -> 10.sp
        gridColumns <= 5 -> 8.sp
        else -> 7.sp
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            !showThumbnails -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(randomColor)
                    .alpha(when {
                        isSelected -> 0.7f
                        isBeingMoved -> 0.8f
                        else -> 1f
                    })
            )
            // ✅ VERIFICAÇÃO: Se bitmap reciclado durante renderização → tentar regenerar
            thumbnail != null && !thumbnail.isRecycled -> {
                Image(
                    bitmap = thumbnail.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(when {
                            isSelected -> 0.7f
                            isBeingMoved -> 0.8f
                            else -> 1f
                        })
                )
            }
            thumbnail != null && thumbnail.isRecycled -> {
                // ✅ BITMAP RECICLADO DETECTADO → Tentar regenerar automaticamente
                LaunchedEffect(Unit) {
                    onRetry()
                }
                // Mostra cor aleatória enquanto regenera
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(randomColor),
                    contentAlignment = Alignment.Center
                ) {
                    if (retryCount > 0) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp))
                    }
                }
            }
            isLoading -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(randomColor.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp))
            }
            // ✅ FALLBACK FINAL: Só usa cor aleatória quando realmente tem erro
            hasError -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(randomColor),
                contentAlignment = Alignment.Center
            ) {
                // Opcional: Pequeno ícone indicando erro
                Icon(
                    Icons.Default.ImageNotSupported,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(24.dp)
                )
            }
            // ✅ FALLBACK: Quando não tem thumbnails habilitado
            else -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.VideoFile,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(40.dp)
                )
            }
        }

        // Overlay para vídeo sendo movido
        if (isBeingMoved && !isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f))
            )
        }

        if (!isSelected) {
            val progressFraction = progressEntry?.let {
                if (it.durationMs > 0L) {
                    (it.positionMs.toFloat() / it.durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    null
                }
            }

            // Play button - só mostra se tem thumbnail válido
            if (thumbnail != null && !thumbnail.isRecycled && showThumbnails) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.4f))
                ) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .size(16.dp)
                            .align(Alignment.Center)
                    )
                }
            }

            // Título
            Text(
                text = item.name,
                fontSize = textSize,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = LocalTextStyle.current.copy(shadow = Shadow(Color.Black.copy(alpha = 0.5f), Offset(1f, 1f), 2f)),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.4f)).padding(6.dp, 2.dp)
            )

            progressFraction?.let { fraction ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.Black.copy(alpha = 0.45f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }

            // Duração
            duration?.let {
                Text(
                    text = it,
                    fontSize = textSize,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(4.dp)).padding(4.dp, 2.dp)
                )
            }

            // Tamanho
            Column(Modifier.align(Alignment.TopStart).padding(6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                com.nkls.nekovideo.components.layout.NekoTrimVideoBadge(path = item.path)
                fileSize?.let {
                    Text(
                        text = it,
                        fontSize = textSize,
                        color = Color.White,
                        modifier = Modifier.background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(4.dp)).padding(4.dp, 2.dp)
                    )
                }
            }

            if (tagCount > 0) {
                Text(
                    text = "#$tagCount",
                    fontSize = textSize,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 6.dp)
                        .background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }

        if (showQuickTagAction) {
            FilledIconButton(
                onClick = onEditVideoTags,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = if (isSelected) 6.dp else 24.dp)
                    .size(32.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.Black.copy(alpha = 0.65f),
                    contentColor = Color.White
                )
            ) {
                Icon(
                    imageVector = Icons.Default.LocalOffer,
                    contentDescription = "${stringResource(R.string.video_tags_edit)}: ${item.displayName}",
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        if (isBeingMoved && !isSelected) {
            Icon(
                imageVector = Icons.Default.DriveFileMove,
                contentDescription = "Sendo movido",
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .size(18.dp)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f), CircleShape)
                    .padding(2.dp)
            )
        }

        // Check de seleção
        if (isSelected) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp))
        }
    }
}

// Função auxiliar para busca recursiva (para shuffle play)
fun loadFolderContentRecursive(
    context: Context,
    folderPath: String,
    isSecureMode: Boolean,
    showPrivateFolders: Boolean = false
): List<MediaItem> {
    if (isSecureMode) {
        val allItems = mutableListOf<MediaItem>()
        loadSecureContentRecursive(folderPath, allItems)
        return allItems
    }

    // Usa o cache para busca recursiva mais eficiente
    val folderCache = FolderVideoScanner.cache.value
    val allItems = mutableListOf<MediaItem>()

    // Busca todas as pastas filhas que têm vídeos
    folderCache.values
        .filter { it.path.startsWith(folderPath) && it.hasVideos }
        .forEach { folderInfo ->
            if (folderInfo.isSecure && !showPrivateFolders) return@forEach

            // Carrega vídeos desta pasta
            val projection = arrayOf(MediaStore.Video.Media.DATA, MediaStore.Video.Media._ID)
            val selection = "${MediaStore.Video.Media.DATA} LIKE ? AND ${MediaStore.Video.Media.DATA} NOT LIKE ?"
            val selectionArgs = arrayOf("${folderInfo.path}/%", "${folderInfo.path}%/%/%")

            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                val dataColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)

                while (cursor.moveToNext()) {
                    val path = cursor.getString(dataColumn)
                    if (path.startsWith(folderInfo.path)) {
                        val uri = ContentUris.withAppendedId(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                            cursor.getLong(idColumn)
                        )
                        allItems.add(MediaItem(path, uri, false))
                    }
                }
            }
        }

    return allItems
}

private fun loadSecureContentRecursive(folderPath: String, allItems: MutableList<MediaItem>) {
    val folder = File(folderPath)
    if (!folder.exists() || !folder.isDirectory) return

    // If this folder is locked and has a session, read videos from manifest
    if (FolderLockManager.isLocked(folderPath) && LockedPlaybackSession.hasSessionForFolder(folderPath)) {
        val manifest = LockedPlaybackSession.getManifestForFolder(folderPath)
        if (manifest != null) {
            manifest.files.forEach { entry ->
                val obfuscatedFile = File(folder, entry.obfuscatedName)
                allItems.add(MediaItem(
                    path = obfuscatedFile.absolutePath,
                    uri = null,
                    isFolder = false,
                    name = entry.originalName,
                    displayName = entry.originalName,
                    durationHint = entry.duration?.let(::formatStoredVideoDuration)
                ))
            }
        }
        // Continue recursion into subdirectories
        folder.listFiles()?.forEach { file ->
            if (file.isDirectory && file.name !in listOf(".neko_thumbs")) {
                loadSecureContentRecursive(file.absolutePath, allItems)
            }
        }
        return
    }

    folder.listFiles()?.forEach { file ->
        when {
            file.name in listOf(".nekovideo") -> return@forEach
            file.isDirectory -> {
                loadSecureContentRecursive(file.absolutePath, allItems)
            }
            file.isFile && file.extension.lowercase() in supportedVideoExtensions -> {
                allItems.add(MediaItem(file.absolutePath, null, false))
            }
        }
    }
}
