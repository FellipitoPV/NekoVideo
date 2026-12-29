package com.nkls.nekovideo.components.helpers

import com.nkls.nekovideo.components.player.playback.PlaybackQueue
import com.nkls.nekovideo.components.player.playback.PlaylistView

/** Navigation facade. Only a pending launch or a cast handoff needs a separate list of paths.
 * Once the service attaches, every read goes to its queue, including the confirmed index.
 */
object PlaylistManager {
    private val pending = PlaybackQueue<String> { it }
    private var playlist: PlaylistView = pending
    private var requested: Int? = null
    val isShuffleEnabled get() = playlist.shuffled

    internal fun attach(active: PlaylistView) {
        playlist = active
        pending.set(emptyList(), 0)
        requested = null
    }

    fun setPlaylist(playlist: List<String>, startIndex: Int = 0, shuffle: Boolean = false) {
        val shuffled = shuffle && playlist.isNotEmpty()
        pending.set(if (shuffled) playlist.shuffled() else playlist, if (shuffled) 0 else startIndex, shuffled)
        this.playlist = pending
        requested = null
    }

    fun clear() = setPlaylist(emptyList())

    // Standalone queues (including the recovery lab) have no attached playback service.
    fun setShuffleEnabled(enabled: Boolean): List<Int> {
        check(playlist === pending)
        requested = null
        return pending.setShuffleEnabled(enabled)
    }

    fun confirmCurrentIndex(index: Int) {
        if (playlist === pending) pending.select(index)
        requested = null
    }

    fun next(): NavigationResult = when {
        playlist.size == 0 -> NavigationResult.Empty
        !hasNext() -> NavigationResult.EndOfPlaylist
        else -> request(getRequestedIndex() + 1, false)
    }

    fun previous(): NavigationResult = when {
        playlist.size == 0 -> NavigationResult.Empty
        !hasPrevious() -> NavigationResult.StartOfPlaylist
        else -> request(getRequestedIndex() - 1, false)
    }

    fun jumpTo(index: Int) = request(index, true)

    private fun request(index: Int, jump: Boolean): NavigationResult {
        if (playlist.size == 0) return NavigationResult.Empty
        if (index !in 0 until playlist.size) return NavigationResult.InvalidIndex
        requested = index
        return NavigationResult.Success(playlist.pathAt(index), jump)
    }

    fun removeCurrent(): RemovalResult {
        if (playlist.size == 0) return RemovalResult.Empty
        val index = playlist.index
        requested = null
        check(playlist === pending) { "The service owns the attached queue" }
        pending.replace(index, index + 1, emptyList()) { a, b -> a == b }
        return pending.current?.let { RemovalResult.Success(it.item, true) } ?: RemovalResult.PlaylistEmpty
    }

    fun getTotalSize() = playlist.size
    fun getCurrentIndex() = playlist.index
    fun getRequestedIndex() = requested ?: playlist.index
    fun hasNext() = getRequestedIndex() < playlist.size - 1
    fun hasPrevious() = getRequestedIndex() > 0
    fun getFullPlaylist(): List<String> = List(playlist.size, playlist::pathAt)

    sealed class NavigationResult {
        data class Success(val videoPath: String, val needsWindowUpdate: Boolean) : NavigationResult()
        object EndOfPlaylist : NavigationResult()
        object StartOfPlaylist : NavigationResult()
        object Empty : NavigationResult()
        object InvalidIndex : NavigationResult()
    }

    sealed class RemovalResult {
        data class Success(val nextVideoPath: String, val needsWindowUpdate: Boolean) : RemovalResult()
        object PlaylistEmpty : RemovalResult()
        object Empty : RemovalResult()
    }
}
