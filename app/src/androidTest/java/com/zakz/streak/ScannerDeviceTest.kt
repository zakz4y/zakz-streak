package com.zakz.streak

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ScannerDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun databaseSurvivesReopenAndMergesOrReplaces() = runBlocking {
        val name = "scan-test.db"
        fun open() = Room.databaseBuilder(context, FriendsDb::class.java, name).build()
        context.deleteDatabase(name)
        val db = open()
        val group = Friend("group:oak", "Oak")
        db.friends().save(listOf(Friend("pine"), Friend("oak"), group), false)
        db.close()
        val second = open()
        try {
            val dao = second.friends()
            assertEquals(3, dao.observe().first().size)
            assertTrue(dao.observe().first().first().isGroup)
            assertNull(dao.observe().first().first().username)
            dao.save(listOf(Friend("oak", "Oak Tree"), Friend("maple")), false)
            assertEquals(listOf(group, Friend("maple"), Friend("oak", "Oak Tree"), Friend("pine")), dao.observe().first())
            dao.save(listOf(Friend("elm")), true)
            assertEquals(listOf(Friend("elm")), dao.observe().first())
            dao.clear()
            assertTrue(dao.observe().first().isEmpty())
        } finally {
            second.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun realWebViewScrollsWithoutUsingPreviewOrGuessingNames() {
        val script = context.assets.open("scan.js").bufferedReader().use { it.readText() }
        val html = """
            <style>li {height:70px} #list {height:100px;overflow-y:auto}</style>
            <a href="/@outside">Outside</a>
            <ul data-e2e="chat-list" id="list">
              <li data-e2e="chat-list-item"><a href="/@One"><b class="Nickname">Satu</b></a></li>
              <li data-e2e="chat-list-item"><b class="Nickname">Dua</b><a href="/@preview">Preview</a></li>
              <li data-e2e="chat-list-item"><span class="UniqueId">@two</span></li>
              <li data-e2e="chat-list-item"><b class="Nickname">@not_a_handle</b></li>
              <li data-e2e="chat-list-item"><span class="UniqueId">three</span></li>
            </ul>
        """.trimIndent()
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            val ready = CompletableDeferred<Unit>()
            lateinit var web: WebView
            activity.onActivity { host ->
                web = WebView(host)
                web.settings.javaScriptEnabled = true
                web.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) { ready.complete(Unit) }
                }
                host.setContentView(web)
                web.loadDataWithBaseURL("https://example.invalid/messages", html, "text/html", "utf-8", null)
            }
            runBlocking {
                withTimeout(15000) {
                    ready.await()
                    suspend fun read(mode: String): JSONObject {
                        delay(150)
                        val answer = CompletableDeferred<String>()
                        activity.onActivity { web.evaluateJavascript("$script\n('$mode')") { answer.complete(it) } }
                        return JSONObject(answer.await())
                    }
                    assertEquals("messages", read("reset").getString("source"))
                    val found = linkedSetOf<String>()
                    var bottom = false
                    repeat(8) {
                        val scan = read("messages")
                        val rows = scan.getJSONArray("items")
                        for (i in 0 until rows.length()) found.add(rows.getJSONObject(i).getString("username"))
                        if (scan.getBoolean("bottom")) bottom = true
                    }
                    assertTrue(bottom)
                    assertEquals(setOf("one", "two", "three"), found)

                    activity.onActivity {
                        web.evaluateJavascript("""
                            document.body.innerHTML = `
                                <div role="dialog"><ul>
                                <li><span class="Nickname">Ayu</span><p>@ayu.1</p></li>
                                <li><span class="Nickname"><span>@fake</span></span></li>
                                <li><a href="/@first">A</a><a href="/@second">B</a></li>
                                <li><a href="/@ayu.2">Ayu</a></li>
                                </ul></div>`
                        """.trimIndent(), null)
                    }
                    assertEquals("people", read("reset").getString("source"))
                    val people = read("people")
                    val rows = people.getJSONArray("items")
                    assertEquals(2, rows.length())
                    assertEquals("ayu.1", rows.getJSONObject(0).getString("username"))
                    assertEquals("ayu.2", rows.getJSONObject(1).getString("username"))
                    assertEquals(2, people.getInt("skipped"))
                }
            }
            activity.onActivity { host ->
                host.setContentView(android.view.View(host))
                web.destroy()
            }
        }
    }
}
