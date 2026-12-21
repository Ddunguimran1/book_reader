package com.bookreader.app.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.bookreader.app.R
import com.bookreader.app.data.AppSettings
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.Type
import kotlinx.coroutines.delay
import java.time.LocalTime

private const val EVENING = 19
private const val MORNING = 6

/** How warm the page is now, from 0 to 1. */
fun AppSettings.warmthAt(hour: Int): Float = if (!warmEvenings || hour >= EVENING || hour < MORNING) warmth else 0f

/** Lies over everything and lets every touch through. A dark page needs less, or its black would turn brown. */
fun warmTint(warmth: Float, light: Boolean) = Color(0xFFFF8F1F).copy(alpha = warmth.coerceIn(0f, 1f) * if (light) 0.34f else 0.14f)

@Composable
fun EyeComfort(settings: AppSettings, light: Boolean) = Box(Modifier.fillMaxSize()) {
    val owner = LocalLifecycleOwner.current
    var hour by remember { mutableStateOf(LocalTime.now().hour) }
    var resting by remember { mutableStateOf(false) }
    LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { hour = LocalTime.now().hour; delay(60_000) } } }
    LaunchedEffect(owner, settings.breakEvery) {
        resting = false
        // Putting the book down is a rest of its own, so the count starts again.
        if (settings.breakEvery > 0) owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) { resting = false; delay(settings.breakEvery * 60_000L); resting = true; delay(20_000) }
        }
    }
    val warmth = settings.warmthAt(hour)
    if (warmth > 0) Box(Modifier.fillMaxSize().background(warmTint(warmth, light)))
    if (resting) Column(
        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).widthIn(max = 480.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Palette.raised)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.close)) { resting = false }.semantics { liveRegion = LiveRegionMode.Polite }.padding(18.dp),
    ) {
        Text(stringResource(R.string.rest_eyes), style = Type.strong)
        Text(pluralStringResource(R.plurals.rest_eyes_detail, settings.breakEvery, settings.breakEvery), style = Type.small, color = Palette.quiet)
    }
}
