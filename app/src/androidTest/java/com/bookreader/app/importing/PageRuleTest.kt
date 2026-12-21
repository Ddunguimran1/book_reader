package com.bookreader.app.importing

import android.annotation.SuppressLint
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bookreader.app.testApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS

@RunWith(AndroidJUnit4::class)
class PageRuleTest {
    @SuppressLint("SetJavaScriptEnabled")
    @Test
    fun `the reading engine may run and the book may not`() {
        val book = """<html><head><script src="own.js"></script></head><body onload="document.title+='ONLOAD'"><img src="none" onerror="document.title+='ONERROR'"/></body></html>"""
        // The engine adds its script to the page after the rule is in place.
        val page = withoutScripts(book.toByteArray()).toString(Charsets.UTF_8)
            .replace("</head>", """<script src="https://readium_assets/readium/scripts/readium-reflowable.js"></script></head>""")
        val said = mutableListOf<String>()
        val loaded = CountDownLatch(1)
        val answered = CountDownLatch(1)
        var answer = ""
        val main = InstrumentationRegistry.getInstrumentation()
        lateinit var web: WebView
        main.runOnMainSync {
            web = WebView(testApp).apply {
                settings.javaScriptEnabled = true
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(message: ConsoleMessage) = true.also { said += message.message() }
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                        val body = when {
                            request.url.host == "readium_assets" -> testApp.assets.open(request.url.path!!.drop(1))
                            request.url.path == "/own.js" -> "document.title+='OWNFILE'".byteInputStream()
                            request.url.path == "/page" -> page.byteInputStream()
                            else -> "".byteInputStream()
                        }
                        return WebResourceResponse(if (request.url.path == "/page") "text/html" else "text/javascript", "utf-8", body)
                    }
                    override fun onPageFinished(view: WebView, url: String) = loaded.countDown()
                }
                loadUrl("https://readium_package/page")
            }
        }
        assertTrue(loaded.await(20, SECONDS))
        main.runOnMainSync { web.evaluateJavascript("document.title + '|' + !!document.querySelector('meta[name=viewport]')") { answer = it; answered.countDown() } }
        assertTrue(answered.await(5, SECONDS))
        main.runOnMainSync { web.destroy() }
        assertEquals(said.joinToString("\n"), "\"|true\"", answer)
    }
}
