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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Subtitles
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
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nkls.nekovideo.BuildConfig
import com.nkls.nekovideo.R

private data class ChangelogEntry(
    val icon: ImageVector,
    @StringRes val title: Int,
    @StringRes val description: Int
)

private val changelogEntries = listOf(
    ChangelogEntry(
        Icons.Default.FolderOpen,
        R.string.changelog_tag_folder_filter_title,
        R.string.changelog_tag_folder_filter_description
    ),
    ChangelogEntry(
        Icons.Default.LocalOffer,
        R.string.changelog_tag_preview_controls_title,
        R.string.changelog_tag_preview_controls_description
    ),
    ChangelogEntry(
        Icons.Default.Share,
        R.string.changelog_open_shared_video_title,
        R.string.changelog_open_shared_video_description
    ),
    ChangelogEntry(
        Icons.Default.Cast,
        R.string.changelog_cast_resume_and_pip_title,
        R.string.changelog_cast_resume_and_pip_description
    ),
    ChangelogEntry(
        Icons.Default.Subtitles,
        R.string.changelog_adaptive_track_dialog_title,
        R.string.changelog_adaptive_track_dialog_description
    ),
    ChangelogEntry(
        Icons.Default.Schedule,
        R.string.changelog_long_video_duration_title,
        R.string.changelog_long_video_duration_description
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
                style = MaterialTheme.typography.bodyMedium,
                lineHeight = 21.sp,
                color = colors.onSurfaceVariant
            )
        }
    }
}

// Android string resources carry <b>, <i> and <annotation emphasis="primary"> through localization.
private fun CharSequence.toChangelogText(primary: Color) = buildAnnotatedString {
    append(this@toChangelogText.toString())
    val styled = this@toChangelogText as? Spanned ?: return@buildAnnotatedString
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
