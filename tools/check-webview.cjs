// Run the JS actually packaged in an APK against a synthetic, offline page.
// Usage: node tools/check-webview.cjs [path/to/app-debug.apk] (requires Playwright and unzip).
const { chromium } = require('playwright');
const { execFileSync } = require('node:child_process');
const assert = require('node:assert/strict');

const apk = process.argv[2] || 'app/build/outputs/apk/debug/app-debug.apk';
const scripts = ['scan', 'delivery', 'composer', 'receipt', 'viewport'].map(name =>
    execFileSync('unzip', ['-p', apk, 'assets/' + name + '.js'], { encoding: 'utf8' }));

const fixture = `<!doctype html><meta charset="utf-8">
<style>
  * {box-sizing:border-box} body {margin:0;display:flex}
  aside {width:392px;height:1280px;overflow:auto}
  aside div {height:68px} main {width:888px}
  header {height:80px} section {display:flex;flex-direction:column-reverse}
  #timeline {overflow-y:auto;height:1138px}
  [data-e2e="dm-new-chat-item"] {padding:8px 12px 8px 0}
  [data-area] {display:flex}
  [data-e2e="chat-avatar"] {width:32px;height:32px}
  [data-e2e="dm-new-message-text"] {margin-right:8px;padding:8px 14px;min-height:37px}
</style>
<aside id="sidebar" data-e2e="chat-list"></aside>
<main data-e2e="dm-new-chatbox">
  <header><div>Test</div><span id="who">@test</span></header>
  <section data-e2e="dm-new-message-list"><div id="timeline"></div></section>
  <div data-e2e="dm-new-chat_bottom"><textarea id="draft"></textarea>
    <button data-e2e="dm-new-send-btn" id="submitBtn">Send</button></div>
</main>`;

function setup(sources) {
    // Only the script's URL guard sees this synthetic location. No navigation.
    const location = new URL('https://www.tiktok.com/messages');
    const [scan, deliver, composer, receipt, viewport] = sources.map(s => eval(s));
    const call = (action, opts = {}) => deliver({
        action, key:'test', label:'Test', text:'p', ...opts
    }, scan, composer, receipt).code;
    sidebar.innerHTML = '<div data-e2e="dm-new-conversation-item">Test</div>'.repeat(37);
    sidebar.scrollTop = 340;
    function append(direction = 'row-reverse', message = 'p') {
        const row = document.createElement('div');
        row.dataset.e2e = 'dm-new-chat-item';
        row.innerHTML = '<div style="display:flex;flex-direction:column"><div data-area>' +
            '<div data-e2e="chat-avatar"></div><div><div class="DivMessageText" ' +
            'data-e2e="dm-new-message-text"></div></div></div></div>';
        row.querySelector('[data-area]').style.flexDirection = direction;
        row.querySelector('[data-e2e="dm-new-message-text"]').textContent = message;
        timeline.appendChild(row);
        return row;
    }
    for (let n = 0; n < 40; n++) append();
    window.test = {call, append, viewport, diagnostic: () => scan('diagnose', -1, composer)};
}

