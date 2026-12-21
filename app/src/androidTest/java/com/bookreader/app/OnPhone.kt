package com.bookreader.app

import android.app.Application
import androidx.test.platform.app.InstrumentationRegistry
import com.bookreader.app.data.BookDatabase
import java.io.File

/** These run in the ".debug" app, which has its own storage, so the reader's real library is never touched. */
val testApp: Application
    get() = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application).also { check(it.packageName.endsWith(".debug")) }

fun freshDatabase(): BookDatabase {
    testApp.deleteDatabase("test.db")
    listOf("books", "covers").forEach { File(testApp.filesDir, it).deleteRecursively() }
    return BookDatabase.open(testApp, "test.db")
}
