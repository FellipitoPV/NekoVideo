package com.nkls.nekovideo.components.layout

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.nkls.nekovideo.BuildConfig
import com.nkls.nekovideo.R
import com.nkls.nekovideo.MediaPlaybackService
import com.nkls.nekovideo.components.CastDisconnectDialog
import com.nkls.nekovideo.components.helpers.DLNACastManager
import com.nkls.nekovideo.components.helpers.CastPlaybackHandoff
import com.nkls.nekovideo.components.helpers.FilesManager
import com.nkls.nekovideo.components.helpers.FolderLockManager
import com.nkls.nekovideo.components.helpers.LockedPlaybackSession
import com.nkls.nekovideo.components.helpers.PlaylistManager
import com.nkls.nekovideo.components.player.DLNADevicePickerDialog
import com.nkls.nekovideo.components.player.MediaControllerManager
import com.nkls.nekovideo.components.settings.ChangelogNotice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun TopBar(
    currentRoute: String?,
    selectedItems: List<String>,
    folderPath: String,
    navController: NavController,
    onPasswordDialog: () -> Unit,
    onSelectionClear: () -> Unit,
    onSelectAll: () -> Unit,
    isAtRootLevel: Boolean = false,
    onNavigateToPath: (String) -> Unit = {},
    onNavigateBack: () -> Unit = {},
    onCastConnected: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val maxTapInterval = 500L
    var tapCount by remember { mutableIntStateOf(0) }
    val appIconScale = remember { Animatable(1f) }

    val density = LocalDensity.current
    var isCompact by remember { mutableStateOf(false) }

    fun handleAppIconTap() {
        coroutineScope.launch {
            appIconScale.stop()
            appIconScale.snapTo(0.86f)
            appIconScale.animateTo(1f, animationSpec = tween(durationMillis = 120))
        }

        tapCount++
        if (tapCount == 1) {
            coroutineScope.launch {
                delay(maxTapInterval)
                if (tapCount < 3) tapCount = 0
            }
        }
        if (tapCount >= 3) {
            tapCount = 0
            onPasswordDialog()
        }
    }

    // Cast state
    val castManager = remember { DLNACastManager.getInstance(context) }
    var isCasting by remember { mutableStateOf(castManager.isConnected) }
    var showDevicePicker by remember { mutableStateOf(false) }
    var showDisconnectDialog by remember { mutableStateOf(false) }
    val mediaController by MediaControllerManager.mediaController.collectAsState()
    var castSessionToMigrate by remember { mutableStateOf<CastPlaybackHandoff.Session?>(null) }
    var resumeLocalAfterCastPicker by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            isCasting = castManager.isConnected
            delay(1000)
        }
    }

    if (showDevicePicker) {
        DLNADevicePickerDialog(
            discoverDevices = castManager::discoverDevices,
            onDeviceSelected = { device ->
                showDevicePicker = false
                castManager.connectToDevice(device)
                isCasting = true
                castSessionToMigrate?.let { session ->
                    CastPlaybackHandoff.sendToCast(mediaController, castManager, session)
                    castSessionToMigrate = null
                    onCastConnected()
                }
                resumeLocalAfterCastPicker = false
            },
            onDismiss = {
                showDevicePicker = false
                if (resumeLocalAfterCastPicker) mediaController?.play()
                resumeLocalAfterCastPicker = false
                castSessionToMigrate = null
            }
        )
    }

    if (showDisconnectDialog) {
        CastDisconnectDialog(
            deviceName = castManager.connectedDeviceName,
            onDismiss = { showDisconnectDialog = false },
            onConfirm = {
                showDisconnectDialog = false
                val castPosition = castManager.currentPositionMs
                val castTitle = castManager.currentTitle
                val castPlaylist = castManager.currentPlaylistSnapshot().ifEmpty {
                    listOfNotNull(castManager.currentVideoPath.takeIf { it.isNotBlank() })
                }
                val castIndex = castManager.currentPlaylistIndex.coerceIn(0, (castPlaylist.size - 1).coerceAtLeast(0))
                val localController = com.nkls.nekovideo.components.player.MediaControllerManager.getCurrentController()
                castManager.stopCasting()
                isCasting = false

                coroutineScope.launch {
                    delay(350)
                    if (castTitle.isNotBlank() && castPlaylist.isNotEmpty()) {
                        PlaylistManager.setPlaylist(castPlaylist, startIndex = castIndex)
                        MediaPlaybackService.startWithPlaylist(
                            context = context,
                            playlist = castPlaylist,
                            initialIndex = castIndex,
                            initialPositionMs = castPosition.coerceAtLeast(0L),
                            playWhenReady = false
                        )
                    } else if (localController?.currentMediaItem != null) {
                        localController.seekTo(castPosition.coerceAtLeast(0L))
                        localController.pause()
                    }
                }
            }
        )
    }

    TopAppBar(
        modifier = Modifier.onSizeChanged { size ->
            isCompact = with(density) { size.width.toDp() } > 600.dp
        },
        expandedHeight = if (isCompact) 48.dp else 64.dp,
        title = {
            when {
                selectedItems.isNotEmpty() -> {
                    Text(
                        text = pluralStringResource(R.plurals.items_selected, selectedItems.size, selectedItems.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                currentRoute == "settings" -> {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                currentRoute == "settings/playback" -> {
                    Text(
                        text = stringResource(R.string.playback_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                currentRoute == "settings/interface" -> {
                    Text(
                        text = stringResource(R.string.interface_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                currentRoute == "settings/display" -> {
                    Text(
                        text = stringResource(R.string.settings_display),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                currentRoute == "settings/display/hidden" -> {
                    Text(
                        text = stringResource(R.string.hidden_items_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                currentRoute == "settings/storage" -> {
                    Text(
                        text = stringResource(R.string.settings_storage),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                currentRoute == "settings/tags" -> {
                    Text(
                        text = stringResource(R.string.tags_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                currentRoute == "settings/connections" -> {
                    Text(
                        text = stringResource(R.string.settings_connections),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                currentRoute == "settings/performance" -> {
                    Text(
                        text = stringResource(R.string.settings_performance),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                currentRoute == "settings/about" -> {
                    Text(
                        text = stringResource(R.string.about_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                currentRoute == ChangelogNotice.ROUTE -> {
                    Text(
                        text = stringResource(R.string.changelog_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                currentRoute == "settings/security" -> {
                    Text(
                        text = stringResource(R.string.security_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                currentRoute == "folder" && isAtRootLevel -> {
                    // Está na raiz: mostra ícone e nome do app com triple tap
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .pointerInput(Unit) {
                                detectTapGestures { _ ->
                                    handleAppIconTap()
                                }
                            }
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.topbaricon),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .size(32.dp)
                                .graphicsLayer {
                                    scaleX = appIconScale.value
                                    scaleY = appIconScale.value
                                }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "NekoVideo",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                currentRoute == "folder" -> {
                    // Breadcrumb interativo para navegação entre pastas
                    val rootPath = android.os.Environment.getExternalStorageDirectory().absolutePath
                    val relativePath = folderPath.removePrefix(rootPath).trim('/')
                    val pathSegments = relativePath.split('/').filter { it.isNotEmpty() }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // App icon with triple-tap for private folders toggle
                        Icon(
                            painter = painterResource(id = R.drawable.topbaricon),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .size(28.dp)
                                .graphicsLayer {
                                    scaleX = appIconScale.value
                                    scaleY = appIconScale.value
                                }
                                .pointerInput(Unit) {
                                    detectTapGestures { _ ->
                                        handleAppIconTap()
                                    }
                                }
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "/",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            itemsIndexed(pathSegments) { index, segment ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // Resolve real name if segment is an obfuscated subfolder
                                    val parentFullPath = rootPath + if (index > 0) "/" + pathSegments.take(index).joinToString("/") else ""
                                    val segmentFullPath = "$rootPath/${pathSegments.take(index + 1).joinToString("/")}"
                                    val realName = LockedPlaybackSession.getManifestForFolder(parentFullPath)
                                        ?.subfolders?.find { it.obfuscatedName == segment }
                                        ?.originalName
                                    val registryName = FolderLockManager.getRegistryEntry(context, segmentFullPath)
                                        ?.originalFolderName
                                    val isHidden = segment.startsWith(".")
                                    val displayName = when {
                                        segmentFullPath == FilesManager.SecureStorage.getNekoPrivateFolderPath() ->
                                            stringResource(R.string.neko_private_folder_name)
                                        realName != null -> realName
                                        registryName != null -> registryName
                                        isHidden -> segment.drop(1)
                                        else -> segment
                                    }
                                    val isCurrentFolder = index == pathSegments.size - 1

                                    Text(
                                        text = displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = if (isCurrentFolder) FontWeight.Medium else FontWeight.Normal,
                                        color = when {
                                            isHidden -> MaterialTheme.colorScheme.tertiary
                                            isCurrentFolder -> MaterialTheme.colorScheme.onSurface
                                            else -> MaterialTheme.colorScheme.primary
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .clickable(enabled = !isCurrentFolder) {
                                                val targetPath = rootPath + "/" + pathSegments
                                                    .take(index + 1)
                                                    .joinToString("/")
                                                onNavigateToPath(targetPath)
                                            }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    )

                                    if (index < pathSegments.size - 1) {
                                        Text(
                                            text = "/",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                            modifier = Modifier.padding(horizontal = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clickable(enabled = true, onClick = { })
                            .pointerInput(Unit) {
                                detectTapGestures { _ ->
                                    handleAppIconTap()
                                }
                            }
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.topbaricon),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .size(32.dp)
                                .graphicsLayer {
                                    scaleX = appIconScale.value
                                    scaleY = appIconScale.value
                                }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "NekoVideo",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        },
        navigationIcon = {
            when {
                selectedItems.isNotEmpty() -> {
                    IconButton(onClick = onSelectionClear) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.cancel_selection),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                currentRoute?.startsWith("settings") == true -> {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                currentRoute == "folder" && !isAtRootLevel -> {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        actions = {
            if (currentRoute == "folder" && selectedItems.isEmpty()) {
                val showNews by produceState(false, context) {
                    value = withContext(Dispatchers.IO) { ChangelogNotice.isPending(context) }
                }
                if (showNews) {
                    val pulse = remember { Animatable(1f) }
                    LaunchedEffect(Unit) {
                        repeat(3) {
                            delay(1200)
                            pulse.animateTo(1.08f, tween(700))
                            pulse.animateTo(1f, tween(800))
                        }
                    }
                    IconButton(onClick = {
                        navController.navigate(ChangelogNotice.ROUTE) { launchSingleTop = true }
                    }) {
                        BadgedBox(badge = { Badge(containerColor = MaterialTheme.colorScheme.primary) }) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = stringResource(R.string.changelog_latest_title, BuildConfig.VERSION_NAME),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.graphicsLayer {
                                    scaleX = pulse.value
                                    scaleY = pulse.value
                                }
                            )
                        }
                    }
                }
                IconButton(onClick = {
                    if (isCasting) {
                        showDisconnectDialog = true
                    } else {
                        val wasPlaying = mediaController?.isPlaying == true
                        castSessionToMigrate = CastPlaybackHandoff.capture(
                            mediaController,
                            shouldMigrate = mediaController?.currentMediaItem != null
                        )
                        resumeLocalAfterCastPicker = wasPlaying && castSessionToMigrate != null
                        if (resumeLocalAfterCastPicker) mediaController?.pause()
                        showDevicePicker = true
                    }
                }) {
                    Icon(
                        imageVector = if (isCasting) Icons.Default.CastConnected else Icons.Default.Cast,
                        contentDescription = "Cast",
                        tint = if (isCasting) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            // Botão SelectAll
            if (selectedItems.isNotEmpty() && currentRoute == "folder") {
                IconButton(onClick = onSelectAll) {
                    Icon(
                        imageVector = Icons.Default.SelectAll,
                        contentDescription = stringResource(R.string.select_all),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
            actionIconContentColor = MaterialTheme.colorScheme.onSurface
        )
    )
}
