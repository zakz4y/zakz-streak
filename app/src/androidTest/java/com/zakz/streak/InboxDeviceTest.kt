package com.zakz.streak

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.core.app.ActivityScenario
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.coroutines.resume

class InboxDeviceTest {
    // This document is local. Use the real route for the scanner's origin checks.
    // The sidebar renders only two rows at a time, with no profile links.
    private val inbox = """
        <style>
          .DivListContainer {height:96px; overflow-y:auto}
          [data-index] {position:absolute; height:48px; width:100%}
        </style>
        <div class="DivListContainer" id="list"><div id="rows" style="height:480px;position:relative"></div></div>
        <div data-e2e="dm-new-chatbox">
          <div class="DivChatHeaderContentWrapper" id="identity"></div>
          <div>@message_body</div><button onclick="window.sent=true">Send</button>
        </div>
        <script>
        const list = document.getElementById('list'), rows = document.getElementById('rows');
        const identity = document.getElementById('identity');
        window.opened = [];
        function show(id) {
          identity.innerHTML = '<div class="Nickname">Kembar</div>' +
            (id ? '<div>@' + id + '</div>' : '<span aria-hidden="true">@hidden</span>');
        }
        show('previous');
        function render() {
          rows.innerHTML = '';
          const start = Math.floor(list.scrollTop / 48);
          for(let i = start; i < start + 2; i++) {
            const wrap = document.createElement('div');
            wrap.dataset.index = i;
            wrap.style.top = (i*48) + 'px';
            wrap.innerHTML = '<div data-e2e="dm-new-conversation-item">Kembar <span>@preview</span></div>';
            wrap.firstChild.onclick = function() {
              window.opened.push(i);
              try { history.replaceState(null, '', '/messages?chat=' + i); } catch {}
              if (i === 4) return; // failed navigation, previous header stays visible
              setTimeout(() => show(['First', 'second_2', '', 'FIRST'][i] ?? 'extra'), i === 1 ? 500 : 40);
            };
            rows.appendChild(wrap);
          }
        }
        list.onscroll = render;
        setTimeout(render, 400);
        </script>
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    private fun withInbox(test: suspend (WebView) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            val ready = CompletableDeferred<Unit>()
            lateinit var web: WebView
            activity.onActivity { host ->
                web = WebView(host)
                web.settings.blockNetworkLoads = true
                web.settings.javaScriptEnabled = true
                web.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) { ready.complete(Unit) }
                }
                host.setContentView(web)
                web.loadDataWithBaseURL(TikTokSite.MESSAGES, inbox, "text/html", "utf-8", TikTokSite.MESSAGES)
            }
            try {
                runBlocking {
                    withTimeout(30000) {
                        ready.await()
                        withContext(Dispatchers.Main) {
                            assertEquals(TikTokSite.MESSAGES, web.url)
                            assertEquals("\"/messages\"", web.js("location.pathname"))
                            assertTrue(web.isAttachedToWindow)
                            test(web)
                        }
                    }
                }
            } finally {
                activity.onActivity { host ->
                    host.setContentView(android.view.View(host))
                    web.destroy()
                }
            }
        }
    }

    private suspend fun WebView.js(script: String) = suspendCancellableCoroutine<String> { continuation ->
        evaluateJavascript(script) { if (continuation.isActive) continuation.resume(it) }
    }

    @Test fun scansOnlyTopRowsAndIncludesGroupsButNotPreviewsOrStaleHeaders() = withInbox { web ->
        val result = FriendScanner(web, 5).run({ true }) { _, _ -> }
        assertEquals("${result.note} ${web.url} ${web.js("window.opened")}",
            listOf(Friend("first", "Kembar"), Friend("second_2", "Kembar"),
                Friend("group:kembar", "Kembar")), result.friends)
        assertTrue(result.skipped)
        assertEquals("[0,1,2,3,4]", web.js("window.opened"))
        assertEquals("0", web.js("list.scrollTop"))
        assertEquals("false", web.js("!!window.sent"))
    }

    @Test fun unmarkedGroupProfileIsSavedAndDiagnosticsDoNotCopyTitle() = withInbox { web ->
        delay(500)
        web.js("""
            identity.className = '';
            identity.style.height = '72px';
            identity.setAttribute('role','link');
            identity.innerHTML = '<img width="32" height="32"><div>Awal</div><span>@awal</span>';
            rows.firstChild.firstChild.onclick = function() {
              window.opened.push(0);
              identity.innerHTML = '<img width="32" height="32"><div>Tim Uji 🔥</div><small>6 anggota</small>';
            }
        """.trimIndent())
        val result = FriendScanner(web, 1).run({ true }) { _, _ -> }
        assertEquals(result.note, listOf(Friend("group:tim uji 🔥", "Tim Uji 🔥")), result.friends)
        assertFalse(result.skipped)
        val report = inspectDom(web) { true }.asText()
        assertTrue(report, report.contains("Grup terdeteksi"))
        assertFalse(report.contains("Tim Uji"))
        web.js("""identity.innerHTML = '<img width="32" height="32">Grup Sore<small>5 anggota</small>'""")
        val group = ScanPage.attach(web) { true }.read("header")
        assertEquals("Grup Sore", group.getString("groupName"))
        assertFalse(group.has("username"))
        web.js("""identity.removeAttribute("role"); identity.innerHTML = '<div class="GroupName">Tanpa Foto</div>'""")
        assertEquals("Tanpa Foto", ScanPage.attach(web) { true }.read("header").getString("groupName"))
        assertEquals("[0]", web.js("window.opened"))
        assertEquals("false", web.js("!!window.sent"))
    }

    @Test fun lateUsernameWinsOverTemporaryGroupName() = withInbox { web ->
        delay(500)
        web.js("""
            rows.firstChild.firstChild.onclick = function() {
              identity.innerHTML = '<div class="Nickname">Kembar</div>';
              setTimeout(() => show('real_name'), 550);
            }
        """.trimIndent())
        val result = FriendScanner(web, 1).run({ true }) { _, _ -> }
        assertEquals(result.note, listOf(Friend("real_name", "Kembar")), result.friends)
    }

    @Test fun emptyOrAmbiguousIdentityIsNotAGroup() = withInbox { web ->
        val page = ScanPage.attach(web) { true }
        for (html in listOf("", "…", "10 anggota", "12:45", "Loading...",
            "<button>Pengaturan</button>", "<div>@one</div><div>@two</div>",
            "<div>Nama</div><span>@tidak valid</span>", "<div role=log>Isi pesan</div>")) {
            web.js("identity.innerHTML = '$html'")
            assertFalse(html, page.read("header").has("groupName"))
            assertFalse(html, page.read("diagnose").optBoolean("group"))
        }
    }

    @Test fun preselectedChatIsIncludedAndStopPreventsFurtherClicks() = withInbox { web ->
        delay(500)
        web.js("show('first'); rows.firstChild.setAttribute('aria-selected','true')")
        val scanner = FriendScanner(web, 10)
        coroutineScope {
            val job = launch {
                scanner.run({ true }) { step, _ -> if (step == 1) cancel() }
            }
            job.join()
            assertTrue(job.isCancelled)
        }
        assertEquals(listOf("first"), scanner.result("").friends.map { it.username })
        assertEquals("[0]", web.js("window.opened"))
    }

    @Test fun initiallyOpenChatWithoutMarkerIsVerifiedAfterSwitch() = withInbox { web ->
        web.js("show('first')")
        val result = FriendScanner(web, 2).run({ true }) { _, _ -> }
        assertEquals(result.note, setOf("first", "second_2"), result.friends.map { it.username }.toSet())
        assertEquals("[0,1,0]", web.js("window.opened"))
    }

    @Test fun diagnosticsOnlyReportCountsAndNeverMoveThePageOrOpenAChat() = withInbox { web ->
        delay(500)
        web.js("""
            document.body.style.width='1800px';
            identity.parentElement.style.display='contents';
            identity.style.marginLeft='1200px';
            show('private_example');
            list.scrollTop=96;
            window.scrollTo(140,0)
        """.trimIndent())
        val state = "[window.scrollX,list.scrollTop,window.opened.length,!!window.sent]"
        val original = web.js(state)
        val snapshot = ScanPage.attach(web) { true }.read("diagnose")
        assertTrue(snapshot.optBoolean("unique"))
        assertEquals(0, snapshot.getInt("boxes"))
        assertTrue(snapshot.keys().asSequence().all {
            snapshot.get(it) is Number || snapshot.get(it) is Boolean
        })
        val report = inspectDom(web) { true }.asText()
        assertTrue(report.contains("Username terdeteksi"))
        for (secret in listOf("private_example", "Kembar", "message_body", "preview", "https://")) {
            assertFalse(report.contains(secret))
        }
        assertEquals(original, web.js(state))
    }

    @Test fun recognizesAlternateHeadersAndRefusesConflictingOrHiddenOnes() = withInbox { web ->
        val page = ScanPage.attach(web) { true }
        web.js("""
            window.pane = identity.parentElement;
            pane.insertAdjacentHTML('beforebegin', '<div data-e2e="dm-new-chatbox">Empty</div>');
            window.alt = document.createElement('header');
            alt.innerHTML = '<div>Sample</div><div>@local_test</div>';
            identity.remove();
            pane.prepend(alt);
        """.trimIndent())
        assertEquals("local_test", page.read("header").getString("username"))
        web.js("pane.before(alt); alt.setAttribute('data-e2e','dm-new-chat-header')")
        assertEquals("local_test", page.read("header").getString("username"))
        web.js("alt.after(alt.cloneNode(true))")
        assertTrue(page.read("diagnose").getBoolean("ambiguous"))
        assertFalse(page.read("header").has("username"))
        web.js("alt.nextElementSibling.remove(); alt.setAttribute('aria-hidden','true')")
        assertFalse(page.read("header").has("username"))
        web.js("alt.remove(); pane.innerHTML='<div role=log><div class=DivChatHeader>@body</div></div>'")
        assertFalse(page.read("header").has("username"))
    }

    @Test fun slowHeaderIsAllowedToFinishBeforeMovingOn() = withInbox { web ->
        delay(500)
        web.js("""
            rows.firstChild.firstChild.onclick = function() {
              window.opened.push(0);
              identity.style.display='none';
              setTimeout(() => { show('late_test'); identity.style.display='block' }, 4500);
            }
        """.trimIndent())
        val result = FriendScanner(web, 1).run({ true }) { _, _ -> }
        assertEquals(result.note, listOf("late_test"), result.friends.map { it.username })
        assertEquals("[0]", web.js("window.opened"))
    }

    @Test fun topProfileWorksWithoutHeaderClassesAndReportsOnlyMetrics() = withInbox { web ->
        web.js("""
            const profile = document.createElement('div');
            profile.style.cssText = 'display:flex;align-items:center;height:72px';
            profile.setAttribute('role','link');
            profile.innerHTML = '<img width="42" height="42">';
            identity.before(profile);
            identity.removeAttribute('class');
            profile.appendChild(identity);
            profile.parentElement.insertAdjacentHTML('beforeend',
              '<div role="log"><a href="/@not_a_contact">@body</a></div>');
        """.trimIndent())
        val page = ScanPage.attach(web) { true }
        val data = page.read("diagnose")
        assertEquals(0, data.getInt("markers"))
        assertTrue(data.getBoolean("fallback"))
        assertTrue(data.getBoolean("unique"))
        assertEquals("[]", web.js("window.opened"))
        assertFalse(data.toString().contains("previous"))
        val result = FriendScanner(web, 2).run({ true }) { _, _ -> }
        assertEquals(result.note, listOf("first", "second_2"), result.friends.map { it.username })
        assertEquals("[0,1]", web.js("window.opened"))
    }

    @Test fun neverUsesMentionsFromHistoryOrHiddenSectionsAsAnUnknownHeader() = withInbox { web ->
        val page = ScanPage.attach(web) { true }
        web.js("""
            window.testPane = identity.parentElement;
            window.fake = '<div role="link"><img width="32" height="32"><div>Sample</div><div>@wrong</div></div>';
        """.trimIndent())
        for (attr in listOf("role=log", "role=listitem", "aria-hidden=true",
            "data-e2e=message-list", "class=DivMessageItem", "style=display:none")) {
            web.js("testPane.innerHTML='<div $attr>'+fake+'</div>'")
            assertFalse(attr, page.read("header").has("username"))
        }
        web.js("testPane.innerHTML='<div><span>Sample</span><span>@body</span></div>'")
        assertFalse(page.read("header").has("username"))
        assertEquals("[]", web.js("window.opened"))
    }

    @Test fun outerInboxDialogDoesNotExcludeItsOwnChatHeader() = withInbox { web ->
        web.js("document.body.setAttribute('role','dialog')")
        val page = ScanPage.attach(web) { true }
        assertEquals("previous", page.read("header").getString("username"))
        web.js("identity.setAttribute('role','log')")
        val data = page.read("diagnose")
        assertEquals(1, data.getInt("markers"))
        assertEquals(1, data.getInt("rejected"))
        assertFalse(data.getBoolean("unique"))
    }

    @Test fun anonymousHeaderAboveHistoryMustBeAlignedAndUnambiguous() = withInbox { web ->
        val page = ScanPage.attach(web) { true }
        web.js("""
            window.historyBox = identity.parentElement;
            historyBox.innerHTML = '<section role="log">@body</section>';
            window.topBlock = document.createElement('div');
            topBlock.style.cssText='height:56px;display:flex;align-items:center';
            topBlock.innerHTML = '<img width="40" height="40"><a href="/@sample"><div>Sample</div><span>@sample</span></a>';
            historyBox.before(topBlock);
            list.style.display='none';
        """.trimIndent())
        assertEquals("sample", page.read("header").getString("username"))
        assertFalse(page.read("diagnose").getBoolean("inside"))
        web.js("topBlock.querySelector('a').href='/@different'")
        assertTrue(page.read("diagnose").getBoolean("ambiguous"))
        assertFalse(page.read("header").has("username"))
        web.js("topBlock.style.marginLeft='80px'")
        assertFalse(page.read("diagnose").getBoolean("selected"))
    }
}
