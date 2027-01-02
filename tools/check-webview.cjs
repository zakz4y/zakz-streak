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
    if (mode === 'sender') {
        check(call('account') === 'sender', 'no identity from recipient header');
        const profile = document.createElement('a');
        profile.dataset.e2e = 'nav-profile';
        profile.href = '/@Self_User';
        profile.textContent = 'Profile';
        document.body.prepend(profile);
        check(call('account', {sender:'self_user'}) === 'account', 'own profile');
        check(call('stage', {sender:'test'}) === 'sender' && !draft.value, 'wrong sender before draft');
        profile.href = '/@changed';
        submitBtn.onclick = () => clicks++;
        check(call('commit', {sender:'self_user'}) === 'sender' && !clicks, 'sender changed before send');
        const script = document.createElement('script');
        script.type = 'application/json';
        script.id = '__UNIVERSAL_DATA_FOR_REHYDRATION__';
        script.textContent = JSON.stringify({__DEFAULT_SCOPE__:{'webapp.app-context':{user:{uniqueId:'Own'}}}});
        document.head.append(script);
        check(call('account') === 'sender', 'conflicting accounts');
        profile.remove();
        check(call('account', {sender:'own'}) === 'account', 'app account');
        document.body.insertAdjacentHTML('afterbegin','<button data-e2e="nav-login-button">Login</button>');
        check(call('account') === 'sender', 'login required');
        return;
    }
    if (mode === 'four-people-two-groups') {
        const targets = ['one','two','three','four','group:team a','group:team b']
            .map(key => ({key, label:key.replace('group:', '')}));
        sidebar.scrollTop = 0;
        let active;
        const seen = [];
        targets.forEach(({key, label}, i) => {
            const row = sidebar.children[i];
            row.textContent = label;
            row.onclick = () => {
                active = row;
                const identity = document.querySelector('main').firstElementChild;
                const group = key.startsWith('group:');
                identity.outerHTML = group
                    ? '<div style="height:80px" role="link"><img width="20" height="20"><div>' +
                        label + '</div><small>9 members</small></div>'
                    : '<header><div>' + label + '</div><span>@' + key + '</span></header>';
                timeline.replaceChildren();
                append('row', 'earlier');
                append('row-reverse', 'p');
            };
        });
        submitBtn.onclick = () => {
            seen.push(active.textContent);
            append('row-reverse', draft.value);
            draft.value = '';
            sidebar.prepend(active);
            sidebar.style.opacity = 0;
        };
        for (const [i,target] of targets.entries()) {
            check(call('locate', {...target,first:true,resetStats:i === 0}) === 'opened', 'navigation ' + i);
            const samples = Array.from({length:12}, () => call('check', target));
            check(samples.slice(-5).every(x => x === 'ready'), 'stable identity ' + i);
            check(call('stage', target) === 'staged' && call('verify', target) === 'ready', 'draft ' + i);
            check(call('commit', target) === 'clicked', 'click ' + i);
            check(call('receipt', target) === 'observing', 'reordering ' + i);
            sidebar.style.opacity = 1;
            const rest = Array.from({length:3}, () => call('receipt', target));
            check(rest.join(',') === 'observing,observing,outgoing', 'confirmation ' + i);
        }
        check(seen.join(',') === targets.map(t => t.label).join(','), 'exactly once per recipient');
        const stats = diagnostic();
        check(stats.emptyAfter === 6 && !stats.sidebarBlank && stats.minHit === 0, 'post-click diagnostics');
        check(!JSON.stringify(stats).includes('team b'), 'no identity in diagnostics');
        return;
    }
    if (mode.startsWith('group-')) {
        const title = 'Tim uji';
        sidebar.firstChild.textContent = title;
        sidebar.scrollTop = 0;
        const header = document.createElement('div');
        header.style.height = '80px';
        if (mode === 'group-banner') header.setAttribute('role','banner');
        if (mode === 'group-hyphen') header.dataset.e2e = 'dm-new-chat-top';
        if (mode === 'group-underscore') header.dataset.e2e = 'dm-new-chat_top';
        if (mode === 'group-conversation') header.dataset.e2e = 'conversation-header';
        const subtitle = mode === 'group-person' ? '@person' : mode === 'group-unverified' ? '' : '9 members';
        header.innerHTML = '<span data-e2e="chat-avatar"></span><div>' + title + '</div><small>' + subtitle + '</small>';
        document.querySelector('header').replaceWith(header);
        const request = {key:'group:tim uji', label:title};
        if (mode === 'group-duplicate') {
            sidebar.children[1].textContent = title;
            check(call('locate', {...request, first:true}) === 'ambiguous', 'duplicate group');
            return;
        }
        const valid = !['group-unverified','group-person'].includes(mode);
        check(diagnostic().groupVerified === valid, 'scanned group proof');
        call('locate', {...request, first:true});
        const checks = Array.from({length:18}, () => call('check', request));
        check(valid ? checks.slice(-5).every(x => x === 'ready') : checks.every(x => x === 'target'), 'group check');
        check(!draft.value, 'empty draft');
        return;
    }
    if (mode === 'covered' || mode === 'transparent') {
        if (mode === 'transparent') sidebar.style.opacity = 0;
        else document.body.insertAdjacentHTML('beforeend','<div style="position:fixed;inset:0 auto 0 0;width:392px;background:black"></div>');
        check(call('locate', {first:true, resetStats:true}) === 'loading', 'masked list');
        const m = diagnostic();
        check(m.sidebarBlank && m.sidebarVisible > 0 && !m.sidebarHit && m.emptyPolls === 1, 'masked diagnostics');
        return;
    }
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

