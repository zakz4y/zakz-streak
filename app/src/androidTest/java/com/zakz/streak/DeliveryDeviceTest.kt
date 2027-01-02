package com.zakz.streak

import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.platform.ComposeView
import androidx.compose.material3.MaterialTheme
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.coroutines.resume

class DeliveryDeviceTest {
    private val plan = Delivery.create("Halo 🔥 ' \" 👋", RecipientSelection(listOf(
        Friend("src", "Nama", selected = true),
    )))
    private val document = """
        <!doctype html><meta charset="utf-8">
        <style>body{height:5000px}aside{height:120px;overflow:auto;width:110px;float:left}
        main{margin-left:120px}header{height:64px}#list div{height:60px}</style>
        <aside id="list" data-e2e="chat-list">
          <div data-e2e="dm-new-conversation-item" onclick="user.innerText='@src'">Nama</div>
        </aside>
        <main data-e2e="dm-new-chatbox">
          <header><div>Nama</div><span id="user">@src</span></header>
          <div role="log" id="historyList"></div>
          <div data-e2e="dm-new-chat_bottom"><textarea id="draft"></textarea>
          <button data-e2e="message-send-button" onclick="sendText()">Kirim</button></div>
        </main>
        <script>
          window.sends=0; window.statusCode='sent';
          for (let i=0;i<80;i++) list.insertAdjacentHTML('beforeend','<div data-e2e="dm-new-conversation-item">Item '+i+'</div>');
          function sendText(){
            window.sends++;
            const node=document.createElement('div');
            node.dataset.e2e='message-item';
            node.dataset.sendStatus=statusCode;
            node.innerText=draft.value;
            historyList.appendChild(node);
            draft.value='';
          }
        </script>
    """.trimIndent()

