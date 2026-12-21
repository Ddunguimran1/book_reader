package com.bookreader.app.importing

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.bookreader.app.MainActivity
import com.bookreader.app.R
import com.bookreader.app.app
import com.bookreader.app.reader.ReaderActivity
import com.bookreader.app.ui.BookReaderTheme
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.PrimaryButton
import com.bookreader.app.ui.Type
import kotlinx.coroutines.launch

/** Opens a book another app hands over: a tapped download, an attachment, or something shared. It joins the library. */
class OpenActivity : AppCompatActivity() {
    private var problem by mutableStateOf<SkipReason?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            BookReaderTheme {
                Column(Modifier.fillMaxSize().background(Palette.bg).padding(32.dp), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    when (val reason = problem) {
                        null -> {
                            CircularProgressIndicator(color = Palette.accent)
                            Text(stringResource(R.string.opening_book), color = Palette.quiet)
                        }
                        else -> {
                            Text(stringResource(R.string.cannot_open), style = Type.heading, textAlign = TextAlign.Center)
                            Text(stringResource(reason.words).substringAfter(": ").replaceFirstChar(Char::uppercase), color = Palette.quiet, textAlign = TextAlign.Center)
                            PrimaryButton(stringResource(R.string.close), onClick = ::finish)
                        }
                    }
                }
            }
        }
        val uri = bookIn(intent)
        if (uri == null) { problem = SkipReason.UNREADABLE; return }
        lifecycleScope.launch {
            when (val found = app.importer.bring(uri)) {
                is Brought.Here -> {
                    // On top of our own library, so Back leads there as from any other book.
                    val library = Intent(this@OpenActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    startActivities(arrayOf(library, ReaderActivity.intent(this@OpenActivity, found.book)))
                    finish()
                }
                is Brought.Not -> problem = found.reason
            }
        }
    }
}

/** Only what another app offers through Android's sharing; a bare path could point into this app's own storage. */
internal fun bookIn(intent: Intent): Uri? =
    (if (intent.action == Intent.ACTION_SEND) IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) else intent.data)?.takeIf { it.scheme == "content" }
