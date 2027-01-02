// One synchronous operation per call. No timers or network requests in the page.
// Never send solely on the basis of a display name, a click, or an empty editor.
((request, scan, inspectComposer, receipt) => {
    'use strict';
    const {action, key, label, text} = request;
    const result = code => ({code});
    const all = (selector, root = document) => Array.from(root.querySelectorAll(selector));
    const shown = el => el?.isConnected && !!el.getClientRects().length &&
        getComputedStyle(el).visibility !== 'hidden' && !el.closest('[hidden],[inert],[aria-hidden="true"]');
    const disabled = el => !!el.closest(':disabled,[aria-disabled="true"],[aria-busy="true"]');
    const norm = str => (str || '').replace(/\r\n?/g,'\n').trim();
    if (top !== window || location.protocol !== 'https:' || !['www.tiktok.com','tiktok.com'].includes(location.host) ||
        !/^\/messages(?:\/|$)/.test(location.pathname)) return result('page');
    const panels = '[data-e2e="dm-new-chatbox"],[data-e2e="dm-chatbox"],[data-e2e="chat-box"]';
    if (all('iframe[src*="captcha" i],[id*="captcha" i],[data-e2e*="captcha" i],.captcha_verify_container')
        .some(shown)) return result('captcha');
    for (const el of all('[role="alert"],[role="status"],[role="dialog"],[aria-modal="true"],[data-e2e*="toast"],[class*="Toast"]').filter(shown)) {
        if (el.querySelector(panels)) continue;
        const status = norm(el.innerText);
        if (/too (many|fast)|rate limit|try again later|terlalu (banyak|cepat|sering)|coba lagi nanti|batas pengiriman/i.test(status))
            return result('limit');
        if (/captcha|security check|verify you are|verifikasi keamanan/i.test(status)) return result('captcha');
        if (/couldn.t send|failed to send|not sent|gagal (mengirim|terkirim)|tidak terkirim/i.test(status))
            return result('failed');
        if (el.matches('[role="dialog"],[aria-modal="true"]')) return result('overlay');
    }
    // Only the signed-in profile control or TikTok's own app context can
    // identify the sender. Never take an @handle from a chat or recommendation.
    if (action === 'account' || request.sender) {
        const names = new Set();
        const add = value => {
            if (typeof value === 'string' && /^[a-z0-9_.]{1,24}$/i.test(value) && !value.endsWith('.'))
                names.add(value.toLowerCase());
        };
        if (all('[data-e2e="top-login-button"],[data-e2e="nav-login-button"],[data-e2e="login-button"]')
            .some(shown)) return result('sender');
        for (const profile of all('[data-e2e="nav-profile"],[data-e2e="profile-icon"],' +
            '[data-e2e="profile-anchor"],[data-e2e="profile-tab"],[data-e2e="nav-profile-icon"]')) {
            if (!shown(profile) || profile.closest(panels + ',[data-e2e="chat-list"],[data-e2e*="conversation-item"]')) continue;
            const link = profile.closest('a[href]') || profile.querySelector('a[href]');
            if (!link) continue;
            const url = new URL(link.getAttribute('href'), location.href);
            if (url.origin === location.origin) add(url.pathname.match(/^\/@([\w.]+)\/?$/)?.[1]);
        }
        const node = document.getElementById('__UNIVERSAL_DATA_FOR_REHYDRATION__');
        if (node?.tagName === 'SCRIPT') {
            try {
                const app = JSON.parse(node.textContent)?.__DEFAULT_SCOPE__?.['webapp.app-context'];
                if (app?.isLogin === false || app?.isLoggedIn === false) return result('sender');
                add(app?.user?.uniqueId);
            } catch (_) { /* a visible, unambiguous profile link can still be used */ }
        }
        if (names.size !== 1) return result('sender');
        const [sender] = names;
        if (request.sender && sender !== request.sender) return result('sender');
        if (action === 'account') return {code:'account', sender};
    }
    const group = key.startsWith('group:');
    const current = () => {
        const h = scan('deliveryHeader');
        if (group) return h.groupVerified && ('group:' + h.groupName.toLowerCase()) === key;
        return h.username === key;
    };
    // If the virtual list has a spacer on screen but no usable rows, give its
    // scroll listener one chance to refill the buffer at the current position.
    function sidebar(state) {
        const list = scan('deliveryList');
        state.empty = list.blank ? (state.empty || 0) + 1 : 0;
        if (state.empty === 2 && list.box)
            list.box.dispatchEvent(new Event('scroll'));
        return list;
    }
    // The header can switch several seconds before the history catches up.
    // Sample the tail itself as well as the height (media may still reflow).
    function historyReady(state, checking) {
        const h = scan('deliveryHistory');
        if (!h.list) return !h.ambiguous && !state.history;
        const prev = state.history;
        const same = prev && prev.list === h.list && prev.tail === h.tail;
        // Composing multiple lines can legitimately resize the editor.
        if (!checking) return same && !h.busy && h.gap <= 4;
        state.history = h;
        state.samples = !h.busy && same && prev.stamp === h.stamp ? state.samples + 1 : 0;
        if (state.samples < (h.tail ? 2 : 7)) return false;
        if (h.gap <= 4) return true;
        if (!state.positioned && h.box) {
            // One bounded adjustment in the history only. Check again after
            // the virtual list renders. Never call scrollIntoView on a row.
            state.positioned = true;
            h.box.scrollTop = h.reverse ? 0 : h.box.scrollHeight;
        }
        return false;
    }
    if (action === 'locate') {
        if (request.first) {
            window.__zakzNavigation = {};
            if (request.resetStats) delete window.__zakzViewStats;
        }
        const state = window.__zakzNavigation;
        if (!state) return result('changed');
        const {entries:rows, box, top, bottom, blank, stamp} = sidebar(state);
        if (blank) return result('loading');
        if (!group && current()) return result('ready');
        const step = box ? Math.min(280, Math.max(1, Math.floor(box.clientHeight * .75))) : 0;
        // Never click a saved row after moving a virtual list. The same DOM
        // node can point to a different contact after the next render.
        function move(delta) {
            if (!box || !delta) return result('loading');
            const previous = box.scrollTop;
            box.scrollTop += Math.max(-step, Math.min(step, delta));
            return result(previous === box.scrollTop ? 'loading' : 'scroll');
        }
        const strong = [], hints = [];
        for (const row of rows) {
            const id = row.querySelector('[data-e2e="user-unique-id"],[data-e2e="user-username"],[data-e2e="user-id"]');
            const match = row.querySelector('a[href*="/@"]')?.pathname.match(/^\/@([a-zA-Z0-9._]{1,24})\/?$/);
            const username = (match?.[1] || norm(id?.textContent).replace(/^@/,'')).toLowerCase();
            if (username) {
                if (!group && username === key) strong.push(row);
                continue;
            }
            const title = norm(row.querySelector('[data-e2e="dm-new-conversation-nickname"],[data-e2e="chat-list-item-nickname"],[data-e2e="chat-list-item-name"],[class*="Nickname"],[class*="NickName"]')?.innerText ||
                row.innerText.split('\n')[0]).replace(/\s+/g,' ');
            if (title && (title === label || (!group && title.toLowerCase() === '@' + key))) hints.push(row);
        }
        const matches = strong.length ? strong : hints;
        if (matches.length > 1) return result('ambiguous');
        if (group && current() && matches.length === 1) return result('ready');
        if (matches.length) {
            const row = matches[0];
            if (disabled(row)) return result('rowDisabled');
            const rect = row.getBoundingClientRect();
            if (rect.bottom <= top) return move(rect.top - top);
            if (rect.top >= bottom) return move(rect.bottom - bottom);
            state.stamp = stamp;
            row.click();
            return result('opened');
        }
        if (!box) return result('end');
        if (state.rewind == null) state.rewind = box.scrollTop > 0;
        if (state.rewind && box.scrollTop > 0) return move(-step);
        state.rewind = false;
        if (box.scrollTop + box.clientHeight >= box.scrollHeight - 2) return result('end');
        return move(step);
    }
    // After the click keep checking the receipt even if the list is repainting.
    if (action === 'receipt') scan('deliveryReceipt');
    if (!current()) return result('target');
    if (action === 'check') {
        const state = window.__zakzNavigation;
        if (!state) return result('changed');
        const {blank, stamp} = sidebar(state);
        const stable = state.stamp === stamp;
        state.stamp = stamp;
        if (blank || !stable) return result('loading');
        if (!historyReady(state, true)) return result('history');
        return result('ready');
    }
    if (action !== 'receipt' && window.__zakzNavigation &&
        !historyReady(window.__zakzNavigation, false)) return result('history');
    const controls = inspectComposer();
    const {input, send} = controls;
    if (!controls.editable) return result(action === 'receipt' ?
        receipt(action, controls, text, '', shown) : 'editor');
    const plain = input.tagName === 'TEXTAREA';
    const value = () => norm(plain ? input.value : input.innerText);
    if (action === 'receipt') return result(receipt(action, controls, text, value(), shown));
    if (value() && value() !== text) return result('draft');
    if (action === 'stage') {
        if (!value()) {
            input.focus({preventScroll:true});
            if (!current() || !shown(input) || value()) return result('changed');
            if (plain) {
                Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype,'value').set.call(input, text);
                input.dispatchEvent(new Event('input', {bubbles:true}));
            } else {
                const transfer = new DataTransfer();
                transfer.setData('text/plain',text);
                const accepted = input.dispatchEvent(new ClipboardEvent('paste',
                    {bubbles:true,cancelable:true,clipboardData:transfer}));
                if (accepted && !value() && document.activeElement === input)
                    document.execCommand('insertText',false,text);
            }
        }
        return result('staged');
    }
    if (value() !== text) return result('changed');
    if (!controls.buttons.length) return result('noButton');
    if (!send) return result('multipleButtons');
    if (!controls.sendEnabled) return result('disabled');
    if (action === 'verify') return result('ready');
    if (action !== 'commit' || !current()) return result('changed');
    receipt(action, controls, text, value(), shown);
    if (typeof send.click === 'function') send.click();
    else send.dispatchEvent(new MouseEvent('click', {bubbles:true, cancelable:true, view:window}));
    return result('clicked');
})