function simulate(mode) {
    const {call, append, diagnostic} = test;
    let clicks = 0;
    function check(condition, detail) {
        if (!condition) throw Error(mode + ' / ' + detail);
    }
    const first = diagnostic();
    check(first.dmItems === 40 && first.dmTexts === 40 && first.dmGap > 500, 'fixture');
    if (mode === 'half-sidebar') {
        sidebar.style.overflowAnchor = 'none';
        sidebar.firstChild.style.marginTop = '980px';
        let refreshes = 0;
        sidebar.onscroll = () => { refreshes++; sidebar.firstChild.style.marginTop = '0px'; };
        check(diagnostic().sidebarBlank, 'partial sidebar');
        check(call('locate', {first:true}) === 'loading' && call('locate') === 'loading', 'wait for rows');
        check(call('locate') === 'ready' && refreshes === 1 && sidebar.scrollTop === 340, 'refill in place');
        return;
    }
    if (mode === 'video') timeline.firstChild.insertAdjacentHTML('beforeend', '<div role="progressbar"></div>');
    check(call('locate', {first:true}) === 'ready', 'target');
    check(call('check') === 'loading', 'sidebar');
    check(call('check') === 'history', 'unsettled');
    timeline.firstChild.style.height = '400px';
    check(call('check') === 'history' && !draft.value, 'delayed media');
    if (mode === 'busy') {
        timeline.parentElement.setAttribute('aria-busy', 'true');
        for (let i = 0; i < 45; i++) check(call('check') === 'history', 'busy');
        check(!draft.value, 'untouched draft');
        return;
    }
    let ready = 0;
    for (let i = 0; i < 12 && ready < 2; i++) ready = call('check') === 'ready' ? ready + 1 : 0;
    check(ready === 2 && diagnostic().dmGap < 3 && sidebar.scrollTop === 340 && scrollY === 0, 'nested history');
    if (mode === 'changed') {
        who.textContent = '@other';
        check(call('stage') === 'target' && !draft.value, 'wrong chat');
        return;
    }
    check(call('stage') === 'staged' && draft.value === 'p', 'stage');
    check(call('verify') === 'ready', 'verify');
    submitBtn.onclick = () => {
        clicks++;
        draft.value = '';
        if (mode === 'old') return;
        if (mode === 'remount') timeline.innerHTML = timeline.innerHTML;
        const item = append(mode === 'incoming' ? 'row' : 'row-reverse', mode === 'different' ? 'q' : 'p');
        if (mode === 'missing-avatar') item.querySelector('[data-e2e="chat-avatar"]').remove();
        if (mode === 'pending') item.dataset.status = 'sending';
        if (mode === 'duplicate') append();
        if (mode === 'explicit') item.dataset.sendStatus = 'sent';
        timeline.scrollTop = timeline.scrollHeight;
    };
    if (mode === 'new-tail') {
        append('row');
        check(call('commit') === 'history' && clicks === 0, 'tail change');
        return;
    }
    check(call('commit') === 'clicked' && clicks === 1, 'single click');
    const results = [];
    for (let i = 0; i < 16; i++) {
        if (mode === 'late-failure' && i === 2) timeline.lastChild.dataset.status = 'failed';
        const code = call('receipt');
        results.push(code);
        if (['outgoing', 'sent', 'failed'].includes(code)) break;
    }
    check(clicks === 1, 'no retry');
    const expected = {
        outgoing:'observing,observing,observing,outgoing', video:'observing,observing,observing,outgoing',
        explicit:'sent', 'late-failure':'observing,observing,failed'
    }[mode];
    if (expected) check(results.join(',') === expected, results.join(','));
    else check(results.length === 16 && !results.some(x => ['outgoing','sent','failed'].includes(x)), results.join(','));
}

async function testViewport(page) {
    const cdp = await page.context().newCDPSession(page);
    await cdp.send('Emulation.setPageScaleFactor', {pageScaleFactor:1280 / 607});
    const pan = () => page.evaluate(() => {
        document.documentElement.scrollIntoView({block:'end', inline:'nearest', behavior:'instant'});
        return visualViewport.offsetTop;
    });
    await page.evaluate(() => {
        timeline.scrollTop = 400;
        test.viewport(true, false);
    });
    assert.ok(await pan() > 660);
    const frame = () => page.evaluate(() => new Promise(r => requestAnimationFrame(() =>
        requestAnimationFrame(() => requestAnimationFrame(() => r(visualViewport.offsetTop))))));
    assert.ok(await frame() > 660, 'unlocked viewport');
    await page.evaluate(() => test.viewport(true, true));
    assert.ok(await frame() <= 1, 'lock restores origin');
    await pan();
    assert.ok(await frame() <= 1, 'automatic recovery after pan');
    assert.deepEqual(await page.evaluate(() => [scrollY, sidebar.scrollTop, timeline.scrollTop]), [0,340,400]);
    await page.evaluate(() => test.viewport(false, false));
    await pan();
    assert.ok(await frame() > 660, 'disposed viewport');
    await page.evaluate(() => test.viewport(false, false, true));
    assert.ok(await frame() <= 1, 'manual recovery');
    console.log('PASS viewport, independent scrolling, unlock and manual recovery');
}

async function main() {
    const browser = await chromium.launch({headless:true, args:['--disable-background-networking']});
    try {
        const ctx = await browser.newContext({offline:true, serviceWorkers:'block', viewport:{width:1280, height:1280}});
        await ctx.route('**/*', route => route.abort());
        const modes = ['outgoing','incoming','old','remount','duplicate','different','missing-avatar',
            'pending','late-failure','explicit','changed','new-tail','busy','video','half-sidebar','viewport'];
        for (const mode of modes) {
            const page = await ctx.newPage();
            await page.setContent(fixture);
            await page.evaluate(setup, scripts);
            if (mode === 'viewport') await testViewport(page);
            else {
                await page.evaluate(simulate, mode);
                console.log('PASS', mode);
            }
            await page.close();
        }
    } finally {
        await browser.close();
    }
}

main().catch(error => {console.error(error); process.exitCode = 1;});
