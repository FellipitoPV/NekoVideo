package com.nkls.nekovideo.components.pages.mainscreen

import android.content.Intent
import android.content.Context
import android.os.Build
import android.os.storage.StorageManager
import android.util.Log
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nkls.nekovideo.MainActivity
import com.nkls.nekovideo.MediaPlaybackService
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.CreateFolderDialog
import com.nkls.nekovideo.components.AppBottomSheet
import com.nkls.nekovideo.components.ChooseRemovalActionDialog
import com.nkls.nekovideo.components.ConfirmRemovalActionDialog
import com.nkls.nekovideo.components.RemovalAction
import com.nkls.nekovideo.components.NewPlaylistConfirmDialog
import com.nkls.nekovideo.components.UnpinFolderConfirmationDialog
import com.nkls.nekovideo.components.PrivateFoldersGuideDialog
import com.nkls.nekovideo.components.EnableBiometricDialog
import com.nkls.nekovideo.components.PasswordDialog
import com.nkls.nekovideo.components.ProcessingDialog
import com.nkls.nekovideo.components.PrivateMigrationCoordinator
import com.nkls.nekovideo.components.ShuffleTagsDialog
import com.nkls.nekovideo.components.ShuffleProgressDialog
import com.nkls.nekovideo.components.ShuffleTagFilter
import com.nkls.nekovideo.components.VideoTagsDialog
import com.nkls.nekovideo.components.buildVideoPreviewUri
import com.nkls.nekovideo.components.helpers.BiometricHelper
import com.nkls.nekovideo.components.helpers.ShufflePlaylistBuilder
import com.nkls.nekovideo.components.helpers.ShuffleProgress
import com.nkls.nekovideo.components.LockedRenameDialog
import com.nkls.nekovideo.components.RenameDialog
import com.nkls.nekovideo.components.SortType
import com.nkls.nekovideo.components.FolderScreen
import com.nkls.nekovideo.components.InlineStatusMessage
import com.nkls.nekovideo.components.helpers.FilesManager
import com.nkls.nekovideo.components.helpers.HiddenItemsStore
import com.nkls.nekovideo.components.helpers.hides
import com.nkls.nekovideo.components.helpers.FolderLockManager
import com.nkls.nekovideo.components.helpers.LockedFolderOperations
import com.nkls.nekovideo.components.helpers.LockedPlaybackSession
import com.nkls.nekovideo.components.helpers.PinnedFoldersStore
import com.nkls.nekovideo.components.helpers.NekoTrimConnection
import com.nkls.nekovideo.components.helpers.NekoTrimVideoAccess
import com.nkls.nekovideo.components.helpers.LocalNekoTrimVideoStatuses
import com.nkls.nekovideo.components.helpers.rememberNekoTrimVideoStatuses
import com.nkls.nekovideo.components.helpers.rememberConnectedNekoTrimClients
import com.nkls.nekovideo.components.helpers.PinFolderResult
import com.nkls.nekovideo.components.helpers.PlaylistManager
import com.nkls.nekovideo.components.helpers.SortRowMessageCenter
import com.nkls.nekovideo.components.helpers.TagEntity
import com.nkls.nekovideo.components.helpers.TagScope
import com.nkls.nekovideo.components.helpers.VideoProgressStore
import com.nkls.nekovideo.components.helpers.VideoTagStore
import com.nkls.nekovideo.components.helpers.rememberFolderNavigationState
import com.nkls.nekovideo.components.layout.ActionFAB
import com.nkls.nekovideo.components.layout.ActionType
import com.nkls.nekovideo.components.layout.TopBar
import com.nkls.nekovideo.components.loadFolderContent
import com.nkls.nekovideo.components.player.MiniPlayerImproved
import com.nkls.nekovideo.components.player.VideoPlayerOverlay
import com.nkls.nekovideo.components.settings.AboutSettingsScreen
import com.nkls.nekovideo.components.settings.ChangelogNotice
import com.nkls.nekovideo.components.settings.ChangelogSettingsScreen
import com.nkls.nekovideo.components.settings.StorageSettingsScreen
import com.nkls.nekovideo.components.settings.TagsSettingsScreen
import com.nkls.nekovideo.components.settings.DisplaySettingsScreen
import com.nkls.nekovideo.components.settings.HiddenItemsSettingsScreen
import com.nkls.nekovideo.components.settings.SHOW_ALL_FOLDERS_KEY
import com.nkls.nekovideo.components.settings.InterfaceSettingsScreen
import com.nkls.nekovideo.components.settings.PlaybackSettingsScreen
import com.nkls.nekovideo.components.settings.SecuritySettingsScreen
import com.nkls.nekovideo.components.settings.SettingsScreen
import com.nkls.nekovideo.components.settings.ConnectionsSettingsScreen
import com.nkls.nekovideo.findActivity
import com.nkls.nekovideo.services.FolderVideoScanner
import com.nkls.nekovideo.components.helpers.DLNACastManager
import com.nkls.nekovideo.components.helpers.FolderNavigationState
import com.nkls.nekovideo.theme.ThemeManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private const val MAX_SHUFFLE_PLAYLIST_SIZE = 1000

