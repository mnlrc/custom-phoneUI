package com.mnlrc.phoneui.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mnlrc.phoneui.data.AppEntry
import com.mnlrc.phoneui.data.LocalInk
import com.mnlrc.phoneui.data.UiSettings

/**
 * Long-press on an app in the list: App info, Add to home (or Remove from home), Uninstall.
 * When home is full, "Add to home" is greyed out with the reason underneath.
 */
@Composable
fun AppMenu(
    app: AppEntry,
    onHome: Boolean,
    homeCount: Int,
    onToggleHome: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val ink = LocalInk.current
    val pkg = app.component.packageName
    val full = !onHome && homeCount >= UiSettings.maxApps
    Dialog(onDismissRequest = onDismiss) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(max = 320.dp)
                .background(Color(0xFF0E0E0E), RoundedCornerShape(24.dp))
                .padding(vertical = 22.dp, horizontal = 20.dp),
        ) {
            Text(app.label, color = ink, fontSize = 24.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center)
            Spacer(Modifier.height(14.dp))
            MenuLine("App info", ink) {
                onDismiss()
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
            MenuLine(
                if (onHome) "Remove from home" else "Add to home",
                if (full) Color(0xFF444444) else ink,
                enabled = !full,
            ) { onDismiss(); onToggleHome() }
            if (full) {
                Text(
                    "Home is full (${UiSettings.maxApps} of ${UiSettings.maxApps}). Remove an app from home first, " +
                        "or allow more in Settings › Home apps › How many.",
                    color = Color(0xFF6A6A6A),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp),
                )
            }
            MenuLine("Uninstall", ink) {
                onDismiss()
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuLine(text: String, color: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text,
        color = color,
        fontSize = 18.sp,
        fontWeight = FontWeight.Light,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, interactionSource = null, indication = null, onClick = onClick)
            .padding(vertical = 12.dp),
    )
}