    private suspend fun WebView.js(script: String) = suspendCancellableCoroutine<String> { c ->
        evaluateJavascript(script) { if (c.isActive) c.resume(it) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun fixture(timeout: Long = 40000L, test: suspend (WebView, DeliveryStore, DeliveryBridge) -> Unit) {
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
                    withTimeout(timeout) {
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

    private suspend fun runPlan(store: DeliveryStore, bridge: DeliveryBridge, data: Delivery = plan): Delivery {
        store.replace(null, data)
        QueueRunner(store, bridge, { true }, {}, {}).run(data)
        return requireNotNull(store.load())
    }

    private val groupPlan = Delivery.create("uji", RecipientSelection(listOf(
        Friend("group:tim uji 🔥", "Tim Uji 🔥", selected = true)
    )))

    @Test fun verifiesUnmarkedGroupOnTheSameProfileUsedByScan() = fixture { web, store, bridge ->
        web.js("""
            list.firstElementChild.textContent='Tim Uji 🔥';
            list.firstElementChild.onclick=()=>{
                document.querySelector('header').outerHTML='<div role="link" style="height:72px">'+
                    '<img width="32" height="32"><div>Tim Uji 🔥</div><small>6 anggota</small></div>';
            };
        """.trimIndent())
        val report = runPlan(store, bridge, groupPlan)
        assertTrue(report.log.toString(), report.complete)
        assertEquals("1", web.js("sends"))
        val data = ScanPage.attach(web) { true }.read("diagnose")
        assertTrue(data.getBoolean("groupVerified"))
        assertTrue(data.getInt("polls") >= 5)
        assertFalse(data.toString().contains("Tim Uji"))
    }

    @Test fun unverifiedGroupNeverUsesAMemberCountInHistory() = fixture { web, store, bridge ->
        web.js("""
            list.firstElementChild.textContent='Tim Uji 🔥';
            list.firstElementChild.onclick=()=>{};
            document.querySelector('header').innerHTML='<div>Tim Uji 🔥</div><small hidden>6 anggota</small>';
            historyList.innerHTML='<header>Tim Uji 🔥<span>9 members</span></header>';
        """.trimIndent())
        val report = runPlan(store, bridge, groupPlan)
        assertEquals(Outcome.NOT_SENT, report.blocked?.outcome)
        assertEquals("true", web.js("sends===0 && draft.value===''"))
    }

    @Test fun oldIdentityPauseMigratesWithoutChangingCompletedContacts() = fixture { _, store, _ ->
        val old = """{"text":"x","targets":[{"key":"a","label":"A","outcome":"sent"},
            {"key":"group:tim","label":"Tim","outcome":"needs_retry","note":"Identitas chat tidak dapat dipastikan."}]}"""
        store.prefs.edit().putString("session", old).apply()
        val existing = store.load()!!
        assertEquals(Outcome.NOT_SENT, existing.blocked?.outcome)
        val retry = existing.update("group:tim", Outcome.PENDING, "ulang")
        store.replace(existing, retry)
        assertEquals(1, store.load()!!.sent)
        assertEquals("group:tim", store.load()!!.next?.key)
    }

    @Test fun sendAndVerifyNewOutgoingReceipt() = fixture { web, store, bridge ->
        val report = runPlan(store, bridge)
        assertTrue(report.log.toString(), report.complete)
        assertEquals("1", web.js("sends"))
        assertEquals(report, DeliveryStore(web.context, "test-delivery").load())
        assertTrue(runCatching { QueueRunner(store, bridge, { true }, {}, {}).run(plan) }.isFailure)
        assertEquals("1", web.js("sends"))
    }

    @Test fun shortMessageWithoutStatusAndWithTimestampAdvancesOnce() = fixture { web, store, bridge ->
        web.js("""
            historyList.className='css-example-DivMessageContent';
            historyList.parentElement.className='DivMessageContent';
            historyList.innerHTML='<div data-e2e="message-item" data-is-self="true">p</div>';
            document.querySelector('button').onclick=()=>{
                sends++;
                historyList.insertAdjacentHTML('beforeend',
                    '<div data-e2e="message-item" data-is-self="true"><span>p</span><time>23:10</time></div>');
                draft.value='';
            };
        """.trimIndent())
        val report = runPlan(store, bridge, plan.copy(messages = listOf("p")))
        assertTrue(report.log.toString(), report.complete)
        assertEquals(OUTGOING_NOTE, report.targets.single().note)
        assertEquals("1", web.js("sends"))
    }

    @Test fun rightBubbleWithoutAttributesSurvivesEditorReplacement() = fixture { web, store, bridge ->
        web.js("""
            document.querySelector('button').onclick=()=>{
                sends++;
                historyList.insertAdjacentHTML('beforeend',
                    '<div class="DivMessageItem"><div class="DivMessageBubble" style="margin-left:auto;width:32px">p</div></div>');
                draft.outerHTML='<textarea id="draft"></textarea>';
            };
        """.trimIndent())
        val report = runPlan(store, bridge, plan.copy(messages = listOf("p")))
        assertTrue(report.log.toString(), report.complete)
        assertEquals(OUTGOING_NOTE, report.targets.single().note)
        assertEquals("1", web.js("sends"))
    }

    @Test fun desktopDmWaitsForHistoryAndConfirmsOnlyTheNewOutgoingRow() = fixture { web, store, bridge ->
        web.js("""
            historyList.dataset.e2e='dm-new-message-list';
            historyList.style='display:flex;flex-direction:column-reverse';
            historyList.innerHTML='<div id="timeline" style="height:96px;overflow-y:auto"></div>';
            window.appendDm=direction=>{
                timeline.insertAdjacentHTML('beforeend',
                    '<div data-e2e="dm-new-chat-item"><div data-area style="display:flex;flex-direction:'+direction+'">'+
                    '<div data-e2e="chat-avatar" style="width:20px;height:20px"></div>'+
                    '<div data-e2e="dm-new-message-text" style="margin:0 4px">p</div></div></div>');
            };
            for(let i=0;i<12;i++)appendDm('row-reverse');
            window.atBottom=false;
            draft.oninput=()=>atBottom=timeline.scrollHeight-timeline.clientHeight-timeline.scrollTop<3;
            document.querySelector('button').onclick=()=>{
                sends++;
                appendDm('row-reverse');
                timeline.scrollTop=timeline.scrollHeight;
                draft.value='';
            };
        """.trimIndent())
        val report = runPlan(store, bridge, plan.copy(messages = listOf("p")))
        assertTrue(report.log.toString(), report.complete)
        assertEquals(OUTGOING_NOTE, report.targets.single().note)
        assertEquals("true", web.js("atBottom && sends===1 && list.scrollTop===0 && scrollY===0"))
    }

    @Test fun desktopIncomingTextCannotConfirmASend() = fixture { web, store, bridge ->
        web.js("""
            historyList.dataset.e2e='dm-new-message-list';
            historyList.innerHTML='<div data-e2e="dm-new-chat-item">Earlier</div>';
            document.querySelector('button').onclick=()=>{
                sends++;
                historyList.insertAdjacentHTML('beforeend',
                    '<div data-e2e="dm-new-chat-item"><div data-area style="display:flex">'+
                    '<div data-e2e="chat-avatar" style="width:20px;height:20px"></div>'+
                    '<div data-e2e="dm-new-message-text">p</div></div></div>');
                draft.value='';
            };
        """.trimIndent())
        val report = runPlan(store, bridge, plan.copy(messages = listOf("p")))
        assertEquals(Outcome.NEEDS_RETRY, report.targets.single().outcome)
        assertEquals("1", web.js("sends"))
    }

    @Test fun incomingAndRecycledMessagesCannotConfirmAnEmptyDraft() = fixture { web, store, bridge ->
        web.js("""
            historyList.innerHTML='<div data-message-id="old" data-send-status="sent">p</div>';
            document.querySelector('button').onclick=()=>{
                sends++;
                historyList.innerHTML=historyList.innerHTML +
                    '<div data-e2e="message-bubble" data-is-self="false" style="margin-left:auto;width:32px">p</div>';
                draft.value='';
            };
        """.trimIndent())
        val report = runPlan(store, bridge, plan.copy(messages = listOf("p")))
        assertEquals(Outcome.NEEDS_RETRY, report.blocked?.outcome)
        assertEquals("1", web.js("sends"))
    }

    @Test fun remountingAnOldSentBubbleCannotAdvanceTheQueue() = fixture { web, store, bridge ->
        web.js("""
            historyList.innerHTML='<div data-e2e="message-item" data-send-status="sent">p</div>';
            document.querySelector('button').onclick=()=>{
                sends++;
                historyList.innerHTML=historyList.innerHTML;
                draft.value='';
            };
        """.trimIndent())
        val report = runPlan(store, bridge, plan.copy(messages = listOf("p")))
        assertEquals(Outcome.NEEDS_RETRY, report.blocked?.outcome)
        assertEquals(0, report.sent)
        assertEquals("1", web.js("sends"))
    }

    @Test fun newMessageAfterStableIdSurvivesHistoryRedrawAndBusyInput() = fixture { web, store, bridge ->
        web.js("""
            historyList.innerHTML='<div data-message-id="old" data-send-status="sent">p</div>';
            document.querySelector('button').onclick=()=>{
                sends++;
                draft.disabled=true;
                historyList.innerHTML=historyList.innerHTML +
                    '<div data-message-id="new" data-send-status="sent">p</div>';
                draft.value='';
                setTimeout(()=>draft.disabled=false,1150);
            };
        """.trimIndent())
        val report = runPlan(store, bridge, plan.copy(messages = listOf("p")))
        assertTrue(report.log.toString(), report.complete)
        assertEquals("1", web.js("sends"))
    }

    @Test fun delayedFailureOverridesAnOptimisticBubble() = fixture { web, store, bridge ->
        web.js("""
            document.querySelector('button').onclick=()=>{
                sends++;
                historyList.innerHTML='<div data-e2e="message-item" data-outgoing="true">p</div>';
                draft.value='';
                setTimeout(()=>historyList.firstElementChild.dataset.sendStatus='failed',1050);
            };
        """.trimIndent())
        val report = runPlan(store, bridge, plan.copy(messages = listOf("p")))
        assertEquals(Outcome.FAILED, report.blocked?.outcome)
        assertEquals("1", web.js("sends"))
    }

    @Test fun captchaAndLimitStopBeforeChangingDraft() = fixture { web, store, bridge ->
        web.js("document.body.insertAdjacentHTML('beforeend','<div role=alert id=captcha>Captcha</div>')")
        val blocked = runPlan(store, bridge)
        assertEquals(Outcome.NOT_SENT, blocked.blocked?.outcome)
        assertTrue(blocked.blocked!!.note.contains("verifikasi"))
        store.replace(blocked, null)
        web.js("captcha.outerHTML='<div role=alert>Too many requests</div>'")
        assertTrue(runPlan(store, bridge).blocked!!.note.contains("Batas"))
        assertEquals("true", web.js("sends===0 && draft.value===''"))
    }

    @Test fun wrongIdentityDraftAndDisabledButtonNeverSend() = fixture { web, store, bridge ->
        web.js("draft.value='existing'")
        val draft = runPlan(store, bridge)
        assertEquals("\"existing\"", web.js("draft.value"))
        assertNotNull(draft.blocked)
        web.js("draft.value='';document.querySelector('button').disabled=true")
        store.replace(draft, null)
        val disabled = runPlan(store, bridge)
        assertNotNull(disabled.blocked)
        web.js("document.querySelector('button').disabled=false;user.innerText='@other';list.remove()")
        store.replace(disabled, null)
        assertNotNull(runPlan(store, bridge).blocked)
        assertEquals("0", web.js("sends"))
    }

    @Test fun contentEditableAcceptsLiteralEmojiAndMarkup() = fixture { web, _, bridge ->
        val text = "🔥 <b>Halo</b> \" ' ; window.sends++"
        web.js("""draft.outerHTML='<div id="edit" style="height:40px" contenteditable="true"></div>'""")
        bridge.prepare(plan.next!!, text) {}
        assertEquals("true", web.js("edit.innerText.includes('🔥') && !edit.querySelector('b')"))
        web.js("user.innerText='@changed'")
        assertTrue(runCatching { bridge.submit(plan.next!!, text) }.isFailure)
        assertEquals("0", web.js("sends"))
    }

    @Test fun missingReceiptNeverRetriesOrAdvances() = fixture { web, store, bridge ->
        web.js("window.statusCode='sending'")
        val queued = plan.copy(targets = plan.targets + Destination("next", "Someone"))
        val report = runPlan(store, bridge, queued)
        assertEquals(Outcome.NEEDS_RETRY, report.targets.first().outcome)
        assertEquals(Outcome.PENDING, report.targets.last().outcome)
        assertNull(report.next)
        assertEquals("1", web.js("sends"))
    }

    @Test fun explicitFailurePausesAndCanBeRetriedOnlyManually() = fixture { web, store, bridge ->
        web.js("window.statusCode='failed'")
        val failed = runPlan(store, bridge)
        assertEquals(Outcome.FAILED, failed.blocked?.outcome)
        val retry = failed.update("src", Outcome.PENDING, "retry")
        store.replace(failed, retry)
        assertEquals("1", web.js("sends"))
        web.js("window.statusCode='sent'")
        QueueRunner(store, bridge, { true }, {}, {}).run(retry)
        assertTrue(store.load()!!.complete)
        assertEquals("2", web.js("sends"))
    }

    @Test fun layoutLockKeepsSidebarScrollableAndRestoresOriginalDocument() = fixture { web, _, bridge ->
        val script = web.context.assets.open("viewport.js").bufferedReader().use { it.readText() }
        web.js("$script\n(true)")
        web.js("scrollTo(0,400);list.scrollTop=360;user.innerText='@other'")
        delay(200)
        assertEquals("true", web.js("scrollY===0 && list.scrollTop===360 && document.documentElement.scrollHeight<=innerHeight+1"))
        bridge.prepare(plan.next!!, plan.messages.first()) {}
        assertEquals("true", web.js("scrollY===0 && list.scrollTop===0 && user.innerText==='@src'"))
        web.js("$script\n(false)")
        assertEquals("true", web.js("document.body.scrollHeight>=5000 && !document.documentElement.hasAttribute('data-zakz-lock')"))
    }

    @Test fun visibleContactKeepsItsPositionAndWaitsForReorderedList() = fixture { web, _, bridge ->
        web.js("""
            user.innerText='@other';
            list.style.height='420px';
            const target=list.firstElementChild;
            list.insertBefore(target, list.children[6]);
            window.moves=0; window.opened=0;
            list.onscroll=()=>moves++;
            target.onclick=()=>{
                opened++;
                user.innerText='@src';
                list.style.visibility='hidden';
                setTimeout(()=>{list.prepend(target);list.style.visibility='visible'},950);
            };
        """.trimIndent())
        bridge.prepare(plan.next!!, plan.messages.first()) {}
        assertEquals("true", web.js("opened===1 && moves===0 && list.scrollTop===0 && list.firstElementChild===target"))
        assertEquals("0", web.js("sends"))
    }

    @Test fun virtualListLoadsInStepsAndRechecksRowBeforeClick() = fixture { web, _, bridge ->
        web.js("""
            user.innerText='@other';
            list.style.height='420px';
            const target=list.firstElementChild;
            target.remove();
            window.maxJump=0; window.lastY=0; window.opened=0;
            list.onscroll=()=>{
                maxJump=Math.max(maxJump,Math.abs(list.scrollTop-lastY));
                lastY=list.scrollTop;
                if(lastY>=550 && !target.isConnected) list.children[12].replaceWith(target);
            };
            target.onclick=()=>{opened++; user.innerText='@src'};
        """.trimIndent())
        bridge.prepare(plan.next!!, plan.messages.first()) {}
        assertEquals("true", web.js("opened===1 && maxJump===280 && list.scrollTop===560"))
    }

    @Test fun diagnosticsDistinguishOffscreenRowsFromMissingRows() = fixture { web, _, _ ->
        val page = ScanPage.attach(web) { true }
        web.js("list.style.height='320px'; list.firstElementChild.style.marginTop='300px'")
        val sparse = page.read("diagnose")
        assertEquals(81, sparse.getInt("sidebarRows"))
        assertEquals(1, sparse.getInt("sidebarVisible"))
        assertTrue(sparse.getBoolean("sidebarBlank"))
        assertTrue(sparse.getInt("sidebarGap") >= 295)
        web.js("list.innerHTML=''")
        val empty = page.read("diagnose")
        assertEquals(0, empty.getInt("sidebarRows"))
        assertEquals(0, empty.getInt("sidebarVisible"))
    }

    @Test fun blankSidebarRechecksAtCurrentPositionBeforeOpening() = fixture { web, _, bridge ->
        web.js("""
            user.innerText='@other';
            list.style.height='320px';
            list.firstElementChild.style.marginTop='300px';
            window.refreshes=0;
            list.onscroll=()=>{
                refreshes++;
                list.firstElementChild.style.marginTop='0px';
            };
        """.trimIndent())
        bridge.prepare(plan.next!!, plan.messages.first()) {}
        assertEquals("true",web.js("refreshes===1 && user.innerText==='@src' && !list.scrollTop && !sends"))
    }

    @Test fun nestedIconAndLongLabelResolveOnceWithoutChoosingEmoji() = fixture { web, store, bridge ->
        web.js("""
            const outer = draft.parentElement;
            outer.querySelector('button').remove();
            draft.outerHTML='<div data-e2e="message-input-area"><textarea id="draft"></textarea></div>';
            window.wrong=0;
            outer.insertAdjacentHTML('beforeend',
                '<button aria-label="Emoji" onclick="wrong++"><svg></svg></button>' +
                '<button aria-label="Gambar" onclick="wrong++"><svg></svg></button>' +
                '<div role="button" aria-label="Send a message" onclick="sendText()"><svg data-e2e="message-send-button"></svg></div>');
        """.trimIndent())
        val report = ScanPage.attach(web) { true }.read("diagnose")
        assertEquals(1, report.getInt("sendButtons"))
        assertTrue(report.getBoolean("sendEnabled"))
        assertEquals("0", web.js("sends"))
        assertTrue(runPlan(store, bridge).complete)
        assertEquals("true", web.js("wrong===0 && sends===1"))
    }

    @Test fun hiddenSendIconDoesNotPromoteAnUnrelatedControl() = fixture { web, store, bridge ->
        web.js("""
            window.wrong=0;
            document.querySelector('button').outerHTML=
                '<button onclick="wrong++"><svg></svg><svg style="display:none" data-icon="send"></svg></button>' +
                '<div style="visibility:hidden" data-e2e="message-send-button" onclick="wrong++">Kirim</div>';
        """.trimIndent())
        val page = ScanPage.attach(web) { true }
        assertEquals(0, page.read("diagnose").getInt("sendButtons"))
        web.js("""
            draft.insertAdjacentHTML('afterend',
                '<div data-e2e="dm-new-chat_send" onclick="sendText()"><svg data-icon="paper-plane"></svg></div>');
        """.trimIndent())
        assertEquals(1, page.read("diagnose").getInt("sendButtons"))
        assertTrue(runPlan(store, bridge).complete)
        assertEquals("true", web.js("wrong===0 && sends===1"))
    }

    @Test fun delayedControlIsWaitedForWithoutDuplicatePasteOrClick() = fixture { web, store, bridge ->
        web.js("""
            window.pastes=0;
            document.querySelector('button').remove();
            draft.addEventListener('input',()=>{
                pastes++;
                setTimeout(()=>draft.insertAdjacentHTML('afterend',
                  '<button aria-label="Send a message" onclick="sendText()">→</button>'),1000);
            });
        """.trimIndent())
        val report = runPlan(store, bridge)
        assertTrue(report.log.toString(), report.complete)
        assertEquals("true", web.js("pastes===1 && sends===1"))
    }

    @Test fun distinctErrorsForUnknownIconsAmbiguityAndDisabledControls() = fixture { web, _, bridge ->
        val page = ScanPage.attach(web) { true }
        suspend fun blocked(count: Int, phrase: String) {
            val data = page.read("diagnose")
            assertEquals(count, data.getInt("sendButtons"))
            assertFalse(data.getBoolean("sendEnabled"))
            val error = runCatching { bridge.prepare(plan.next!!, plan.messages.first()) {} }.exceptionOrNull()
            assertTrue(error.toString(), error is RejectedAction && error.reason.contains(phrase))
            assertEquals("0", web.js("sends"))
        }
        web.js("""document.querySelector('button').outerHTML='<button aria-label="Emoji" onclick="sendText()"><svg></svg></button>'""")
        blocked(0, "belum ditemukan")
        web.js("""draft.insertAdjacentHTML('afterend','<button title="Kirim pesan" onclick="sendText()">→</button><button aria-label="Send" onclick="sendText()">→</button>')""")
        blocked(2, "beberapa kandidat")
        web.js("""document.querySelector('[title]').remove(); document.querySelector('[aria-label="Send"]').disabled=true""")
        blocked(1, "nonaktif")
    }

    @Test fun manualTouchLockPreservesConfirmedQueueActionAndDraft() = fixture { web, store, bridge ->
        val script = web.context.assets.open("viewport.js").bufferedReader().use { it.readText() }
        web.js("$script\n(false,true)")
        assertTrue(ScanPage.attach(web) { true }.read("diagnose").getBoolean("touchLocked"))
        assertTrue(runPlan(store, bridge).complete)
        assertEquals("1", web.js("sends"))
    }

    @Test fun migratePendingAndUncertain050Results() = fixture { _, store, _ ->
        val legacy = """{"text":"🔥","targets":[{"key":"src","label":"N","outcome":"SENT"},{"key":"b","label":"B","outcome":"CHECK"},{"key":"c","label":"C","outcome":"WAITING"}]}"""
        store.prefs.edit().putString("session", legacy).apply()
        val read = store.load()!!
        assertEquals(1, read.sent)
        assertEquals("b", read.blocked!!.key)
        assertNull(read.next)
        assertEquals("c", read.update("b", Outcome.SENT, "confirmed").next!!.key)
    }

    @Test fun navigationBeforeCommitLeavesCurrentContactBlocked() = fixture { web, store, bridge ->
        store.replace(null, plan)
        val run = CoroutineScope(currentCoroutineContext()).launch {
            QueueRunner(store, bridge, { true }, {}, {}).run(plan)
        }
        while (web.js("draft.value.length") == "0") delay(25)
        run.cancel(PageInterrupted("Halaman dimuat ulang"))
        run.join()
        assertEquals(Outcome.NOT_SENT, store.load()!!.blocked?.outcome)
        assertEquals("0", web.js("sends"))
    }

    @Test fun senderIsVerifiedAgainBeforeClick() = fixture { web, _, bridge ->
        assertTrue(runCatching { bridge.account() }.exceptionOrNull() is RejectedAction)
        web.js("""document.body.insertAdjacentHTML('beforeend','<a id="me" data-e2e="nav-profile" href="/@Owner">Me</a>')""")
        assertEquals("owner", bridge.account())
        val verified = DeliveryBridge.attach(web, "owner") { true }
        val row = plan.next!!
        verified.prepare(row, plan.messageFor(row)) {}
        web.js("me.href='/@other'")
        val error = runCatching { verified.submit(row, plan.messageFor(row)) }.exceptionOrNull()
        assertTrue(error is RejectedAction && error.beforeClick)
        assertEquals("0", web.js("sends"))
    }

    @Test fun todayIsKeptAcrossQueueReplacement() = fixture { web, store, bridge ->
        val sent = runPlan(store, bridge)
        assertTrue(sent.complete)
        store.replace(sent, null)
        store.replace(null, plan)
        val reopened = DeliveryStore(web.context, "test-delivery")
        val now = java.time.ZonedDateTime.now()
        assertTrue(reopened.dailyPlan(plan, now).complete)
        assertEquals("src", reopened.dailyPlan(plan, now.plusDays(1)).next!!.key)
        assertEquals("1", web.js("sends"))
    }

    @Test fun dailyScheduleRequiresConfirmationAndCanBeDisabled() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("dailyFixture") == "true")
        assumeTrue(android.os.Build.HARDWARE == "ranchu")
        fixture { web, _, _ ->
            val ctx = web.context as Activity
            val store = DeliveryStore(ctx)
            assertNull(store.load())
            assertNull(DailySchedule.state.slot)
            assertTrue(DailySchedule.exact(ctx) && QueueService.notifications(ctx))
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            suspend fun click(text: String) = withContext(Dispatchers.Default) {
                // Compose exposes virtual descendants. Search those too, as a
                // platform find-by-text query can stop at the ComposeView.
                fun find(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
                    if (root.text?.toString() == text) return root
                    for (index in 0 until root.childCount) {
                        val child = root.getChild(index) ?: continue
                        find(child)?.let { return it }
                    }
                    return null
                }
                repeat(45) {
                    var node = automation.rootInActiveWindow?.let(::find)
                    while (node != null && !node.isClickable) node = node.parent
                    if (node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return@withContext
                    delay(150)
                }
                fail("Button not available: $text")
            }
            val dao = FriendsDb.dao(ctx)
            assertTrue(dao.observe().first().isEmpty())
            val panel = ComposeView(ctx)
            try {
                dao.save(listOf(Friend("src", "Nama")), replace = false)
                dao.select(listOf("src"), true)
                store.replace(null, plan)
                web.js("""document.body.insertAdjacentHTML('beforeend','<a data-e2e="nav-profile" href="/@owner">Me</a>')""")
                web.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                panel.setContent {
                    MaterialTheme(colorScheme = colors) { DeliveryScreen(close = {}, web = web) }
                }
                ctx.addContentView(panel, ViewGroup.LayoutParams(-1, -1))
                click("Cek akun & jadwalkan")
                click("Batal")
                assertNull(DailySchedule.state.slot)
                click("Cek akun & jadwalkan")
                click("Aktifkan jadwal")
                withTimeout(5000) { while (DailySchedule.state.slot == null) delay(100) }
                assertEquals("owner", DailySchedule.state.slot!!.sender)
                click("Matikan jadwal")
                withTimeout(5000) { while (DailySchedule.state.slot != null) delay(100) }
                assertFalse(QueueService.active)
                assertEquals("0", web.js("sends"))
            } finally {
                DailySchedule.disable(ctx)
                (panel.parent as? ViewGroup)?.removeView(panel)
                store.replace(store.load(), null)
                dao.clear()
            }
        }
    }

    // Disposable emulator only, no network, one dummy contact. Exercise the
    // real exact alarm and FGS after leaving the app and turning off the screen.
    @Test fun scheduledAfterHomeAndScreenOff() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("dailyFixture") == "true")
        assumeTrue(android.os.Build.HARDWARE == "ranchu")
        fixture(110000L) { web, _, bridge ->
            val ctx = web.context
            val dao = FriendsDb.dao(ctx)
            val store = DeliveryStore(ctx)
            assertTrue(dao.observe().first().isEmpty())
            assertNull(store.load())
            assertNull(DailySchedule.state.slot)
            assertTrue(DailySchedule.exact(ctx) && QueueService.notifications(ctx))
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            suspend fun key(name: String) = withContext(Dispatchers.IO) {
                val fd = instrumentation.uiAutomation.executeShellCommand("input keyevent KEYCODE_$name")
                android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
            }
            val power = ctx.getSystemService(android.os.PowerManager::class.java)
            val id = "u" + android.os.SystemClock.elapsedRealtime()
            dao.save(listOf(Friend(id, "Nama")), replace = false)
            try {
                dao.select(listOf(id), true)
                val saved = Delivery.create("Halo", RecipientSelection(dao.observe().first()))
                store.replace(null, saved)
                web.js("""
                    list.firstElementChild.onclick=()=>{user.innerText='@$id'};
                    user.innerText='@$id';
                    document.body.insertAdjacentHTML('beforeend','<a data-e2e="nav-profile" href="/@owner">Me</a>')
                """)
                val sender = bridge.account()
                assertEquals("owner", sender)
                val time = java.time.LocalTime.now().plusSeconds(72)
                val minute = time.hour * 60 + time.minute
                assertTrue(DailySchedule.enable(web, saved, minute, sender))
                val at = DailySchedule.state.slot!!.at
                DailySchedule.fire(ctx, at - 1)
                assertFalse(QueueService.active)
                assertTrue((ctx as Activity).moveTaskToBack(true))
                web.onPause()
                key("SLEEP")
                delay(1200)
                assertFalse(power.isInteractive)
                assertEquals("0", web.js("sends"))
                while (DailySchedule.state.slot?.at == at) delay(250)
                assertFalse(power.isInteractive)
                assertTrue(DailySchedule.state.note, store.load()!!.complete)
                val archived = ReportDb.dao(ctx).observe().first().first()
                assertTrue(archived.scheduled)
                assertEquals(RunState.FINISHED, archived.state)
                assertEquals(Receipt.SENT, archived.contacts.single().status)
                assertTrue(DailySchedule.state.note, DailySchedule.state.slot!!.at > at)
                assertFalse(QueueService.active)
                assertEquals("1", web.js("sends"))
                assertTrue(ctx.getSystemService(NotificationManager::class.java).activeNotifications.any {
                    it.notification.extras.getCharSequence(android.app.Notification.EXTRA_TITLE) == "Jadwal selesai"
                })
                DailySchedule.fire(ctx, at)
                assertFalse(QueueService.active)
                DailySchedule.detached(web, "Uji muat ulang")
                assertNull(DailySchedule.state.slot)
                assertTrue(DailySchedule.state.note.contains("Uji muat ulang"))
                assertEquals("1", web.js("sends"))
            } finally {
                withContext(NonCancellable) {
                    key("WAKEUP")
                    QueueService.command(QueueService.STOP)
                    withTimeout(5000) { while (QueueService.active) delay(50) }
                    DailySchedule.disable(ctx)
                    store.replace(store.load(), null)
                    dao.clear()
                }
            }
        }
    }

    // Opt in only on a disposable emulator with the exact synthetic inbox,
    // a blank plan, and POST_NOTIFICATIONS granted by the test harness.
    @Test fun foregroundNotificationPausesResumesAndStopsAfterHome() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("queueFixture") == "true")
        fixture { web, _, _ ->
            val ctx = web.context
            val dao = FriendsDb.dao(ctx)
            val live = DeliveryStore(ctx)
            assertNull(live.load())
            val seed = android.os.Build.HARDWARE == "ranchu" && dao.observe().first().isEmpty()
            if (seed) {
                val fake = listOf(Friend("arya.uji", "Arya"), Friend("bunga_uji", "Bunga"),
                    Friend("group:klub baca", "Klub Baca"), Friend("group:tim pagi 🔥", "Tim Pagi 🔥"),
                    Friend("raka_uji", "Raka"), Friend("tara.uji", "Tara"))
                dao.save(fake, replace = false)
                dao.select(fake.map { it.key }, true)
            }
            val choices = RecipientSelection(dao.observe().first())
            val queue = Delivery.create("Halo", choices)
            assertEquals(listOf("arya.uji", "bunga_uji", "group:klub baca", "group:tim pagi 🔥",
                "raka_uji", "tara.uji"), queue.targets.map { it.key })
            val manager = ctx.getSystemService(NotificationManager::class.java)
            suspend fun press(label: String) {
                withTimeout(5000) {
                    while (true) {
                        val button = manager.activeNotifications.flatMap { it.notification.actions.orEmpty().asList() }
                            .firstOrNull { it.title.toString() == label }
                        if (button != null) {
                            button.actionIntent.send()
                            break
                        }
                        delay(25)
                    }
                }
            }
            web.js("user.innerText='@arya.uji';window.statusCode='sending'")
            live.replace(null, queue)
            try {
                QueueService.begin(web, queue)
                assertTrue(QueueService.status, QueueService.active)
                press("Jeda")
                while (!QueueService.paused) delay(25)
                delay(1000)
                assertEquals("0", web.js("sends"))
                assertTrue((ctx as Activity).moveTaskToBack(true))
                delay(600)
                press("Lanjut")
                while (web.js("sends") != "1") delay(50)
                press("Stop")
                while (QueueService.active) delay(25)
                assertEquals("1", web.js("sends"))
                assertEquals("arya.uji", live.load()!!.blocked?.key)
                val archived = ReportDb.dao(ctx).observe().first().first()
                assertFalse(archived.scheduled)
                assertEquals(RunState.STOPPED, archived.state)
                assertEquals(Receipt.CHECK, archived.contacts.first().status)
                assertEquals(5, archived.contacts.countsByStatus().pending)
            } finally {
                QueueService.command(QueueService.STOP)
                withContext(NonCancellable) {
                    withTimeout(4000) { while (QueueService.active) delay(50) }
                    live.replace(live.load(), null)
                    if (seed) dao.clear()
                }
            }
        }
    }
}