async function checkDensity(browser, density) {
    const side = Math.round(1280 / density);
    const context = await browser.newContext({
        isMobile:true, hasTouch:true, deviceScaleFactor:density, viewport:{width:side, height:side},
        offline:true, serviceWorkers:'block'
    });
    try {
        await context.route('**/*', route => route.abort());
        const page = await context.newPage();
        await page.setContent('<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">' +
            '<main data-e2e="dm-new-chatbox" style="height:100vh"></main>');
        const sizes = await page.evaluate(async source => {
            const location = new URL('https://www.tiktok.com/messages');
            const apply = eval(source);
            const measure = () => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(() =>
                resolve([innerWidth, innerHeight, Math.round(visualViewport.width), Math.round(visualViewport.height)]))));
            const before = await measure();
            apply(true, true, false, 1280);
            const locked = await measure();
            apply(false, false, false, 1280);
            const unlocked = await measure();
            location.pathname = '/login';
            apply(false, false, false, 0);
            return {before, locked, unlocked, login:await measure()};
        }, scripts[4]);
        assert.deepEqual(sizes.locked, [1280,1280,1280,1280]);
        assert.deepEqual(sizes.unlocked, sizes.locked);
        assert.deepEqual(sizes.login, sizes.before);
        console.log('PASS desktop and login at density', density);
    } finally {
        await context.close();
    }
}

async function main() {
    const browser = await chromium.launch({headless:true, args:['--disable-background-networking']});
    try {
        const ctx = await browser.newContext({offline:true, serviceWorkers:'block', viewport:{width:1280, height:1280}});
        await ctx.route('**/*', route => route.abort());
        const modes = ['sender','outgoing','incoming','old','remount','duplicate','different','missing-avatar',
            'pending','late-failure','explicit','changed','new-tail','busy','video','half-sidebar','viewport',
            'covered','transparent','group-hyphen','group-underscore','group-conversation','group-banner',
            'group-unmarked','group-unverified','group-person','group-duplicate','four-people-two-groups'];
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
        for (const density of [2, 2.875, 3, 3.25, 4]) await checkDensity(browser, density);
    } finally {
        await browser.close();
    }
}

main().catch(error => {console.error(error); process.exitCode = 1;});
