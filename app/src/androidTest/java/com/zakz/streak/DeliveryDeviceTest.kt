package com.zakz.streak

import android.annotation.SuppressLint
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.core.app.ActivityScenario
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.coroutines.resume

class DeliveryDeviceTest {
    private val plan = Delivery.create("Halo 🔥 ' \" 👋", RecipientSelection(listOf(
        Friend("src", "Nama", selected = true, isSource = true),
        Friend("target", "Nama", selected = true),
        Friend("group:tim", "Tim", selected = true),
    )))
    private val document = """
        <!doctype html><meta charset="utf-8">
        <main data-e2e="dm-new-chatbox">
          <header><div>Nama</div><span id="user">@src</span></header>
          <div role="log">@target</div>
          <div data-e2e="dm-new-chat_bottom"><textarea id="draft"></textarea>
          <button data-e2e="message-send-button" onclick="window.sends++">Kirim</button></div>
        </main>
        <div id="picker" role="dialog" aria-label="Teruskan" data-max-recipients="2" data-selected-count="0" hidden>
          <div data-e2e="forward-message-preview" id="preview"></div>
          <label><div>Nama</div><div>@other</div><input type="checkbox" id="other"></label>
          <label><div>Nama</div><div>@target</div><input type="checkbox" id="target"></label>
          <label data-type="group"><div>Tim</div><div>5 anggota</div><input type="checkbox" id="team"></label>
          <button data-e2e="forward-send-button" onclick="window.forwards++">Teruskan</button>
        </div>
        <script>
          window.sends=window.forwards=0;
          preview.textContent = "Halo 🔥 ' \" 👋";
          picker.addEventListener('change',()=>picker.dataset.selectedCount=picker.querySelectorAll(':checked').length);
        </script>
    """.trimIndent()

    private suspend fun WebView.js(script: String) = suspendCancellableCoroutine<String> { c ->
        evaluateJavascript(script) { if (c.isActive) c.resume(it) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun fixture(test: suspend (WebView, DeliveryStore, DeliveryBridge) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            val ready = CompletableDeferred<Unit>()
            lateinit var web: WebView
            val file = "test-delivery"
            activity.onActivity { host ->
                host.deleteSharedPreferences(file)
                web = WebView(host)
                web.settings.blockNetworkLoads = true
                web.settings.javaScriptEnabled = true
                web.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) { ready.complete(Unit) }
                }
                host.setContentView(web)
                web.loadDataWithBaseURL(TikTokSite.MESSAGES, document, "text/html", "utf-8", TikTokSite.MESSAGES)
            }
            try {
                runBlocking {
                    withTimeout(25000) {
                        ready.await()
                        withContext(Dispatchers.Main) {
                            delay(300)
                            test(web, DeliveryStore(web.context, file), DeliveryBridge.attach(web) { true })
                        }
                    }
                }
            } finally {
                activity.onActivity { host ->
                    host.setContentView(View(host))
                    web.destroy()
                    host.deleteSharedPreferences(file)
                }
            }
        }
    }

    @Test fun oneClickThenUncertainStatusSurvivesReopenAndBlocksReplay() = fixture { web, store, bridge ->
        store.replace(null, plan)
        bridge.prepare(plan, plan.next())
        assertEquals("true", web.js("draft.value === preview.textContent"))
        assertEquals("0", web.js("window.sends"))
        val pending = bridge.send(plan, plan.next(), store)
        assertEquals("1", web.js("window.sends"))
        assertEquals(1, pending.pending.size)
        assertEquals(pending, DeliveryStore(web.context, "test-delivery").load())
        assertTrue(runCatching { bridge.send(plan, plan.next(), store) }.isFailure)
        assertEquals("1", web.js("window.sends"))
        val forward = pending.resolve(setOf("src"), true)
        store.replace(pending, forward)
        web.js("picker.hidden=false")
        bridge.prepare(forward, forward.next())
        assertEquals("true", web.js("target.checked && team.checked && !other.checked"))
        assertEquals("0", web.js("window.forwards"))
        val next = bridge.send(forward, forward.next(), store)
        assertEquals("1", web.js("window.forwards"))
        assertEquals(2, next.pending.size)
        assertEquals("1", web.js("window.sends"))
    }

    @Test fun sourceChangesEditorDraftsAndDisabledControlsPreventSending() = fixture { web, store, bridge ->
        store.replace(null, plan)
        web.js("draft.value='draft'")
        assertTrue(runCatching { bridge.prepare(plan, plan.next()) }.exceptionOrNull() is RejectedAction)
        assertEquals("\"draft\"", web.js("draft.value"))
        web.js("draft.value=''")
        bridge.prepare(plan, plan.next())
        web.js("user.innerText='@different'")
        assertTrue(runCatching { bridge.send(plan, plan.next(), store) }.exceptionOrNull() is RejectedAction)
        web.js("user.innerText='@src';document.querySelector('button').disabled=true")
        assertTrue(runCatching { bridge.send(plan, plan.next(), store) }.exceptionOrNull() is RejectedAction)
        assertEquals(plan, store.load())
        assertEquals("0", web.js("window.sends"))
    }

    @Test fun refusesExtraSelectionsSmallerLimitsAndWrongPreview() = fixture { web, store, bridge ->
        val forward = plan.reserve(plan.next()).resolve(setOf("src"), true)
        store.replace(null, forward)
        web.js("picker.hidden=false;picker.dataset.maxRecipients=1")
        suspend fun blocked() {
            assertTrue(runCatching { bridge.prepare(forward, forward.next()) }.exceptionOrNull() is RejectedAction)
            assertEquals("0", web.js("forwards"))
        }
        blocked()
        web.js("picker.dataset.maxRecipients=2;other.click()")
        blocked()
        web.js("other.click();preview.innerText='wrong'")
        blocked()
        assertEquals("false", web.js("target.checked || team.checked"))
        web.js("preview.remove()")
        blocked()
        assertEquals(forward, store.load())
    }

    @Test fun contentEditableAcceptsLiteralEmojiAndMarkup() = fixture { web, store, bridge ->
        val data = plan.copy(text = "🔥 <b>Halo</b> \" ' ; window.sends++")
        store.replace(null, data)
        web.js("""draft.outerHTML='<div id="edit" style="height:40px" contenteditable="true"></div>'""")
        bridge.prepare(data, data.next())
        assertEquals("true", web.js("edit.innerText.includes('🔥') && !edit.querySelector('b')"))
        assertEquals("0", web.js("window.sends"))
    }
}