@Composable
fun MainScreen(
    hostActivity: ComponentActivity,
    intent: Intent?,
    themeManager: ThemeManager,
    openPlayerRequestCount: Int = 0,
    lastAction: String? = null,
    lastTime: Long = 0,
    externalVideoReceived: Boolean = false,
    autoOpenOverlay: Boolean = false,
    openFolderPath: String? = null,
    onFolderPathConsumed: () -> Unit = {}
) {
    val navController = rememberNavController()
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route?.substringBefore("/{folderPath}")?.substringBefore("/{playlist}")

    // Estado de navegação de pastas (gerencia pilha internamente)
    val folderNavState = rememberFolderNavigationState()
    val folderPath = folderNavState.currentPath
    val context = androidx.compose.ui.platform.LocalContext.current

    // Abre a pasta dos cortes ao clicar na notificação de conclusão
    LaunchedEffect(openFolderPath) {
        if (openFolderPath != null) {
            if (!HiddenItemsStore.observe(context).value.hiddenPaths.hides(openFolderPath)) {
                folderNavState.navigateToPath(openFolderPath)
            }
            onFolderPathConsumed()  // reseta para null → próxima notificação volta a disparar
        }
    }
    val isAtRootLevel = folderNavState.isAtRoot
    val selectedItems = remember { mutableStateListOf<String>() }
    var visibleFolderItems by remember(folderPath) { mutableStateOf<List<String>>(emptyList()) }
    var showFabMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var renameTrigger by remember { mutableStateOf(0) }
    val coroutineScope = rememberCoroutineScope()
    val pinnedFolders by PinnedFoldersStore.entries.collectAsState()
    val nekoTrimClients = rememberConnectedNekoTrimClients()
    val nekoTrimVideoStatuses = rememberNekoTrimVideoStatuses(nekoTrimClients)
    var pendingQuickTrim by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingQuickTrimPrivate by remember { mutableStateOf(false) }
    var pendingQuickConvert by remember { mutableStateOf(false) }
    var openingQuickTrim by remember { mutableStateOf(false) }
    val quickTrimLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    fun openQuickTrim(client: String, videos: List<String>, privateContext: Boolean = false, fastConvert: Boolean = false) {
        if (openingQuickTrim) return
        openingQuickTrim = true
        coroutineScope.launch {
            try {
                val request = withContext(Dispatchers.IO) {
                    NekoTrimVideoAccess.createIntent(context, client, videos, privateContext, fastConvert)
                }
                quickTrimLauncher.launch(request)
                selectedItems.clear()
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("NekoTrim", "Could not open selected videos", error)
                SortRowMessageCenter.showError(context.getString(R.string.quick_trim_error))
            } finally {
                openingQuickTrim = false
            }
        }
    }

    if (pendingQuickTrim.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { pendingQuickTrim = emptyList() },
            title = { Text(stringResource(R.string.quick_trim_choose_app)) },
            text = {
                Column {
                    nekoTrimClients.forEach { client ->
                        TextButton(onClick = {
                            val videos = pendingQuickTrim
                            pendingQuickTrim = emptyList()
                            openQuickTrim(client, videos, pendingQuickTrimPrivate, pendingQuickConvert)
                        }) { Text(NekoTrimConnection.label(client)) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { pendingQuickTrim = emptyList() }) { Text(stringResource(android.R.string.cancel)) }
            }
        )
    }

    var showPlayerOverlay by remember { mutableStateOf(false) }
    val castManager = remember { DLNACastManager.getInstance(context) }
    var isExternalPlayerSession by rememberSaveable { mutableStateOf(false) }
    var deletedVideoPath by remember { mutableStateOf<String?>(null) }
    var pendingRemoval by remember(folderPath, currentRoute) { mutableStateOf<List<String>>(emptyList()) }
    var removalAction by remember(folderPath, currentRoute) { mutableStateOf<RemovalAction?>(null) }
    var pendingUnpinPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedExternalSubtitleUri by remember { mutableStateOf<Uri?>(null) }
    var selectedExternalSubtitleName by remember { mutableStateOf<String?>(null) }
    var lastRootBackPressTime by remember { mutableStateOf(0L) }

    fun openPlayerOverlay(externalSession: Boolean = false) {
        isExternalPlayerSession = externalSession
        showPlayerOverlay = true
    }

    val subtitlePickerKey = remember { "subtitle_picker_${UUID.randomUUID()}" }
    var subtitleFilePicker by remember { mutableStateOf<ActivityResultLauncher<Array<String>>?>(null) }

    DisposableEffect(hostActivity) {
        val launcher = hostActivity.activityResultRegistry.register(
            subtitlePickerKey,
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri == null) return@register

            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }

            selectedExternalSubtitleUri = uri
            selectedExternalSubtitleName = context.resolveDisplayName(uri) ?: uri.lastPathSegment
        }

        subtitleFilePicker = launcher

        onDispose {
            subtitleFilePicker = null
            launcher.unregister()
        }
    }

    // Back press centralizado no BackHandler abaixo

    var isInPiPMode by remember { mutableStateOf(false) }

    var showPrivateFolders by remember {
        mutableStateOf(FilesManager.SecureFoldersVisibility.areSecureFoldersVisible(context))
    }
    var showOrganizeFolders by remember(folderPath, currentRoute, showPrivateFolders) { mutableStateOf(false) }

    var isMoveMode by remember { mutableStateOf(false) }
    var itemsToMove by remember { mutableStateOf<List<String>>(emptyList()) }
    var moveSourceLockedFolder by remember { mutableStateOf<String?>(null) }
    var showMoveDestinationDialog by remember { mutableStateOf(false) }
    var showFolderActions by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var createFolderTargetPath by remember { mutableStateOf<String?>(null) }
    var moveDestinationRefreshToken by remember { mutableStateOf(0) }
    var isLocking by remember { mutableStateOf(false) }
    var isUnlocking by remember { mutableStateOf(false) }
    var isMoving by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    var isShuffling by remember { mutableStateOf(false) }
    val shuffleProgressFlow = remember { kotlinx.coroutines.flow.MutableStateFlow(ShuffleProgress()) }
    var moveProgress by remember { mutableStateOf("") }
    var deleteProgress by remember { mutableStateOf("") }
    var lockProgress by remember { mutableStateOf("") }
    // Senha da sessao atual (armazenada apos triple-tap)
    var sessionPassword by remember { mutableStateOf<String?>(null) }
    var showLockPasswordDialog by remember { mutableStateOf(false) }
    var pendingLockAction by remember { mutableStateOf<List<String>?>(null) }
    var pendingActionIsUnlock by remember { mutableStateOf(false) }
    var pendingSecureItems by remember { mutableStateOf<List<String>?>(null) }
    var showSecurePasswordDialog by remember { mutableStateOf(false) }
    var showBiometricOfferDialog by remember { mutableStateOf(false) }
    var pendingPrivateFoldersGuide by rememberSaveable { mutableStateOf(false) }
    var biometricOfferPassword by remember { mutableStateOf("") }

    data class VideoParams(
        val targetFolderPath: String,
        val itemPath: String,
        val sortType: SortType,
        val resumePositionMs: Long
    )

    var showVideoTagsDialog by remember { mutableStateOf(false) }
    var videoTagsTargetPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var clearTagSelectionOnSave by remember { mutableStateOf(false) }
    var loadingVideoTags by remember { mutableStateOf(false) }
    var showShuffleTagsDialog by remember { mutableStateOf(false) }
    var showNewPlaylistConfirmDialog by remember { mutableStateOf(false) }
    var pendingVideoParams by remember { mutableStateOf<VideoParams?>(null) }
    var hasPendingShufflePlayback by remember { mutableStateOf(false) }
    var pendingShuffleTagFilter by remember { mutableStateOf<ShuffleTagFilter?>(null) }
    var availableTags by remember { mutableStateOf<List<TagEntity>>(emptyList()) }
    var commonSelectedTagIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var cachedNormalTags by remember { mutableStateOf<List<TagEntity>?>(null) }
    var cachedPrivateTags by remember { mutableStateOf<List<TagEntity>?>(null) }
    var showShuffleLongPressHint by remember { mutableStateOf(false) }

    fun invalidateTagCaches() {
        cachedNormalTags = null
        cachedPrivateTags = null
    }

    val tagChangeEvent by VideoTagStore.tagChangeEvent.collectAsState()
    LaunchedEffect(tagChangeEvent) {
        invalidateTagCaches()
    }

    suspend fun getCachedTags(scope: TagScope): List<TagEntity> {
        val cachedTags = when (scope) {
            TagScope.NORMAL -> cachedNormalTags
            TagScope.PRIVATE -> cachedPrivateTags
        }
        if (cachedTags != null) return cachedTags

        val loadedTags = withContext(Dispatchers.IO) {
            VideoTagStore.getAllTags(context, scope)
        }
        when (scope) {
            TagScope.NORMAL -> cachedNormalTags = loadedTags
            TagScope.PRIVATE -> cachedPrivateTags = loadedTags
        }
        return loadedTags
    }

    fun isSecureFolder(folderPath: String): Boolean {
        val secureFolderPath = FilesManager.SecureStorage.getSecureFolderPath(context)
        val nekoPrivatePath = FilesManager.SecureStorage.getNekoPrivateFolderPath()
        return folderPath.startsWith(secureFolderPath) ||
                folderPath.startsWith(nekoPrivatePath) ||
                folderPath.contains("/.private/") ||
                folderPath.contains("/secure/") ||
                folderPath.contains(".secure_videos") ||
                folderPath.endsWith(".secure_videos") ||
                File(folderPath, ".secure").exists() ||
                FolderLockManager.isLocked(folderPath)
    }

    fun isPrivateTagContext(folderPath: String): Boolean {
        val secureFolderPath = FilesManager.SecureStorage.getSecureFolderPath(context)
        val nekoPrivatePath = FilesManager.SecureStorage.getNekoPrivateFolderPath()
        return folderPath.startsWith(secureFolderPath) ||
                folderPath.startsWith(nekoPrivatePath) ||
                folderPath.contains("/.private/") ||
                folderPath.contains("/secure/") ||
                folderPath.contains(".secure_videos") ||
                folderPath.endsWith(".secure_videos") ||
                File(folderPath, ".secure").exists() ||
                FolderLockManager.isLocked(folderPath)
    }

    fun currentTagScope(): TagScope {
        return if (isPrivateTagContext(folderPath)) {
            TagScope.PRIVATE
        } else {
            TagScope.NORMAL
        }
    }

    fun openVideoTags(videoPaths: List<String>, clearSelectionOnSave: Boolean) {
        if (loadingVideoTags || showVideoTagsDialog || videoPaths.isEmpty()) return
        val targets = videoPaths.distinct()
        val requestedFolder = folderPath
        val scope = currentTagScope()
        loadingVideoTags = true
        coroutineScope.launch {
            try {
                val tags = getCachedTags(scope)
                val selectedTagIds = withContext(Dispatchers.IO) {
                    VideoTagStore.getCommonTagIds(context, targets, scope)
                }
                if (folderNavState.currentPath != requestedFolder || isMoveMode) return@launch
                availableTags = tags
                commonSelectedTagIds = selectedTagIds
                // A quick edit targets only the tapped video, independently of any selection.
                videoTagsTargetPaths = targets
                clearTagSelectionOnSave = clearSelectionOnSave
                showVideoTagsDialog = true
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("VideoTags", "Could not load video tags", error)
                SortRowMessageCenter.showError(error.localizedMessage ?: context.getString(R.string.no_videos_found))
            } finally {
                loadingVideoTags = false
            }
        }
    }

    suspend fun refreshShuffleLongPressHintEligibility() {
        val prefs = context.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)
        val hintAlreadyShown = prefs.getBoolean("shuffle_tags_hint_shown", false)

        if (!hintAlreadyShown) {
            val hasAnyTags = getCachedTags(TagScope.NORMAL).isNotEmpty() ||
                getCachedTags(TagScope.PRIVATE).isNotEmpty()
            showShuffleLongPressHint = hasAnyTags
        } else {
            showShuffleLongPressHint = false
        }
    }

    LaunchedEffect(Unit) {
        refreshShuffleLongPressHintEligibility()
    }

    suspend fun executeOpenVideo(
        targetFolderPath: String,
        itemPath: String,
        sortType: SortType,
        resumePositionMs: Long
    ) {
        if (HiddenItemsStore.observe(context).value.hiddenPaths.hides(itemPath)) return
        val targetIsSecure = isSecureFolder(targetFolderPath)
        val targetIsRootLevel = targetFolderPath == FolderNavigationState.ROOT_PATH
        val items = withContext(Dispatchers.IO) { loadFolderContent(
            context = context,
            folderPath = targetFolderPath,
            sortType = sortType,
            isSecureMode = targetIsSecure,
            isRootLevel = targetIsRootLevel,
            showPrivateFolders = showPrivateFolders,
            reuseLoadedContent = true,
            showAllFolders = context.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)
                .getBoolean(SHOW_ALL_FOLDERS_KEY, false)
        ) }
        val videoItems = items.filter { !it.isFolder }

        if (videoItems.isEmpty()) {
            SortRowMessageCenter.showError("Video nao encontrado")
            return
        }

        val castManager = DLNACastManager.getInstance(context)
        if (castManager.isConnected) {
            if (LockedPlaybackSession.isActive && LockedPlaybackSession.hasSessionForFolder(targetFolderPath)) {
                val videos = videoItems.map { "locked://${it.path}" }
                val titles = videoItems.map { it.displayName }
                val clickedVideoIndex = videos.indexOf("locked://$itemPath")
                if (clickedVideoIndex >= 0) {
                    castManager.castPlaylist(videos, titles, clickedVideoIndex, resumePositionMs)
                }
            } else {
                val videos = videoItems.map { "file://${it.path}" }
                val titles = videoItems.map { it.displayName }
                val clickedVideoIndex = videos.indexOf("file://$itemPath")
                if (clickedVideoIndex >= 0) {
                    castManager.castPlaylist(videos, titles, clickedVideoIndex, resumePositionMs)
                } else {
                    castManager.castVideo("file://$itemPath", File(itemPath).nameWithoutExtension, resumePositionMs)
                }
            }
            return
        }

        if (
            LockedPlaybackSession.isActive &&
            FolderLockManager.isLocked(targetFolderPath) &&
            LockedPlaybackSession.hasSessionForFolder(targetFolderPath)
        ) {
            val videos = videoItems.map { "locked://${it.path}" }
            val clickedVideoIndex = videos.indexOf("locked://$itemPath")
            if (clickedVideoIndex >= 0) {
                PlaylistManager.setPlaylist(videos, startIndex = clickedVideoIndex, shuffle = false)
                MediaPlaybackService.startWithPlaylist(context, videos, clickedVideoIndex, resumePositionMs)
                openPlayerOverlay()
            }
        } else {
            val videos = videoItems.map { "file://${it.path}" }
            val clickedVideoIndex = videos.indexOf("file://$itemPath")
            if (clickedVideoIndex >= 0) {
                PlaylistManager.setPlaylist(videos, startIndex = clickedVideoIndex, shuffle = false)
                MediaPlaybackService.startWithPlaylist(context, videos, clickedVideoIndex, resumePositionMs)
                openPlayerOverlay()
            } else {
                val videoUri = "file://$itemPath"
                PlaylistManager.setPlaylist(listOf(videoUri), startIndex = 0, shuffle = false)
                MediaPlaybackService.startWithPlaylist(context, listOf(videoUri), 0, resumePositionMs)
                openPlayerOverlay()
            }
        }
    }

    fun openVideoFromFolder(
        targetFolderPath: String,
        itemPath: String,
        sortType: SortType = SortType.NAME_ASC,
        resumePositionMs: Long = 0L
    ) {
        val effectiveResumePositionMs = if (resumePositionMs > 0L) {
            resumePositionMs
        } else {
            VideoProgressStore.get(context, itemPath)?.positionMs ?: 0L
        }

        // Check if there's an active playlist and show confirmation dialog
        if (PlaylistManager.getFullPlaylist().isNotEmpty()) {
            pendingVideoParams = VideoParams(
                targetFolderPath = targetFolderPath,
                itemPath = itemPath,
                sortType = sortType,
                resumePositionMs = effectiveResumePositionMs
            )
            showNewPlaylistConfirmDialog = true
            return
        }

        coroutineScope.launch { executeOpenVideo(
            targetFolderPath = targetFolderPath,
            itemPath = itemPath,
            sortType = sortType,
            resumePositionMs = effectiveResumePositionMs
        ) }
    }

    suspend fun playShuffledVideos(tagFilter: ShuffleTagFilter? = null) {
        val shuffleCandidates = ShufflePlaylistBuilder.build(
            context = context,
            folderPath = folderPath,
            isSecureMode = isSecureFolder(folderPath),
            showPrivateFolders = showPrivateFolders,
            selectedItems = selectedItems.toList(),
            password = sessionPassword,
            tagScope = currentTagScope(),
            filter = tagFilter,
            limit = MAX_SHUFFLE_PLAYLIST_SIZE,
            onProgress = { shuffleProgressFlow.value = it }
        )

        if (shuffleCandidates.isNotEmpty()) {
            val castManager = DLNACastManager.getInstance(context)
            if (castManager.isConnected) {
                val shuffled = shuffleCandidates.shuffled()
                val titles = shuffled.map { path ->
                    if (path.startsWith("locked://")) {
                        val obfuscatedName = File(path.removePrefix("locked://")).name
                        LockedPlaybackSession.getOriginalName(obfuscatedName)
                            ?.substringBeforeLast(".") ?: obfuscatedName
                    } else {
                        File(path.removePrefix("file://")).nameWithoutExtension
                    }
                }
                castManager.castPlaylist(shuffled, titles, 0)
            } else {
                PlaylistManager.setPlaylist(shuffleCandidates, startIndex = 0, shuffle = true)
                MediaPlaybackService.startWithPlaylist(context, PlaylistManager.getFullPlaylist(), 0)
                openPlayerOverlay()
            }
            selectedItems.clear()
        } else {
            SortRowMessageCenter.showInfo(
                context.getString(if (tagFilter == null) R.string.no_videos_found else R.string.shuffle_tags_no_match)
            )
        }
    }

    fun executeShufflePlayback(tagFilter: ShuffleTagFilter? = null) {
        coroutineScope.launch {
            shuffleProgressFlow.value = ShuffleProgress()
            isShuffling = true
            try {
                playShuffledVideos(tagFilter)
            } finally {
                isShuffling = false
            }
        }
    }

    fun launchShufflePlayback(tagFilter: ShuffleTagFilter? = null) {
        if (PlaylistManager.getFullPlaylist().isNotEmpty()) {
            hasPendingShufflePlayback = true
            pendingShuffleTagFilter = tagFilter
            showNewPlaylistConfirmDialog = true
            return
        }

        executeShufflePlayback(tagFilter)
    }

    fun togglePrivateFolders() {
        val newState = FilesManager.SecureFoldersVisibility.toggleSecureFoldersVisibility(context)
        showPrivateFolders = newState
        renameTrigger++
    }


    fun refreshAffectedPaths(paths: List<String>, changedItems: List<String> = emptyList()) {
        val affectedPaths = paths
            .map { File(it).absolutePath }
            .filter { it.isNotBlank() }
            .distinct()

        if (affectedPaths.isEmpty()) {
            return
        }

        FolderVideoScanner.refreshLocalPaths(context, affectedPaths, changedItems)
    }

    fun launchFolderLockAction(folders: List<String>, isUnlock: Boolean, password: String) {
        coroutineScope.launch {
            if (isUnlock) {
                LockedFolderOperations.unlockFolders(
                    context = context,
                    folderPaths = folders,
                    password = password,
                    onStateChange = { isUnlocking = it },
                    onProgress = { current, total -> lockProgress = "$current/$total" },
                    onError = { message -> SortRowMessageCenter.showError("Erro: $message") },
                    onFolderUnlocked = { SortRowMessageCenter.showSuccess(context.getString(R.string.folder_unlocked_success)) }
                )
            } else {
                LockedFolderOperations.lockFolders(
                    context = context,
                    folderPaths = folders,
                    password = password,
                    onStateChange = { isLocking = it },
                    onProgress = { current, total -> lockProgress = "$current/$total" },
                    onError = { message -> SortRowMessageCenter.showError("Erro: $message") },
                    onFolderLocked = { SortRowMessageCenter.showSuccess(context.getString(R.string.folder_locked_success)) }
                )
            }

            lockProgress = ""
            selectedItems.clear()
        }
    }

    fun launchSecureItems(itemsToSecure: List<String>, password: String) {
        coroutineScope.launch {
            val securePath = FilesManager.SecureStorage.getNekoPrivateFolderPath()
            if (!FilesManager.SecureStorage.ensureNekoPrivateFolderExists()) return@launch

            LockedFolderOperations.secureItems(
                context = context,
                itemsToSecure = itemsToSecure,
                securePath = securePath,
                password = password,
                onMoveStateChange = {
                    isMoving = it
                    if (!it) moveProgress = ""
                },
                onMoveProgress = { current, total -> moveProgress = "$current/$total" },
                onLockStateChange = {
                    isLocking = it
                    if (!it) lockProgress = ""
                },
                onLockProgress = { current, total -> lockProgress = "$current/$total" },
                onError = { message -> SortRowMessageCenter.showError("Erro: $message") },
                onSuccess = {
                    SortRowMessageCenter.showSuccess(context.getString(R.string.files_secured))
                    selectedItems.clear()
                    renameTrigger++
                    refreshAffectedPaths(itemsToSecure.mapNotNull { File(it).parent } + securePath,
                        itemsToSecure + folderPath)
                }
            )
        }
    }

    fun closePlayerOverlay() {
        if (isExternalPlayerSession) {
            MediaPlaybackService.stopService(context)
            showPlayerOverlay = false
            isInPiPMode = false
            isExternalPlayerSession = false
            hostActivity.finish()
            return
        }

        val backgroundPlaybackEnabled = context
            .getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)
            .getBoolean("background_playback", true)

        if (backgroundPlaybackEnabled) {
            MediaPlaybackService.persistContinueWatching(context)
        } else {
            MediaPlaybackService.stopService(context)
        }
        showPlayerOverlay = false
        isInPiPMode = false
    }

    val currentTheme by themeManager.themeMode.collectAsState()
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current

    // ✅ DETECTOR DE MODO PIP
    LaunchedEffect(Unit) {
        val activity = context.findActivity() as? MainActivity
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Observar mudanças de configuração
            while (true) {
                isInPiPMode = activity.isInPiPMode
                delay(200)
            }
        }
    }

    LaunchedEffect(showPlayerOverlay) {
        (hostActivity as? MainActivity)?.setPlayerOverlayVisible(showPlayerOverlay)
    }

    LaunchedEffect(openPlayerRequestCount, lastAction, lastTime) {
        if (openPlayerRequestCount > 0 && lastAction == "OPEN_PLAYER") {
            delay(100)
            openPlayerOverlay()
        }
    }

    LaunchedEffect(currentTheme, configuration.uiMode, showPlayerOverlay) {
        if (!showPlayerOverlay) {
            val activity = context.findActivity() as? ComponentActivity
            if (activity != null) {
                val isDarkTheme = when (currentTheme) {
                    "light" -> false
                    "dark" -> true
                    "system" -> {
                        val nightModeFlags = configuration.uiMode and
                                android.content.res.Configuration.UI_MODE_NIGHT_MASK
                        nightModeFlags == android.content.res.Configuration.UI_MODE_NIGHT_YES
                    }
                    else -> {
                        val nightModeFlags = configuration.uiMode and
                                android.content.res.Configuration.UI_MODE_NIGHT_MASK
                        nightModeFlags == android.content.res.Configuration.UI_MODE_NIGHT_YES
                    }
                }

                activity.enableEdgeToEdge(
                    statusBarStyle = if (isDarkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (isDarkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.BLACK)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
            }
        }
    }

    // BackHandlers movidos para DEPOIS do NavHost para ter prioridade (ordem LIFO)

    LaunchedEffect(externalVideoReceived) {
        if (externalVideoReceived) {
            openPlayerOverlay(externalSession = true)

            val activity = context.findActivity() as? MainActivity
            activity?.resetExternalVideoFlag()
        }
    }

    LaunchedEffect(autoOpenOverlay) {
        if (autoOpenOverlay) {
            delay(100) // Pequeno delay para estabilizar
            openPlayerOverlay()
        }
    }

    if (showRenameDialog) {
        val isInsideLockedForRename = FolderLockManager.isLocked(folderPath) &&
                LockedPlaybackSession.isActive &&
                LockedPlaybackSession.hasSessionForFolder(folderPath)

        if (isInsideLockedForRename && selectedItems.size == 1) {
            // Rename inside locked folder: keep the obfuscated on-disk name and only
            // update the user-facing name stored in the manifest.
            val obfuscatedPath = selectedItems.first()
            val isFolderRename = File(obfuscatedPath).isDirectory
            val obfuscatedName = File(obfuscatedPath).name
            val currentManifest = LockedPlaybackSession.getManifestForFolder(folderPath)
            val currentOriginalName = if (isFolderRename) {
                currentManifest?.subfolders
                    ?.find { it.obfuscatedName == obfuscatedName }
                    ?.originalName
                    ?: obfuscatedName
            } else {
                LockedPlaybackSession.getOriginalName(obfuscatedName) ?: obfuscatedName
            }

            LockedRenameDialog(
                currentName = currentOriginalName,
                onDismiss = { showRenameDialog = false },
                onRename = { newName ->
                    coroutineScope.launch {
                        val pwd = sessionPassword ?: LockedPlaybackSession.sessionPassword
                        if (pwd != null) {
                            try { withContext(Dispatchers.IO) {
                                val updatedManifest = if (isFolderRename) {
                                    FolderLockManager.renameSubfolderInManifest(
                                        context = context,
                                        parentFolderPath = folderPath,
                                        obfuscatedName = obfuscatedName,
                                        newOriginalName = newName,
                                        password = pwd
                                    )
                                } else {
                                    FolderLockManager.renameFileInManifest(
                                        folderPath, obfuscatedName, newName, pwd
                                    )
                                }
                                if (updatedManifest != null) {
                                    LockedPlaybackSession.updateManifest(folderPath, updatedManifest)
                                }
                            } } catch (failure: Exception) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                SortRowMessageCenter.showError(failure.message ?: context.getString(R.string.invalid_password_or_corrupted))
                            }
                        }
                        showRenameDialog = false
                        selectedItems.clear()
                        renameTrigger++
                        refreshAffectedPaths(listOf(folderPath))
                    }
                }
            )
        } else {
            RenameDialog(
                selectedItems = selectedItems.toList(),
                onDismiss = { showRenameDialog = false },
                onComplete = {
                    selectedItems.clear()
                    renameTrigger++
                },
                onRefresh = {
                    refreshAffectedPaths(listOf(folderPath))
                }
            )
        }
    }

    if (showBiometricOfferDialog) {
        EnableBiometricDialog(
            password = biometricOfferPassword,
            onDismiss = { showBiometricOfferDialog = false },
            onEnabled = {
                showBiometricOfferDialog = false
                SortRowMessageCenter.showSuccess(context.getString(R.string.biometric_enabled_success))
            }
        )
    }

    // Complete the first-time setup guidance after the biometric offer and any file operation.
    val showPrivateFoldersGuide = pendingPrivateFoldersGuide &&
        !showBiometricOfferDialog && !showPasswordDialog && !showLockPasswordDialog &&
        !showSecurePasswordDialog && !isLocking && !isUnlocking && !isMoving && !isDeleting
    if (showPrivateFoldersGuide) {
        PrivateFoldersGuideDialog(onDismiss = { pendingPrivateFoldersGuide = false })
    }

    if (showVideoTagsDialog) {
        val targetVideos = videoTagsTargetPaths
        val previewVideoPath = targetVideos.singleOrNull()
        VideoTagsDialog(
            selectedVideoCount = targetVideos.size,
            tags = availableTags,
            initialSelectedTagIds = commonSelectedTagIds,
            previewVideoTitle = previewVideoPath?.let { File(it).name },
            previewVideoUri = previewVideoPath?.let { buildVideoPreviewUri(it, currentTagScope() == TagScope.PRIVATE) },
            onDismiss = { showVideoTagsDialog = false },
            onManageTags = {
                invalidateTagCaches()
                navController.navigate("settings/tags")
            },
            onSave = { selectedTagIds ->
                if (targetVideos.isEmpty()) {
                    Result.failure(IllegalStateException(context.getString(R.string.no_videos_found)))
                } else {
                    withContext(Dispatchers.IO) {
                        VideoTagStore.syncCommonTagsForVideos(
                            context = context,
                            videoPaths = targetVideos,
                            initiallyCommonTagIds = commonSelectedTagIds,
                            selectedTagIds = selectedTagIds
                        )
                    }
                    if (clearTagSelectionOnSave) selectedItems.clear()
                    SortRowMessageCenter.showSuccess(context.getString(R.string.video_tags_add_success))
                    Result.success(Unit)
                }
            }
        )
    }

    if (showShuffleTagsDialog) {
        ShuffleTagsDialog(
            tags = availableTags,
            onDismiss = { showShuffleTagsDialog = false },
            onConfirm = { filter ->
                showShuffleTagsDialog = false
                launchShufflePlayback(filter)
            }
        )
    }

    if (showNewPlaylistConfirmDialog) {
        NewPlaylistConfirmDialog(
            onDismiss = {
                showNewPlaylistConfirmDialog = false
                pendingVideoParams = null
                hasPendingShufflePlayback = false
                pendingShuffleTagFilter = null
            },
            onConfirm = {
                showNewPlaylistConfirmDialog = false
                val videoParams = pendingVideoParams
                if (videoParams != null) {
                    coroutineScope.launch { executeOpenVideo(
                        targetFolderPath = videoParams.targetFolderPath,
                        itemPath = videoParams.itemPath,
                        sortType = videoParams.sortType,
                        resumePositionMs = videoParams.resumePositionMs
                    ) }
                } else if (hasPendingShufflePlayback) {
                    executeShufflePlayback(pendingShuffleTagFilter)
                }
                pendingVideoParams = null
                hasPendingShufflePlayback = false
                pendingShuffleTagFilter = null
            }
        )
    }

    if (showPasswordDialog) {
        PasswordDialog(
            onDismiss = { showPasswordDialog = false },
            onFirstTimePasswordCreated = { pwd ->
                pendingPrivateFoldersGuide = true
                if (BiometricHelper.isBiometricAvailable(context)) {
                    biometricOfferPassword = pwd
                    showBiometricOfferDialog = true
                }
            },
            onPasswordVerified = { password ->
                sessionPassword = password
                val encodedFolderPath = currentBackStackEntry?.arguments?.getString("folderPath") ?: ""
                val isAtRoot = encodedFolderPath == "root" || isAtRootLevel

                if (showPrivateFolders) {
                    FilesManager.SecureFoldersVisibility.hideSecureFolders(context)
                    showPrivateFolders = false
                    sessionPassword = null
                    SortRowMessageCenter.showInfo(context.getString(R.string.secure_folders_hidden))
                } else {
                    LockedPlaybackSession.authorize(password)
                    FilesManager.SecureFoldersVisibility.showSecureFolders(context)
                    showPrivateFolders = true
                    SortRowMessageCenter.showInfo(context.getString(R.string.secure_folders_shown))
                }
                renameTrigger++
                showPasswordDialog = false
            }
        )
    }

    PrivateMigrationCoordinator(sessionPassword, showPrivateFolders,
        busy = pendingPrivateFoldersGuide || showBiometricOfferDialog ||
            showPasswordDialog || showLockPasswordDialog || showSecurePasswordDialog ||
            isLocking || isUnlocking || isMoving || isDeleting || showPlayerOverlay || showRenameDialog ||
            showCreateFolderDialog || showOrganizeFolders || pendingRemoval.isNotEmpty() || showVideoTagsDialog ||
            showShuffleTagsDialog || showMoveDestinationDialog,
        onCompleted = { paths -> renameTrigger++; refreshAffectedPaths(paths) })

    // Lock/Unlock password dialog (when sessionPassword is not available)
    if (showLockPasswordDialog && pendingLockAction != null) {
        PasswordDialog(
            onDismiss = {
                showLockPasswordDialog = false
                pendingLockAction = null
                pendingActionIsUnlock = false
            },
            onFirstTimePasswordCreated = { pwd ->
                pendingPrivateFoldersGuide = true
                if (BiometricHelper.isBiometricAvailable(context)) {
                    biometricOfferPassword = pwd
                    showBiometricOfferDialog = true
                }
            },
            onPasswordVerified = { password ->
                showLockPasswordDialog = false
                sessionPassword = password
                LockedPlaybackSession.authorize(password)
                val folders = pendingLockAction ?: return@PasswordDialog
                val isUnlock = pendingActionIsUnlock
                pendingLockAction = null
                pendingActionIsUnlock = false

                launchFolderLockAction(folders, isUnlock, password)
            }
        )
    }

    // Secure password dialog (SECURE action when sessionPassword is not available)
    if (showSecurePasswordDialog && pendingSecureItems != null) {
        PasswordDialog(
            onDismiss = {
                showSecurePasswordDialog = false
                pendingSecureItems = null
            },
            onFirstTimePasswordCreated = { pwd ->
                pendingPrivateFoldersGuide = true
                if (BiometricHelper.isBiometricAvailable(context)) {
                    biometricOfferPassword = pwd
                    showBiometricOfferDialog = true
                }
            },
            onPasswordVerified = { password ->
                showSecurePasswordDialog = false
                sessionPassword = password
                LockedPlaybackSession.authorize(password)
                val itemsToSecure = pendingSecureItems ?: return@PasswordDialog
                pendingSecureItems = null

                launchSecureItems(itemsToSecure, password)
            }
        )
    }

    // Lock progress dialog
    if (isLocking) {
        ProcessingDialog(
            title = context.getString(R.string.locking_folder),
            message = context.getString(R.string.locking_progress, lockProgress.substringBefore("/").toIntOrNull() ?: 0, lockProgress.substringAfter("/").toIntOrNull() ?: 0)
        )
    }

    // Unlock progress dialog
    if (isUnlocking) {
        ProcessingDialog(
            title = context.getString(R.string.unlocking_folder),
            message = context.getString(R.string.unlocking_progress, lockProgress.substringBefore("/").toIntOrNull() ?: 0, lockProgress.substringAfter("/").toIntOrNull() ?: 0)
        )
    }

    // Move progress dialog
    if (isMoving) {
        ProcessingDialog(
            title = context.getString(R.string.moving_files),
            message = context.getString(R.string.moving_progress, moveProgress.substringBefore("/").toIntOrNull() ?: 0, moveProgress.substringAfter("/").toIntOrNull() ?: 0)
        )
    }

    if (isDeleting) {
        ProcessingDialog(
            title = context.getString(R.string.deleting_items),
            message = context.getString(R.string.deleting_progress, deleteProgress.substringBefore("/").toIntOrNull() ?: 0, deleteProgress.substringAfter("/").toIntOrNull() ?: 0)
        )
    }

    if (isShuffling) {
        ShuffleProgressDialog(shuffleProgressFlow)
    }

    if (showMoveDestinationDialog) {
        MoveDestinationDialog(
            startPath = folderPath,
            itemsToMove = itemsToMove,
            showPrivateFolders = showPrivateFolders,
            hasPrivateAccess = (sessionPassword ?: LockedPlaybackSession.sessionPassword) != null,
            refreshToken = moveDestinationRefreshToken,
            isSecureFolder = ::isSecureFolder,
            onCreateFolder = { targetPath ->
                createFolderTargetPath = targetPath
                showCreateFolderDialog = true
            },
            onDismiss = {
                showMoveDestinationDialog = false
                itemsToMove = emptyList()
                moveSourceLockedFolder = null
            },
            onMoveTo = { destinationPath ->
                coroutineScope.launch {
                    val movedItems = itemsToMove.toList()
                    val destIsLocked = FolderLockManager.isLocked(destinationPath)
                    val sourceLockedFolder = moveSourceLockedFolder
                    val pwd = sessionPassword ?: LockedPlaybackSession.sessionPassword

                    showMoveDestinationDialog = false
                    selectedItems.clear()

                    val pasted = LockedFolderOperations.pasteItems(
                        context = context,
                        movedItems = movedItems,
                        destinationPath = destinationPath,
                        sourceLockedFolder = sourceLockedFolder,
                        password = pwd,
                        destinationIsLocked = destIsLocked,
                        onMoveStateChange = {
                            isMoving = it
                            if (!it) moveProgress = ""
                        },
                        onMoveProgress = { current, total -> moveProgress = "$current/$total" },
                        onLockStateChange = {
                            isLocking = it
                            if (!it) lockProgress = ""
                        },
                        onLockProgress = { current, total -> lockProgress = "$current/$total" },
                        onError = { message -> SortRowMessageCenter.showError(message) },
                        onSuccess = { SortRowMessageCenter.showSuccess(context.getString(R.string.items_moved)) }
                    )

                    itemsToMove = emptyList()
                    moveSourceLockedFolder = null
                    renameTrigger++

                    // A failed batch can still contain confirmed moves or extracted originals.
                    refreshAffectedPaths(movedItems.mapNotNull { File(it).parent } + destinationPath,
                        movedItems + folderPath)
                }
            }
        )
    }

    if (showCreateFolderDialog) {
        val targetCreateFolderPath = createFolderTargetPath ?: folderPath
        val isCreatingFromMoveDialog = createFolderTargetPath != null
        val isInsideLockedForCreate = FolderLockManager.isLocked(targetCreateFolderPath) &&
                LockedPlaybackSession.isActive &&
                LockedPlaybackSession.hasSessionForFolder(targetCreateFolderPath)

        CreateFolderDialog(
            currentPath = targetCreateFolderPath,
            isInsideLockedFolder = isInsideLockedForCreate,
            onDismiss = {
                showCreateFolderDialog = false
                createFolderTargetPath = null
            },
            onFolderCreated = { folderName ->
                if (isInsideLockedForCreate) {
                    // Create locked subfolder using session password
                    val pwd = sessionPassword ?: LockedPlaybackSession.sessionPassword
                    if (pwd != null) {
                        coroutineScope.launch {
                            val subfolderPath = File(targetCreateFolderPath, folderName).absolutePath
                            val success = withContext(Dispatchers.IO) {
                                FolderLockManager.createEmptyLockedFolder(context, subfolderPath, pwd)
                            }
                            if (success) {
                                withContext(Dispatchers.IO) {
                                    FolderLockManager.addSubfolderToLockedFolder(context, targetCreateFolderPath, subfolderPath, pwd)
                                }
                                SortRowMessageCenter.showSuccess(context.getString(R.string.folder_created))
                            }
                            renameTrigger++
                            if (isCreatingFromMoveDialog) moveDestinationRefreshToken++
                            refreshAffectedPaths(listOf(targetCreateFolderPath))
                            createFolderTargetPath = null
                        }
                    }
                } else {
                    renameTrigger++
                    if (isCreatingFromMoveDialog) moveDestinationRefreshToken++
                    SortRowMessageCenter.showSuccess(context.getString(R.string.folder_created))
                    refreshAffectedPaths(listOf(targetCreateFolderPath))
                    createFolderTargetPath = null
                }
            },
        )
    }


    val actionToConfirm = removalAction
    if (pendingRemoval.isNotEmpty() && actionToConfirm == null) {
        ChooseRemovalActionDialog(
            onDismiss = { if (removalAction == null) pendingRemoval = emptyList() },
            onChoose = { if (removalAction == null) removalAction = it }
        )
    } else if (pendingRemoval.isNotEmpty() && actionToConfirm != null) {
        ConfirmRemovalActionDialog(
            action = actionToConfirm,
            itemCount = pendingRemoval.size,
            onDismiss = {
                pendingRemoval = emptyList()
                removalAction = null
            },
            onConfirm = confirm@{
                val itemsToRemove = pendingRemoval
                if (itemsToRemove.isEmpty() || removalAction != actionToConfirm) return@confirm
                pendingRemoval = emptyList()
                removalAction = null
                coroutineScope.launch {
                    if (actionToConfirm == RemovalAction.HIDE) {
                        if (withContext(Dispatchers.IO) { HiddenItemsStore.hide(context, itemsToRemove) }) {
                            selectedItems.clear()
                            showFabMenu = false
                            SortRowMessageCenter.showSuccess(context.getString(R.string.removal_hidden_success))
                        } else {
                            SortRowMessageCenter.showError(context.getString(R.string.hidden_items_save_error))
                        }
                        return@launch
                    }

                    val itemsToDelete = itemsToRemove
                    val totalItemsToDelete = itemsToDelete.size

                    val isInsideLocked = FolderLockManager.isLocked(folderPath)
                    if (isInsideLocked && !LockedPlaybackSession.hasSessionForFolder(folderPath)) {
                        SortRowMessageCenter.showError(context.getString(R.string.invalid_password_or_corrupted))
                        return@launch
                    }

                    isDeleting = true
                    deleteProgress = "0/$totalItemsToDelete"

                    if (isInsideLocked) {
                        // Delete files/subfolders from locked folder
                        val pwd = sessionPassword ?: LockedPlaybackSession.sessionPassword
                        if (pwd != null) {
                            try {
                                LockedFolderOperations.deleteLockedItems(
                                    context = context,
                                    selectedItems = itemsToDelete,
                                    parentLockedFolder = folderPath,
                                    password = pwd,
                                    onProgress = { current, total ->
                                        deleteProgress = "$current/$total"
                                    },
                                    onError = { message ->
                                        SortRowMessageCenter.showError(message)
                                    },
                                    onSuccess = {
                                        SortRowMessageCenter.showSuccess(context.getString(R.string.items_deleted_locked))
                                    }
                                )
                            } catch (e: Exception) {
                                SortRowMessageCenter.showError(e.message ?: context.getString(R.string.delete_items_error_generic))
                            } finally {
                                isDeleting = false
                                deleteProgress = ""
                            }
                        } else {
                            isDeleting = false
                            deleteProgress = ""
                        }
                        selectedItems.clear()
                        showFabMenu = false
                        renameTrigger++
                    } else if (currentRoute == "secure_folder") {
                        FilesManager.deleteSecureSelectedItems(
                            context = context,
                            selectedItems = itemsToDelete,
                            secureFolderPath = FilesManager.SecureStorage.getSecureFolderPath(context),
                            onProgress = { current, total ->
                                deleteProgress = "$current/$total"
                            },
                            onError = { message ->
                                isDeleting = false
                                deleteProgress = ""
                                SortRowMessageCenter.showError(message)
                            },
                            onSuccess = { message ->
                                isDeleting = false
                                deleteProgress = ""
                                SortRowMessageCenter.showSuccess(message)
                                selectedItems.clear()
                                showFabMenu = false
                                renameTrigger++
                            }
                        )
                    } else {
                        FilesManager.deleteSelectedItems(
                            context = context,
                            selectedItems = itemsToDelete,
                            onProgress = { current, total ->
                                deleteProgress = "$current/$total"
                            },
                            onError = { message ->
                                isDeleting = false
                                deleteProgress = ""
                                SortRowMessageCenter.showError(message)
                            },
                            onSuccess = { message ->
                                isDeleting = false
                                deleteProgress = ""
                                SortRowMessageCenter.showSuccess(message)
                                selectedItems.clear()
                                showFabMenu = false
                                renameTrigger++
                            }
                        )
                    }
                    // Check every affected parent after the batch, including partial removals and pinned folders.
                    refreshAffectedPaths(itemsToDelete.mapNotNull { File(it).parent }, itemsToDelete + folderPath)
                }
            }
        )
    }

    if (pendingUnpinPaths.isNotEmpty()) {
        val unpinLabel = if (pendingUnpinPaths.size == 1) {
            PinnedFoldersStore.resolveDisplayName(context, pendingUnpinPaths.first())
        } else {
            "${pendingUnpinPaths.size} folders"
        }
        UnpinFolderConfirmationDialog(
            folderName = unpinLabel,
            onDismiss = {
                pendingUnpinPaths = emptyList()
                selectedItems.clear()
            },
            onConfirm = {
                pendingUnpinPaths.forEach { path ->
                    PinnedFoldersStore.unpin(context, path)
                }
                SortRowMessageCenter.showSuccess(context.getString(R.string.unpin_folder_success))
                pendingUnpinPaths = emptyList()
                selectedItems.clear()
            }
        )
    }

    CompositionLocalProvider(LocalNekoTrimVideoStatuses provides nekoTrimVideoStatuses) {
    Scaffold(
        topBar = {
            if (currentRoute != "video_player" && !showPlayerOverlay) {
                Column {
                    TopBar(
                        currentRoute = currentRoute,
                        selectedItems = selectedItems.toList(),
                        folderPath = folderPath,
                        navController = navController,
                        onPasswordDialog = {
                            if (showPrivateFolders) {
                                togglePrivateFolders()
                                SortRowMessageCenter.showInfo(context.getString(R.string.secure_folders_hidden))
                            } else {
                                showPasswordDialog = true
                            }
                        },
                        onSelectionClear = {
                            selectedItems.clear()
                            showFabMenu = false
                            showRenameDialog = false
                        },
                        onSelectAll = {
                            if (currentRoute == "folder" && visibleFolderItems.isNotEmpty()) {
                                selectedItems.clear()
                                selectedItems.addAll(visibleFolderItems)
                            }
                        },
                        isAtRootLevel = isAtRootLevel,
                        onNavigateToPath = { path ->
                            selectedItems.clear()
                            folderNavState.navigateToPath(path)
                        },
                        onNavigateBack = {
                            if (showOrganizeFolders) {
                                showOrganizeFolders = false
                            } else {
                                selectedItems.clear()
                                folderNavState.navigateBack()
                            }
                        },
                        onCastConnected = {
                            showPlayerOverlay = true
                        }
                    )
                }
            }
        },
        floatingActionButton = {
            if (currentRoute != "video_player" && currentRoute?.startsWith("settings") != true &&
                !showPlayerOverlay && !showOrganizeFolders) {
                Box(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))) {
                ActionFAB(
                    hasSelectedItems = selectedItems.isNotEmpty(),
                    isMoveMode = isMoveMode,
                    isSecureMode = isSecureFolder(folderPath),
                    isRootDirectory = isAtRootLevel,
                    selectedItems = selectedItems.toList(),
                    itemsToMoveCount = itemsToMove.size,
                    isInsideLockedFolder = FolderLockManager.isLocked(folderPath) && LockedPlaybackSession.isActive && LockedPlaybackSession.hasSessionForFolder(folderPath),
                    pinnedFolderPaths = pinnedFolders.map { it.path }.toSet(),
                    hasNekoTrimConnection = nekoTrimClients.isNotEmpty(),
                    showShuffleLongPressHint = showShuffleLongPressHint,
                    onFabOpened = {
                        coroutineScope.launch {
                            refreshShuffleLongPressHintEligibility()
                        }
                    },
                    onShuffleLongPressHintShown = {
                        context.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)
                            .edit()
                            .putBoolean("shuffle_tags_hint_shown", true)
                            .apply()
                        showShuffleLongPressHint = false
                    },
                    onActionClick = { action ->
                        when (action) {
                            ActionType.QUICK_TRIM, ActionType.QUICK_CONVERT -> {
                                val videos = selectedItems.toList()
                                val fastConvert = action == ActionType.QUICK_CONVERT
                                if (nekoTrimClients.size == 1) openQuickTrim(nekoTrimClients.single(), videos, isSecureFolder(folderPath), fastConvert)
                                else if (nekoTrimClients.isNotEmpty()) {
                                    pendingQuickTrimPrivate = isSecureFolder(folderPath)
                                    pendingQuickConvert = fastConvert
                                    pendingQuickTrim = videos
                                }
                            }
                            ActionType.SETTINGS -> {
                                navController.navigate("settings")
                            }
                            ActionType.ORGANIZE_FOLDERS -> showOrganizeFolders = true
                            ActionType.UNLOCK -> { /* Removed - use MOVE instead */ }
                            ActionType.SECURE -> {
                                val itemsToSecure = selectedItems.toList()
                                if (itemsToSecure.isNotEmpty()) {
                                val pwd = sessionPassword
                                if (pwd == null) {
                                    pendingSecureItems = itemsToSecure
                                    showSecurePasswordDialog = true
                                } else {
                                    launchSecureItems(itemsToSecure, pwd)
                                }
                                } // end if (itemsToSecure.isNotEmpty())
                            }
                            ActionType.PRIVATIZE -> {
                                val foldersToLock = selectedItems.filter { path ->
                                    val file = File(path)
                                    file.isDirectory && !FolderLockManager.isLocked(path)
                                }
                                if (foldersToLock.isNotEmpty()) {
                                    val pwd = sessionPassword
                                    if (pwd != null) {
                                        launchFolderLockAction(foldersToLock, false, pwd)
                                    } else {
                                        pendingLockAction = foldersToLock
                                        pendingActionIsUnlock = false
                                        showLockPasswordDialog = true
                                    }
                                }
                            }
                            ActionType.UNPRIVATIZE -> {
                                val foldersToUnlock = selectedItems.filter { path ->
                                    FolderLockManager.isLocked(path)
                                }
                                if (foldersToUnlock.isNotEmpty()) {
                                    val pwd = sessionPassword
                                    if (pwd != null) {
                                        launchFolderLockAction(foldersToUnlock, true, pwd)
                                    } else {
                                        pendingLockAction = foldersToUnlock
                                        pendingActionIsUnlock = true
                                        showLockPasswordDialog = true
                                    }
                                }
                            }
                            ActionType.SHARE -> {
                                val uris = selectedItems
                                    .filter { java.io.File(it).isFile }
                                    .mapNotNull { path ->
                                        try {
                                            androidx.core.content.FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.provider",
                                                java.io.File(path)
                                            )
                                        } catch (e: Exception) { null }
                                    }
                                if (uris.isNotEmpty()) {
                                    val intent = if (uris.size == 1) {
                                        android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                            type = "video/*"
                                            putExtra(android.content.Intent.EXTRA_STREAM, uris.first())
                                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                    } else {
                                        android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE).apply {
                                            type = "video/*"
                                            putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, ArrayList(uris))
                                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                    }
                                    context.startActivity(android.content.Intent.createChooser(intent, context.getString(R.string.share_videos)).apply {
                                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    })
                                }
                                selectedItems.clear()
                            }
                            ActionType.TAGS -> {
                                openVideoTags(selectedItems.filter { File(it).isFile }, clearSelectionOnSave = true)
                            }
                            ActionType.DELETE -> {
                                pendingRemoval = selectedItems.toList()
                                removalAction = null
                            }
                            ActionType.RENAME -> showRenameDialog = true
                            ActionType.MOVE -> {
                                val isFromLocked = FolderLockManager.isLocked(folderPath) &&
                                        LockedPlaybackSession.isActive &&
                                        LockedPlaybackSession.hasSessionForFolder(folderPath)
                                moveSourceLockedFolder = if (isFromLocked) folderPath else null
                                itemsToMove = selectedItems.toList()
                                isMoveMode = false
                                showMoveDestinationDialog = true
                            }
                            ActionType.CANCEL_MOVE -> {
                                isMoveMode = false
                                itemsToMove = emptyList()
                                moveSourceLockedFolder = null
                                SortRowMessageCenter.showInfo(context.getString(R.string.move_operation_cancelled))
                            }
                            ActionType.SHUFFLE_PLAY -> {
                                launchShufflePlayback()
                            }
                            ActionType.CREATE_FOLDER -> showCreateFolderDialog = true
                            ActionType.PASTE -> {
                                coroutineScope.launch {
                                    val movedItems = itemsToMove.toList()
                                    val destIsLocked = FolderLockManager.isLocked(folderPath)
                                    val sourceLockedFolder = moveSourceLockedFolder
                                    val pwd = sessionPassword ?: LockedPlaybackSession.sessionPassword

                                    val pasted = LockedFolderOperations.pasteItems(
                                        context = context,
                                        movedItems = movedItems,
                                        destinationPath = folderPath,
                                        sourceLockedFolder = sourceLockedFolder,
                                        password = pwd,
                                        destinationIsLocked = destIsLocked,
                                        onMoveStateChange = {
                                            isMoving = it
                                            if (!it) moveProgress = ""
                                        },
                                        onMoveProgress = { current, total -> moveProgress = "$current/$total" },
                                        onLockStateChange = {
                                            isLocking = it
                                            if (!it) lockProgress = ""
                                        },
                                        onLockProgress = { current, total -> lockProgress = "$current/$total" },
                                        onError = { message -> SortRowMessageCenter.showError(message) },
                                        onSuccess = { SortRowMessageCenter.showSuccess(context.getString(R.string.items_moved)) }
                                    )

                                    itemsToMove = emptyList()
                                    isMoveMode = false
                                    moveSourceLockedFolder = null
                                    renameTrigger++

                                    refreshAffectedPaths(movedItems.mapNotNull { File(it).parent } + folderPath, movedItems)
                                }
                            }
                            ActionType.PIN_FOLDER -> {
                                var hadSuccess = false
                                var hadLimitReached = false
                                var hadInvalid = false
                                var hadAlreadyPinned = false

                                selectedItems.forEach { path ->
                                    when (PinnedFoldersStore.pin(context, path)) {
                                        PinFolderResult.Success -> hadSuccess = true
                                        PinFolderResult.AlreadyPinned -> hadAlreadyPinned = true
                                        PinFolderResult.LimitReached -> hadLimitReached = true
                                        PinFolderResult.Invalid -> hadInvalid = true
                                    }
                                }

                                when {
                                    hadSuccess -> SortRowMessageCenter.showSuccess(context.getString(R.string.pin_folder_success))
                                    hadLimitReached -> SortRowMessageCenter.showError(context.getString(R.string.pin_folder_limit_reached))
                                    hadInvalid -> SortRowMessageCenter.showError(context.getString(R.string.pin_folder_invalid))
                                    hadAlreadyPinned -> SortRowMessageCenter.showInfo(context.getString(R.string.pin_folder_already_pinned))
                                }
                                selectedItems.clear()
                            }
                            ActionType.UNPIN_FOLDER -> {
                                if (selectedItems.isNotEmpty()) {
                                    pendingUnpinPaths = selectedItems.toList()
                                }
                            }
                        }
                    },
                    onActionLongClick = { action ->
                        if (action == ActionType.SHUFFLE_PLAY) {
                            coroutineScope.launch {
                                availableTags = getCachedTags(currentTagScope())
                                showShuffleTagsDialog = true
                            }
                        }
                    }
                )
                } // Box navigationBarsPadding
            }
        },
        bottomBar = {
            if (currentRoute != "video_player" && currentRoute?.startsWith("settings") != true && !showPlayerOverlay) {
                MiniPlayerImproved(
                    onOpenPlayer = {
                        if (castManager.isConnected && castManager.currentTitle.isNotBlank()) {
                            showPlayerOverlay = true
                        } else {
                            openPlayerOverlay()
                        }
                    },
                    modifier = Modifier.navigationBarsPadding()
                )
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            NavHost(
                navController = navController,
                startDestination = "folder",
                enterTransition = {
                    slideInHorizontally(
                        initialOffsetX = { it / 3 },
                        animationSpec = tween(250)
                    ) + fadeIn(animationSpec = tween(200))
                },
                exitTransition = {
                    slideOutHorizontally(
                        targetOffsetX = { -it / 3 },
                        animationSpec = tween(250)
                    ) + fadeOut(animationSpec = tween(150))
                },
                popEnterTransition = {
                    slideInHorizontally(
                        initialOffsetX = { -it / 3 },
                        animationSpec = tween(250)
                    ) + fadeIn(animationSpec = tween(200))
                },
                popExitTransition = {
                    slideOutHorizontally(
                        targetOffsetX = { it / 3 },
                        animationSpec = tween(250)
                    ) + fadeOut(animationSpec = tween(150))
                }
            ) {
                // Rota única para pastas - navegação gerenciada por FolderNavigationState
                composable("folder") {
                    val isSecure = isSecureFolder(folderPath)

                    FolderScreen(
                        folderPath = folderPath,
                        isSecureMode = isSecure,
                        isRootLevel = isAtRootLevel,
                        showPrivateFolders = showPrivateFolders,
                        organizingFolders = showOrganizeFolders,
                        onCloseFolderOrganizer = { showOrganizeFolders = false },
                        isPlayerOverlayVisible = showPlayerOverlay,
                        isMoveMode = isMoveMode,
                        itemsToMove = itemsToMove,
                        onEditVideoTags = { path -> openVideoTags(listOf(path), clearSelectionOnSave = false) },
                        onContinueWatchingClick = { entry ->
                            selectedExternalSubtitleUri = entry.externalSubtitleUri?.let(Uri::parse)
                            selectedExternalSubtitleName = entry.externalSubtitleName
                            openVideoFromFolder(
                                targetFolderPath = entry.folderPath,
                                itemPath = entry.videoPath,
                                resumePositionMs = entry.positionMs
                            )
                        },
                        onFolderClick = { itemPath, currentSortType, isFolder ->
                            if (isFolder) {
                                if (FolderLockManager.isLocked(itemPath)) {
                                    val pwd = sessionPassword ?: LockedPlaybackSession.sessionPassword
                                    if (pwd != null) {
                                        // The destination loads and validates the folder once on IO.
                                        // Enter immediately so its existing loading state is visible.
                                        LockedPlaybackSession.authorize(pwd)
                                        folderNavState.navigateTo(itemPath)
                                    }
                                } else {
                                    folderNavState.navigateTo(itemPath)
                                }
                            } else {
                                openVideoFromFolder(folderPath, itemPath, currentSortType)
                            }
                        },
                        selectedItems = selectedItems,
                        onSelectionChange = { newSelection ->
                            selectedItems.clear()
                            selectedItems.addAll(newSelection)
                            showFabMenu = false
                            showRenameDialog = false
                        },
                        onVisibleItemsChange = { visibleFolderItems = it },
                        renameTrigger = renameTrigger,
                        deletedVideoPath = deletedVideoPath
                    )
                }

                composable("settings") {
                    SettingsScreen(navController)
                }
                composable("settings/connections") {
                    ConnectionsSettingsScreen(onEmpty = { navController.popBackStack() })
                }
                composable("settings/playback") {
                    PlaybackSettingsScreen()
                }
                composable("settings/interface") {
                    // MODIFICADO: Passar themeManager para InterfaceSettingsScreen
                    InterfaceSettingsScreen(themeManager)
                }
                composable("settings/storage") {
                    StorageSettingsScreen()
                }
                composable("settings/tags") {
                    TagsSettingsScreen()
                }
                composable("settings/about") {
                    AboutSettingsScreen()
                }
                composable(ChangelogNotice.ROUTE) {
                    LaunchedEffect(Unit) { ChangelogNotice.markRead(context) }
                    ChangelogSettingsScreen()
                }
                composable("settings/display") {
                    DisplaySettingsScreen(onHiddenItemsClick = { navController.navigate("settings/display/hidden") })
                }
                composable("settings/display/hidden") {
                    HiddenItemsSettingsScreen(showPrivateFolders)
                }
                composable("settings/security") {
                    SecuritySettingsScreen()
                }
            }

            // Overlay the message so its animation does not move the folder list.
            if (currentRoute != "video_player" && !showPlayerOverlay) {
                val inlineMessage by SortRowMessageCenter.message.collectAsState()
                InlineStatusMessage(
                    message = inlineMessage,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // ═══════════════════════════════════════════════════════════════════
        // BackHandlers DEPOIS do NavHost para ter prioridade (ordem LIFO)
        // O último BackHandler registrado é o primeiro a ser verificado
        // ═══════════════════════════════════════════════════════════════════

        // BackHandler para navegação de pastas (volta para pasta anterior)
        BackHandler(enabled = !showPlayerOverlay && !isAtRootLevel && currentRoute == "folder") {
            Log.d("BackDebug", "🔙 BACK PRESSED - Handler: FOLDER NAVIGATION")
            Log.d("BackDebug", "   Ação: Voltando para pasta anterior")
            // Limpa seleção ao voltar
            if (selectedItems.isNotEmpty()) {
                selectedItems.clear()
            }
            // When navigating back from a locked subfolder, update currentFolderPath to parent
            val parentFolder = File(folderPath).parent
            if (parentFolder != null && FolderLockManager.isLocked(folderPath) &&
                LockedPlaybackSession.hasSessionForFolder(folderPath)) {
                if (LockedPlaybackSession.hasSessionForFolder(parentFolder)) {
                    LockedPlaybackSession.setCurrentFolder(parentFolder)
                }
            }
            folderNavState.navigateBack()
        }

        // BackHandler para ignorar voltar na root (não fecha o app)
        BackHandler(enabled = !showPlayerOverlay && isAtRootLevel && currentRoute == "folder") {
            val now = System.currentTimeMillis()
            if (now - lastRootBackPressTime <= 2500L) {
                hostActivity.moveTaskToBack(true)
            } else {
                lastRootBackPressTime = now
                SortRowMessageCenter.showInfo(context.getString(R.string.press_back_again_to_exit), durationMs = 2500L)
            }
        }

        BackHandler(enabled = showOrganizeFolders && !showPlayerOverlay && currentRoute == "folder") {
            showOrganizeFolders = false
        }

        // BackHandler para o overlay - PRIORIDADE MÁXIMA (registrado por último)
        BackHandler(enabled = showPlayerOverlay) {
            Log.d("BackDebug", "🔙 BACK PRESSED - Handler: OVERLAY (após NavHost)")
            Log.d("BackDebug", "   Ação: Fechando overlay")
            closePlayerOverlay()
        }

        VideoPlayerOverlay(
            isVisible = showPlayerOverlay,
            canControlRotation = showPlayerOverlay && !castManager.isConnected,
            onDismiss = { closePlayerOverlay() },
            onCastConnected = {
                showPlayerOverlay = true
            },
            onManageTags = {
                showPlayerOverlay = false
                isInPiPMode = false
                navController.navigate("settings/tags")
            },
            onVideoDeleted = { deletedPath ->
                deletedVideoPath = deletedPath
                File(deletedPath).parent?.let { refreshAffectedPaths(listOf(it)) }
                CoroutineScope(Dispatchers.Main).launch {
                    delay(100)
                    deletedVideoPath = null
                }
            },
            selectedExternalSubtitleUri = selectedExternalSubtitleUri,
            selectedExternalSubtitleName = selectedExternalSubtitleName,
            onExternalSubtitleCleared = {
                selectedExternalSubtitleUri = null
                selectedExternalSubtitleName = null
            },
            onExternalSubtitleClick = {
                subtitleFilePicker?.launch(
                    arrayOf(
                        "application/x-subrip",
                        "text/vtt",
                        "text/x-ssa",
                        "text/x-ass",
                        "application/x-ssa",
                        "application/x-ass",
                        "text/plain",
                        "application/octet-stream"
                    )
                )
            }
        )

    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MoveDestinationDialog(
    startPath: String,
    itemsToMove: List<String>,
    showPrivateFolders: Boolean,
    hasPrivateAccess: Boolean,
    refreshToken: Int,
    isSecureFolder: (String) -> Boolean,
    onCreateFolder: (String) -> Unit,
    onDismiss: () -> Unit,
    onMoveTo: (String) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val pathStack = remember(startPath) { mutableStateListOf(startPath) }
    val currentPath = pathStack.lastOrNull() ?: startPath
    val foldersByPath = remember { mutableStateMapOf<String, List<com.nkls.nekovideo.components.MediaItem>>() }
    val displayNamesByPath = remember { mutableStateMapOf<String, String>() }
    var cacheRefreshToken by remember { mutableStateOf(refreshToken) }
    var folders by remember(currentPath) { mutableStateOf(foldersByPath[currentPath].orEmpty()) }
    var isLoadingFolders by remember(currentPath) { mutableStateOf(foldersByPath[currentPath] == null) }

    fun isInvalidDestination(destinationPath: String): Boolean {
        return itemsToMove.any { itemPath ->
            val item = File(itemPath)
            item.isDirectory && (
                destinationPath == item.absolutePath ||
                    destinationPath.startsWith(item.absolutePath + File.separator)
                )
        }
    }

    fun canUseLockedFolder(folderPath: String): Boolean {
        return !FolderLockManager.isLocked(folderPath) || hasPrivateAccess || LockedPlaybackSession.hasSessionForFolder(folderPath)
    }

    fun isPrivateDestination(folderPath: String): Boolean {
        val folder = File(folderPath)
        val nekoPrivatePath = FilesManager.SecureStorage.getNekoPrivateFolderPath()
        return folderPath == nekoPrivatePath ||
            folder.name.startsWith(".") ||
            File(folder, ".nomedia").exists()
    }

    fun destinationDisplayName(folder: com.nkls.nekovideo.components.MediaItem): String {
        return if (folder.path == FilesManager.SecureStorage.getNekoPrivateFolderPath()) {
            context.getString(R.string.neko_private_folder_name)
        } else {
            folder.displayName
        }
    }

    fun resolvedCurrentFolderName(path: String): String {
        if (path == FolderNavigationState.ROOT_PATH) {
            return context.getString(R.string.move_destination_root)
        }
        if (path == FilesManager.SecureStorage.getNekoPrivateFolderPath()) {
            return context.getString(R.string.neko_private_folder_name)
        }
        return displayNamesByPath[path]
            ?: LockedPlaybackSession.getManifestForFolder(path)?.originalFolderName
            ?: FolderLockManager.getRegistryEntry(context, path)?.originalFolderName
            ?: File(path).name.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.move_destination_root)
    }

    fun isStorageRootPath(path: String): Boolean {
        val storageManager = context.getSystemService(StorageManager::class.java)
        return storageManager.storageVolumes.any { volume ->
            !volume.isPrimary && volume.isRemovable && volume.directory?.absolutePath == path
        }
    }

    fun parentPath(): String? {
        if (currentPath == FolderNavigationState.ROOT_PATH) return null

        val parent = File(currentPath).parent ?: return FolderNavigationState.ROOT_PATH
        return when {
            parent == currentPath -> null
            !parent.startsWith(FolderNavigationState.ROOT_PATH) -> FolderNavigationState.ROOT_PATH
            else -> parent
        }
    }

    LaunchedEffect(currentPath, showPrivateFolders, refreshToken) {
        if (cacheRefreshToken != refreshToken) {
            foldersByPath.clear()
            cacheRefreshToken = refreshToken
        }

        foldersByPath[currentPath]?.let { cachedFolders ->
            folders = cachedFolders
            isLoadingFolders = false
            return@LaunchedEffect
        }

        isLoadingFolders = true
        val currentIsSecure = isSecureFolder(currentPath)
        val currentIsRoot = currentPath == FolderNavigationState.ROOT_PATH
        val loadedFolders = withContext(Dispatchers.IO) {
            loadFolderContent(
                context = context,
                folderPath = currentPath,
                sortType = SortType.NAME_ASC,
                isSecureMode = currentIsSecure,
                isRootLevel = currentIsRoot,
                showPrivateFolders = showPrivateFolders
            )
                .filter { it.isFolder }
                .filterNot { isInvalidDestination(it.path) }
        }
        loadedFolders.forEach { folder ->
            displayNamesByPath[folder.path] = destinationDisplayName(folder)
        }
        foldersByPath[currentPath] = loadedFolders
        folders = loadedFolders
        isLoadingFolders = false
    }

    val isCurrentInvalid = isInvalidDestination(currentPath)
    val isSameSourceFolder = itemsToMove.isNotEmpty() && itemsToMove.all { File(it).parent == currentPath }
    val canMoveHere = itemsToMove.isNotEmpty() && canUseLockedFolder(currentPath) && !isCurrentInvalid && !isSameSourceFolder
    val currentFolderName = resolvedCurrentFolderName(currentPath)
    val currentIsStorageRoot = isStorageRootPath(currentPath)
    val currentIsLocked = FolderLockManager.isLocked(currentPath)
    val currentIsPrivate = isPrivateDestination(currentPath)
    val parentDestinationPath = parentPath()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val folderGridHeight = minOf(420.dp, LocalConfiguration.current.screenHeightDp.dp * 0.5f)

    AppBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.move_destination_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Medium
            )
            TextButton(onClick = { onCreateFolder(currentPath) }) {
                Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_create_folder))
            }
        }

        HorizontalDivider()

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = when {
                        currentIsStorageRoot -> Icons.Default.SdStorage
                        currentIsPrivate && !currentIsLocked -> Icons.Default.FolderSpecial
                        else -> Icons.Default.Folder
                    },
                    contentDescription = null,
                    tint = when {
                        currentIsLocked -> MaterialTheme.colorScheme.error
                        currentIsStorageRoot -> MaterialTheme.colorScheme.tertiary
                        currentIsPrivate -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(18.dp)
                )
                if (currentIsLocked) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.size(8.dp)
                    )
                }
            }
            Text(
                text = currentFolderName,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxWidth().height(folderGridHeight).testTag("move_destination_grid"),
            contentPadding = PaddingValues(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (parentDestinationPath != null) {
                item(key = "parent_folder") {
                    MoveDestinationFolderTile(
                        name = "...",
                        isLocked = false,
                        isPrivate = false,
                        isStorageRoot = false,
                        onClick = { pathStack.add(parentDestinationPath) }
                    )
                }
            }

            when {
                isLoadingFolders -> item(key = "loading") {
                    MoveDestinationStatusTile(stringResource(R.string.loading))
                }
                folders.isEmpty() && parentDestinationPath == null -> item(key = "empty") {
                    MoveDestinationStatusTile(stringResource(R.string.move_destination_no_folders))
                }
                else -> items(folders, key = { it.path }) { folder ->
                    MoveDestinationFolderTile(
                        name = destinationDisplayName(folder),
                        isLocked = FolderLockManager.isLocked(folder.path),
                        isPrivate = isPrivateDestination(folder.path),
                        isStorageRoot = folder.isStorageRoot,
                        onClick = { pathStack.add(folder.path) }
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                enabled = canMoveHere,
                onClick = { onMoveTo(currentPath) }
            ) {
                Text(stringResource(R.string.move_destination_confirm))
            }
        }
    }
}

@Composable
private fun MoveDestinationFolderTile(
    name: String,
    isLocked: Boolean,
    isPrivate: Boolean,
    isStorageRoot: Boolean,
    onClick: () -> Unit
) {
    val containerColor = when {
        isLocked -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.18f)
        isPrivate -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
    }
    val iconTint = when {
        isLocked -> MaterialTheme.colorScheme.error
        isPrivate -> MaterialTheme.colorScheme.secondary
        isStorageRoot -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(104.dp)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
                shape = RoundedCornerShape(14.dp)
            )
            .background(
                color = containerColor,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(38.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = when {
                    isStorageRoot -> Icons.Default.SdStorage
                    isPrivate && !isLocked -> Icons.Default.FolderSpecial
                    else -> Icons.Default.Folder
                },
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(34.dp)
            )
            if (isLocked) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onError,
                    modifier = Modifier
                        .size(15.dp)
                        .align(Alignment.Center)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MoveDestinationStatusTile(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(104.dp)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f),
                shape = RoundedCornerShape(14.dp)
            )
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun Context.resolveDisplayName(uri: Uri): String? {
    return contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex >= 0 && cursor.moveToFirst()) {
                cursor.getString(nameIndex)
            } else {
                null
            }
        }
}
