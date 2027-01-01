// One synchronous operation per call. No timers or network requests in the page.
// Never send solely on the basis of a display name, a click, or an empty editor.
((request, readHeader) => {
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
    const group = key.startsWith('group:');
    const current = () => {
        const h = readHeader();
        if (group) {
            if (!h.groupName || ('group:' + h.groupName.toLowerCase()) !== key) return false;
            // A person whose username is still loading isn't a confirmed group.
            return all('[data-e2e*="group-name"],[data-e2e*="group_name"],[class*="GroupName"],header,[data-e2e="chat-header"],[data-e2e="dm-new-chat_top"]')
                .some(el => shown(el) && el.closest(panels) && norm(el.innerText).includes(h.groupName) &&
                    (el.matches('[data-e2e*="group-name"],[data-e2e*="group_name"],[class*="GroupName"]') ||
                    /\d+\s*(members?|anggota|participants?|orang)\b/i.test(el.innerText)));
        }
        return h.username === key;
    };
    if (action === 'locate') {
        if (!group && current()) return result('ready');
        const rows = all('[data-e2e="dm-new-conversation-item"],[data-e2e="chat-list-item"],[data-e2e="conversation-item"]')
            .filter(r => shown(r) && !r.closest(panels));
        if (!rows.length) return result('missing');
        let box;
        for (let n = rows[0].parentElement; n && n !== document.body; n = n.parentElement) {
            if (n.matches('[data-zakz-layout="sidebar"]') || /auto|scroll|overlay/.test(getComputedStyle(n).overflowY)) {
                box = n; break;
            }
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
            const title = norm(row.querySelector('[data-e2e="chat-list-item-nickname"],[data-e2e="chat-list-item-name"],[class*="Nickname"],[class*="NickName"]')?.innerText ||
                row.innerText.split('\n')[0]).replace(/\s+/g,' ');
            if (title && (title === label || (!group && title.toLowerCase() === '@' + key))) hints.push(row);
        }
        const matches = strong.length ? strong : hints;
        if (matches.length > 1) return result('ambiguous');
        if (group && current() && matches.length === 1) return result('ready');
        if (matches.length) {
            const row = matches[0];
            if (disabled(row)) return result('disabled');
            if (box) box.scrollTop += row.getBoundingClientRect().top - box.getBoundingClientRect().top;
            row.click();
            return result('opened');
        }
        if (!box) return result('missing');
        if (request.first && box.scrollTop > 0) box.scrollTop = 0;
        else if (box.scrollTop + box.clientHeight >= box.scrollHeight - 2) return result('missing');
        else box.scrollTop += Math.max(1, Math.floor(box.clientHeight * .75));
        return result('scroll');
    }
    if (!current()) return result('target');
    if (action === 'check') return result('ready');
    const areas = all('[data-e2e="dm-new-chat_bottom"],[data-e2e="message-input-area"]').filter(shown);
    const area = areas.find(el => !areas.some(other => el !== other && el.contains(other)));
    if (!area || areas.some(el => !el.contains(area))) return result('editor');
    const fields = all('textarea,[contenteditable="true"]',area).filter(shown);
    if (fields.length !== 1 || disabled(fields[0]) || fields[0].readOnly) return result('editor');
    const input = fields[0];
    const plain = input.tagName === 'TEXTAREA';
    const value = () => norm(plain ? input.value : input.innerText);
    const pane = area.closest(panels);
    if (!pane) return result('editor');
    const items = () => all('[data-e2e="message-item"],[data-e2e="dm-new-message-item"],[data-e2e="message-bubble"],[data-message-id],[class*="DivMessageItem"]',pane)
        .filter(el => shown(el) && !area.contains(el));
    const slot = '__zakzSubmission';
    if (action === 'receipt') {
        const before = window[slot];
        if (!before || before.input !== input) return result('changed');
        for (const node of items()) {
            if (before.nodes.has(node)) continue;
            const content = node.querySelector('[data-e2e="message-text"],[data-e2e="message-content"],[class*="MessageText"]') || node;
            if (norm(content.innerText) !== text) continue;
            if (node.matches('[data-status="failed"],[data-send-status="failed"]') ||
                node.querySelector('[data-e2e*="send-fail"],[data-e2e*="retry"],[data-status="failed"]')) return result('failed');
            const sent = '[data-send-status="sent"],[data-send-status="delivered"],[data-status="sent"],[data-status="delivered"],[data-e2e="message-sent"]';
            if (!value() && (node.matches(sent) || node.querySelector(sent)) &&
                (node.matches('[data-is-self="true"],[data-outgoing="true"],[data-sender="self"],[data-send-status]') ||
                node.querySelector('[data-e2e="message-sent"]'))) {
                delete window[slot];
                return result('sent');
            }
        }
        return result('waiting');
    }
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
    const buttons = all('[data-e2e="message-send-button"],[data-e2e="dm-new-chat-send"],button[aria-label="send" i],button[aria-label="kirim" i],button[aria-label="send message" i],button[aria-label="kirim pesan" i]',area).filter(shown);
    if (buttons.length !== 1 || disabled(buttons[0])) return result('disabled');
    if (action === 'verify') return result('ready');
    if (action !== 'commit' || !current()) return result('changed');
    window[slot] = {input, nodes:new WeakSet(items())};
    buttons[0].click();
    return result('clicked');
})
