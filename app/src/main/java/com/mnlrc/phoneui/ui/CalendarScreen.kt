package com.mnlrc.phoneui.ui

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

@Composable
fun CalendarScreen(
    widgetId: Int,
    createWidgetView: (Int) -> AppWidgetHostView?,
    widgetProviders: () -> List<AppWidgetProviderInfo>,
    onPickWidget: (AppWidgetProviderInfo) -> Unit,
    onResetWidget: () -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    var confirmChange by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 16.dp)) {
            if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
                Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("No calendar yet", color = Color(0xFF888888), fontSize = 16.sp)
                    TextButton(onClick = { picking = true }) {
                        Text("Set up calendar", color = Color.White, fontSize = 20.sp)
                    }
                }
            } else {
                HostedWidget(widgetId, createWidgetView)
            }
        }

        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            Text(
                "change widget",
                color = Color(0xFF444444),
                fontSize = 12.sp,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clickable { confirmChange = true }
                    .padding(12.dp),
            )
        }
    }

    if (confirmChange) {
        AlertDialog(
            onDismissRequest = { confirmChange = false },
            title = { Text("Calendar widget") },
            text = { Text("Pick another widget, or remove this one?") },
            confirmButton = {
                TextButton(onClick = { confirmChange = false; picking = true }) { Text("Pick another") }
            },
            dismissButton = {
                TextButton(onClick = { confirmChange = false; onResetWidget() }) { Text("Remove") }
            },
        )
    }

    if (picking) {
        val providers = remember { widgetProviders() }
        val context = LocalContext.current
        val pm = context.packageManager
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Choose a calendar widget") },
            text = {
                if (providers.isEmpty()) {
                    Text("No widgets found. Is Samsung Calendar installed?")
                } else {
                    LazyColumn {
                        items(providers, key = { it.provider.flattenToString() }) { info ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { picking = false; onPickWidget(info) }
                                    .padding(vertical = 12.dp),
                            ) {
                                Text(info.loadLabel(pm), fontSize = 17.sp)
                                Text(
                                    "${info.minWidth}×${info.minHeight}px · ${info.provider.packageName}",
                                    fontSize = 12.sp,
                                    color = Color(0xFF888888),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun HostedWidget(widgetId: Int, createWidgetView: (Int) -> AppWidgetHostView?) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val widthDp = maxWidth.value
        val heightDp = maxHeight.value
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                // A container lets us swap the widget view when the ID changes.
                FrameLayout(ctx)
            },
            update = { container ->
                val current = container.getChildAt(0) as? AppWidgetHostView
                val view = if (current?.appWidgetId == widgetId) current else {
                    container.removeAllViews()
                    createWidgetView(widgetId)?.also {
                        container.addView(
                            it,
                            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
                        )
                    }
                }
                // Tell the widget how much room it has, so it picks its large layout.
                view?.let { tellSize(it, widthDp, heightDp) }
            },
        )
    }
}

private fun tellSize(view: AppWidgetHostView, widthDp: Float, heightDp: Float) {
    val w = widthDp.toInt()
    val h = heightDp.toInt()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        view.updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp, heightDp)))
    } else {
        @Suppress("DEPRECATION")
        view.updateAppWidgetSize(null, w, h, w, h)
    }
}
