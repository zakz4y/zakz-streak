// Called before a single click and then read-only on each poll. Keep DOM
// references in the page, never pass message contents or IDs back to Android.
((action, controls, text, draft, shown) => {
    const slot = '__zakzSubmission';
    const before = window[slot];
    const reset = code => {
        if (before) {
            before.candidate = null;
            before.hits = 0;
        }
        return code;
    };
    if (action === 'receipt' && !controls.editable) return reset('unclear');
    const {pane, area} = controls;
    const dmRow = '[data-e2e="dm-new-chat-item"]';
    const dmText = '[data-e2e="dm-new-message-text"]';
    const row = dmRow + ',[data-message-id],[data-e2e="message-item"],[data-e2e="dm-new-message-item"],' +
        '[data-e2e="chat-message-item"],[data-e2e="dm-new-chat-message"],[class*="DivMessageItem"]';
    const bubble = '[data-e2e="message-bubble"],[class*="DivMessageBubble"]';
    const body = dmText + ',[data-e2e="message-text"],[data-e2e="message-content"],[class*="MessageText"],[class*="DivMessageContent"]';
    const selector = [row, bubble, body].join(',');
    const mounted = Array.from(pane.querySelectorAll(selector)).filter(n =>
        !area.contains(n) && !n.contains(area) && !n.closest('header,footer,[role="dialog"]'));
    // A history wrapper can share its class with a message body. Prefer
    // message rows, then bubbles, then text, within the current pane only.
    const items = new Set(mounted.filter(n => n.matches(row) ||
        (!n.querySelector(row) && (n.matches(bubble) || !n.querySelector(bubble)))));
    const rows = Array.from(items).filter(n => {
        for (let parent = n.parentElement; parent && parent !== pane; parent = parent.parentElement) {
            if (items.has(parent)) return false;
        }
        return true;
    });
    const id = n => n.getAttribute('data-message-id') ||
        n.querySelector('[data-message-id]')?.getAttribute('data-message-id');
    if (action === 'commit') {
        const tail = rows[rows.length-1];
        window[slot] = {pane, mounted:new WeakSet(mounted), ids:new Set(rows.map(id).filter(Boolean)),
            tail, tailId:tail && id(tail), hits:0};
        return;
    }
    if (!before || before.pane !== pane) return 'changed';
    const has = (n,selector) => n.matches(selector) || Array.from(n.querySelectorAll(selector)).some(shown);
    const failed = '[data-status="failed"],[data-status="error"],[data-send-status="failed"],[data-e2e*="send-fail"],' +
        '[data-e2e*="retry"],[aria-label="Retry" i],[aria-label="Coba lagi" i]';
    const pending = '[aria-busy="true"],[role="progressbar"],[data-e2e*="sending"],' +
        '[data-send-status]:not([data-send-status="sent"],[data-send-status="delivered"]),' +
        '[data-status="pending"],[data-status="sending"],[data-status="uploading"]';
    const sent = '[data-send-status="sent"],[data-send-status="delivered"],' +
        '[data-status="sent"],[data-status="delivered"],[data-e2e="message-sent"]';
    const self = '[data-is-self="true"],[data-outgoing="true"],[data-sender="self"],' +
        '[data-direction="outgoing"],[data-send-status],[data-e2e="message-sent"]';
    const incoming = '[data-is-self="false"],[data-outgoing="false"],[data-sender="other"],[data-direction="incoming"]';
    const clean = str => str.replace(/\r\n?/g,'\n').replace(/\u200b/g,'').trim();
    function matchesText(n) {
        const part = n.querySelector(dmText) || n.querySelector(body) || n.querySelector(bubble) || n;
        if (!shown(part)) return false;
        const actual = clean(part.innerText);
        if (actual === clean(text)) return true;
        // A timestamp is sometimes rendered as a separate line in the same row.
        if (clean(actual.replace(/\n\d{1,2}[:.]\d{2}(?:\s?[ap]m)?$/i,'')) === clean(text)) return true;
        const meta = 'time,[data-e2e="message-time"],[class*="MessageTime"],[role="status"],button';
        if (!part.querySelector(meta)) return false;
        const copy = part.cloneNode(true);
        copy.querySelectorAll(meta).forEach(el => el.remove());
        return clean(copy.textContent) === clean(text);
    }
    function rightBubble(n) {
        // In desktop DMs the item spans the entire pane, even for one letter.
        // Require the text and right-hand avatar in the same outgoing flex row.
        const dm = n.matches(dmRow) ? n : n.querySelector(dmRow);
        if (dm) {
            const parts = dm.querySelectorAll(dmText);
            if (parts.length !== 1 || !shown(parts[0])) return false;
            const line = parts[0].closest('[data-area]');
            if (!line || !dm.contains(line) || getComputedStyle(line).flexDirection !== 'row-reverse') return false;
            const avatar = dm.querySelector('[data-e2e="chat-avatar"]');
            if (!avatar || !shown(avatar)) return false;
            const p = pane.getBoundingClientRect(), a = avatar.getBoundingClientRect();
            const r = parts[0].getBoundingClientRect();
            return p.width > 0 && a.width > 0 && a.height > 0 && r.width > 0 && r.height > 0 &&
                a.right <= p.right + 2 && a.right >= p.right - Math.min(100, p.width * .2) &&
                r.left >= p.left && r.right <= a.left + 2 && a.left - r.right <= 48 &&
                r.bottom > Math.max(0, p.top, a.top) && r.top < Math.min(innerHeight, p.bottom, a.bottom);
        }
        // Only consider a compact bubble or message container, never arbitrary
        // right-aligned text, a timestamp, a sender name or a full-width row.
        const el = n.matches(bubble) ? n : n.querySelector(bubble) ||
            n.querySelector('[data-e2e="message-content"],[class*="DivMessageContent"]') ||
            (n.matches(row) ? n : null);
        if (!el || !shown(el)) return false;
        const p = pane.getBoundingClientRect(), r = el.getBoundingClientRect();
        return p.width > 0 && r.width > 0 && r.height > 0 &&
            r.left >= p.left + p.width * .52 && r.right <= p.right + 2 &&
            r.right >= p.right - Math.min(100, p.width * .2) &&
            r.bottom > Math.max(0,p.top) && r.top < Math.min(innerHeight,p.bottom);
    }
    const fresh = rows.filter(n => shown(n) && !before.mounted.has(n) && !before.ids.has(id(n)));
    if (!fresh.length) return reset('noNew');
    const matches = fresh.filter(matchesText);
    if (matches.some(n => has(n,failed))) return 'failed';
    if (matches.length !== 1 || clean(draft) || !clean(text)) return reset('unclear');
    const n = matches[0];
    if (has(n,incoming)) return reset('unclear');
    if (has(n,pending)) return reset('pending');
    const own = has(n,self);
    const explicit = own && has(n,sent);
    // A remounted copy of an old outgoing message may itself carry "sent".
    // Require the new item to follow the previous tail, even for that status.
    if (before.tail) {
        const anchor = before.tailId ? rows.find(el => id(el) === before.tailId) : before.tail;
        if (!anchor || !pane.contains(anchor) ||
            !(anchor.compareDocumentPosition(n) & Node.DOCUMENT_POSITION_FOLLOWING))
            return reset('unclear');
    }
    if (!explicit) {
        if ((!own && !rightBubble(n)) || n !== rows[rows.length-1]) return reset('unclear');
        before.hits = before.candidate === n ? before.hits + 1 : 1;
        before.candidate = n;
        if (before.hits < 4) return 'observing';
    }
    delete window[slot];
    return explicit ? 'sent' : 'outgoing';
})
