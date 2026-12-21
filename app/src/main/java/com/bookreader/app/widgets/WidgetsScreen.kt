package com.bookreader.app.widgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bookreader.app.R
import com.bookreader.app.ui.BackHeader
import com.bookreader.app.ui.Heading
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.QuietButton
import com.bookreader.app.ui.Type

/** Each widget as it would look on the home screen now, with a button that puts it there. */
@Composable
fun WidgetsScreen(facts: suspend () -> WidgetFacts, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    val context = LocalContext.current
    val manager = AppWidgetManager.getInstance(context)
    BackHeader(stringResource(R.string.widgets), onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Text(stringResource(R.string.widgets_detail), Modifier.padding(bottom = 8.dp), color = Palette.quiet)
        Widget.entries.forEach { widget ->
            Heading(stringResource(widget.title), Modifier.padding(top = 20.dp))
            Text(stringResource(widget.detail), Modifier.padding(bottom = 10.dp), style = Type.small, color = Palette.quiet)
            val views by produceState<android.widget.RemoteViews?>(null, widget, Palette.theme) { value = widget.views(context, facts()) }
            val shown = views
            if (shown != null) AndroidView(
                // This window would swap in its own picture views, which widgets may not use.
                { FrameLayout(it.applicationContext) },
                Modifier.widthIn(max = if (widget == Widget.STREAK) 190.dp else 360.dp).fillMaxWidth().height(if (widget == Widget.STREAK) 170.dp else 140.dp).clearAndSetSemantics {},
            ) { frame ->
                frame.removeAllViews()
                frame.addView(shown.apply(context.applicationContext, frame))
                // A picture of the widget, not the widget: only the button below does something.
                frame.getChildAt(0).apply { setOnClickListener(null); isClickable = false }
            }
            if (manager?.isRequestPinAppWidgetSupported == true) QuietButton(stringResource(R.string.add_to_home), Modifier.fillMaxWidth().padding(top = 10.dp)) {
                manager.requestPinAppWidget(ComponentName(context, widget.provider), null, null)
            }
        }
        Text(stringResource(R.string.widgets_by_hand), Modifier.padding(vertical = 24.dp), style = Type.small, color = Palette.quiet)
    }
}
