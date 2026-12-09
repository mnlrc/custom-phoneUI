package com.mnlrc.phoneui.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mnlrc.phoneui.data.AppEntry
import com.mnlrc.phoneui.data.LocalInk

/**
 * Pick one app (or the default) in the launcher's style: a centered list of names, the current
 * choice lit. [onPick] gets the flattened component, or null for the default.
 */
@Composable
fun AppPickerSheet(
    title: String,
    apps: List<AppEntry>,
    selected: String?,
    defaultLabel: String,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val ink = LocalInk.current
    FullSheet(onDismiss) { sheet ->
        Spacer(Modifier.height(64.dp))
        Staggered(sheet.progress, 0, 6, sheet.rise) {
            Text(title, color = ink, fontSize = ts(40f), fontWeight = FontWeight.Thin, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(24.dp))
        val rows = listOf<Pair<String?, String>>(null to defaultLabel) + apps.map { it.component.flattenToString() to it.label }
        rows.forEachIndexed { i, (component, label) ->
            // Only the first rows cascade in; the rest are below the fold anyway.
            Staggered(sheet.progress, (i + 1).coerceAtMost(5), 6, sheet.rise) {
                Text(
                    label,
                    color = if (component == selected) ink else SheetSoft.copy(alpha = 0.7f),
                    fontSize = ts(22f),
                    fontWeight = if (component == selected) FontWeight.Normal else FontWeight.Light,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(interactionSource = null, indication = null) {
                            sheet.close { onPick(component) }
                        }
                        .padding(vertical = 9.dp),
                )
            }
        }
        Spacer(Modifier.height(40.dp))
    }
}
