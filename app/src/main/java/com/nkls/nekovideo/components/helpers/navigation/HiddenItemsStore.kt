package com.nkls.nekovideo.components.helpers

import android.content.Context
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class FolderVisibilityOverrides(
    val hiddenPaths: Set<String> = emptySet(),
    val shownFolders: Set<String> = emptySet()
)

internal object HiddenItemsStore {
    private const val PREFS = "hidden_items"
    private const val PATHS = "paths"
    private const val SHOWN_FOLDERS = "shown_folders"
    private val state = MutableStateFlow(FolderVisibilityOverrides())
    private val changes = state.asStateFlow()
    private var loaded = false

    @Synchronized
    fun observe(context: Context): StateFlow<FolderVisibilityOverrides> {
        if (!loaded) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            state.value = FolderVisibilityOverrides(
                hiddenPaths = prefs.getStringSet(PATHS, emptySet()).orEmpty().toSet(),
                shownFolders = prefs.getStringSet(SHOWN_FOLDERS, emptySet()).orEmpty().toSet()
            )
            loaded = true
        }
        return changes
    }

    @Synchronized
    fun hide(context: Context, items: Collection<String>): Boolean {
        val current = observe(context).value
        val selected = items.map { File(it).absoluteFile.toPath().normalize().toString() }
        return save(context, current.copy(hiddenPaths = current.hiddenPaths + selected))
    }

    @Synchronized
    fun restore(context: Context, path: String): Boolean {
        val current = observe(context).value
        return save(context, current.copy(hiddenPaths = current.hiddenPaths - path))
    }

    /** A null value clears the explicit choice for that path. */
    @Synchronized
    fun setFolderVisibility(context: Context, changes: Map<String, Boolean?>): Boolean {
        val current = observe(context).value
        val show = changes.filterValues { it == true }.keys
        val hide = changes.filterValues { it == false }.keys
        val reset = changes.filterValues { it == null }.keys
        return save(context, FolderVisibilityOverrides(
            hiddenPaths = (current.hiddenPaths - show - reset) + hide,
            shownFolders = (current.shownFolders - reset) + show
        ))
    }

    private fun save(context: Context, updated: FolderVisibilityOverrides): Boolean {
        if (state.value == updated) return true
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putStringSet(PATHS, updated.hiddenPaths)
            .putStringSet(SHOWN_FOLDERS, updated.shownFolders).commit()
        if (saved) state.value = updated
        return saved
    }
}

/** A registered folder also hides its descendants, but never a sibling with a similar name. */
internal fun Set<String>.hides(path: String): Boolean {
    if (isEmpty()) return false
    var file: File? = File(path)
    while (file != null) {
        if (file.path in this) return true
        file = file.parentFile
    }
    return false
}
