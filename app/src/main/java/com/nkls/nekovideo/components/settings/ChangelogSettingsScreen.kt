package com.nkls.nekovideo.components.settings

import android.graphics.Typeface
import android.text.Annotation
import android.text.Spanned
import android.text.style.StyleSpan
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nkls.nekovideo.BuildConfig
import com.nkls.nekovideo.R

private data class ChangelogEntry(
    val icon: ImageVector,
    @StringRes val title: Int,
    @StringRes val description: Int
)

private val changelogInlineIcons = mapOf(
    "playlist_play" to Icons.Default.PlaylistPlay,
    "shuffle" to Icons.Default.Shuffle
)

private val changelogEntries = listOf(
    ChangelogEntry(
        Icons.Default.Shuffle,
        R.string.changelog_playlist_shuffle_title,
        R.string.changelog_playlist_shuffle_description
    ),
    ChangelogEntry(
        Icons.Default.VisibilityOff,
        R.string.changelog_hidden_items_title,
        R.string.changelog_hidden_items_description
    ),
    ChangelogEntry(
        Icons.Default.FolderOpen,
        R.string.changelog_folder_visibility_title,
        R.string.changelog_folder_visibility_description
    ),
    ChangelogEntry(
        Icons.Default.Image,
        R.string.changelog_folder_previews_title,
        R.string.changelog_folder_previews_description
    ),
    ChangelogEntry(
        Icons.Default.Refresh,
        R.string.changelog_library_refresh_title,
        R.string.changelog_library_refresh_description
    ),
    ChangelogEntry(
        Icons.Default.Apps,
        R.string.changelog_compact_actions_title,
        R.string.changelog_compact_actions_description
    ),
    ChangelogEntry(
        Icons.Default.Lock,
        R.string.changelog_private_access_guide_title,
        R.string.changelog_private_access_guide_description
    )
)

@Composable
fun ChangelogSettingsScreen() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().fillMaxHeight(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.changelog_latest_title, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() }
                )
            }

            items(changelogEntries, key = { it.title }) { entry ->
                ChangelogCard(entry)
            }
        }
    }
}

@Composable
private fun ChangelogCard(entry: ChangelogEntry) {
    val colors = MaterialTheme.colorScheme
    val resources = LocalContext.current.resources
    val configuration = LocalConfiguration.current
    val description = remember(resources, configuration, entry.description, colors.primary) {
        resources.getText(entry.description).toChangelogText(colors.primary)
    }
    val inlineIcons = remember(colors.primary) {
        changelogInlineIcons.mapValues { (_, icon) ->
            InlineTextContent(
                Placeholder(1.4.em, 1.4.em, PlaceholderVerticalAlign.TextCenter)
            ) {
                Icon(
                    imageVector = icon,
                    // The annotated text provides the accessible name and text-only fallback.
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().padding(1.dp),
                    tint = colors.primary
                )
            }
        }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = colors.surfaceContainerHigh,
            contentColor = colors.onSurface
        ),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(colors.primary.copy(alpha = 0.14f), MaterialTheme.shapes.small),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = entry.icon,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = colors.primary
                    )
                }
                Text(
                    text = stringResource(entry.title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() }
                )
            }
            Text(
                text = description,
                inlineContent = inlineIcons,
                style = MaterialTheme.typography.bodyMedium,
                lineHeight = 21.sp,
                color = colors.onSurfaceVariant
            )
        }
    }
}

// Icon annotations keep translated alternate text, so style offsets and accessibility are preserved.
internal fun CharSequence.toChangelogText(primary: Color) = buildAnnotatedString {
    val source = this@toChangelogText.toString()
    val styled = this@toChangelogText as? Spanned
    if (styled == null) {
        append(source)
        return@buildAnnotatedString
    }
    val icons = styled.getSpans(0, styled.length, Annotation::class.java)
        .filter { it.key == "icon" && it.value in changelogInlineIcons }
        .sortedBy { styled.getSpanStart(it) }
    var cursor = 0
    icons.forEach { icon ->
        val start = styled.getSpanStart(icon)
        val end = styled.getSpanEnd(icon)
        if (start >= cursor && end > start) {
            append(source.substring(cursor, start))
            appendInlineContent(icon.value, alternateText = source.substring(start, end))
            cursor = end
        }
    }
    append(source.substring(cursor))
    styled.getSpans(0, styled.length, Any::class.java).forEach { span ->
        val style = when (span) {
            is StyleSpan -> SpanStyle(
                fontWeight = if (span.style and Typeface.BOLD != 0) FontWeight.Bold else null,
                fontStyle = if (span.style and Typeface.ITALIC != 0) FontStyle.Italic else null
            )
            is Annotation -> if (span.key == "emphasis" && span.value == "primary") {
                SpanStyle(color = primary)
            } else null
            else -> null
        }
        if (style != null) addStyle(style, styled.getSpanStart(span), styled.getSpanEnd(span))
    }
}
