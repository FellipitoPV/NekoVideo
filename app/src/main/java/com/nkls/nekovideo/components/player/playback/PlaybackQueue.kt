package com.nkls.nekovideo.components.player.playback

/** Read-only view for navigation, casting and controls outside the playback service. */
internal interface PlaylistView {
    val size: Int
    val index: Int
    val shuffled: Boolean
    fun pathAt(index: Int): String
}

internal enum class PlaybackRepeat { OFF, ONE, ALL }

/** Item identity is independent of the URI. A playlist can contain the same file twice. */
internal class PlaybackQueue<T>(private val path: (T) -> String) : PlaylistView {
    class Entry<T>(val item: T, val uid: Any = Any())

    private val items = mutableListOf<Entry<T>>()
    val entries: List<Entry<T>> get() = items
    override val size get() = items.size
    override fun pathAt(index: Int) = path(items[index].item)
    override var index = 0
        private set
    override var shuffled = false
        private set
    val current get() = items.getOrNull(index)
    var repeat = PlaybackRepeat.OFF
    val loopCurrentFile get() = repeat == PlaybackRepeat.ONE || (repeat == PlaybackRepeat.ALL && size == 1)

    fun nextOnEnd(): Int? = when {
        size == 0 -> null
        loopCurrentFile -> index
        index < items.lastIndex -> index + 1
        repeat == PlaybackRepeat.ALL -> 0
        else -> null
    }

    fun select(target: Int) {
        index = target.coerceIn(0, items.lastIndex.coerceAtLeast(0))
    }

    fun set(values: List<T>, start: Int, alreadyShuffled: Boolean = false) {
        items.clear()
        values.mapTo(items) { Entry(it) }
        select(start)
        shuffled = alreadyShuffled
    }

    fun add(at: Int, values: List<T>) {
        val shift = size > 0 && at <= index
        items.addAll(at, values.map { Entry(it) })
        if (shift) index += values.size
    }

    fun move(from: Int, toExclusive: Int, to: Int) {
        val playing = current
        val range = items.subList(from, toExclusive)
        val moved = range.toList()
        range.clear()
        items.addAll(to, moved)
        select(items.indexOfFirst { it === playing })
    }

    /** Returns true when the current source changed and the decoder must switch. */
    fun replace(from: Int, toExclusive: Int, values: List<T>, sameSource: (T, T) -> Boolean): Boolean {
        val playing = current
        val offset = index - from
        val preserve = playing != null && index in from until toExclusive && offset in values.indices &&
            sameSource(playing.item, values[offset])
        items.subList(from, toExclusive).clear()
        items.addAll(from, values.mapIndexed { i, item ->
            if (preserve && i == offset) Entry(item, checkNotNull(playing).uid) else Entry(item)
        })
        val retained = items.indexOfFirst { it.uid === playing?.uid }
        select(if (retained >= 0) retained else from + offset.coerceIn(0, values.lastIndex.coerceAtLeast(0)))
        return retained < 0
    }

    /** Keep the playing entry and decoder. Leaving shuffle keeps the physical order. */
    fun setShuffleEnabled(enabled: Boolean): List<Int> {
        if (enabled == shuffled) return items.indices.toList()
        shuffled = enabled
        if (!enabled || size == 0) return items.indices.toList()
        val order = listOf(index) + items.indices.filter { it != index }.shuffled()
        val reordered = order.map { items[it] }
        items.clear()
        items.addAll(reordered)
        index = 0
        return order
    }
}
