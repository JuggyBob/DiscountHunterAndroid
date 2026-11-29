package com.discounthunter.android.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.discounthunter.android.R
import com.discounthunter.android.ui.theme.AppFont
import com.discounthunter.android.update.ReleaseNotesFormatter

/**
 * Renders a release body from the limited Markdown subset.
 *
 * Shared by the About dialog and the "update available" prompt so both show the same notes: one
 * parser, one set of styles, one place to fix if the format changes. It scrolls with its host, so a
 * long changelog never pushes the buttons off screen. Links are deliberately not clickable.
 */
@Composable
internal fun ReleaseNotes(body: String) {
    val lines = remember(body) { ReleaseNotesFormatter.parse(body) }
    if (lines.isEmpty()) {
        Text(
            text = stringResource(R.string.about_no_notes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Column {
        for (line in lines) {
            when (line.style) {
                ReleaseNotesFormatter.Style.RULE -> {
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(8.dp))
                }

                ReleaseNotesFormatter.Style.HEADING -> {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = inline(line.text),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(2.dp))
                }

                ReleaseNotesFormatter.Style.SUBHEADING -> {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = inline(line.text),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }

                ReleaseNotesFormatter.Style.BULLET -> {
                    Row(modifier = Modifier.padding(bottom = 4.dp)) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = inline(line.text),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                ReleaseNotesFormatter.Style.TEXT -> {
                    Text(
                        text = inline(line.text),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

/**
 * Applies the inline styles to one line of text.
 *
 * The parsing lives in [ReleaseNotesFormatter], so it can be tested without a Compose runtime; this
 * only turns the segments into a styled string.
 */
@Composable
internal fun inline(text: String): AnnotatedString {
    val segments = remember(text) { ReleaseNotesFormatter.inline(text) }
    return buildAnnotatedString {
        for (segment in segments) {
            withStyle(
                SpanStyle(
                    fontWeight = if (segment.bold) FontWeight.Bold else null,
                    fontStyle = if (segment.italic) FontStyle.Italic else null,
                    fontFamily = if (segment.code) AppFont.JETBRAINS_MONO.family else null,
                ),
            ) {
                append(segment.text)
            }
        }
    }
}
