// This script runs once per native action. It never submits on a timer.
// Only fixed status codes and counts cross back to Android.
((request, readHeader) => {
    'use strict';
    const {action, source, text, keys, forward} = request;
    const fail = code => ({code});
    const all = (root, selector) => Array.from(root.querySelectorAll(selector));
    const shown = element => !!element && element.isConnected &&
        element.getClientRects().length > 0 && getComputedStyle(element).visibility !== 'hidden' &&
        !element.closest('[hidden],[inert],[aria-hidden="true"]');
    const disabled = el => !!el.closest(':disabled,[aria-disabled="true"],[aria-busy="true"]');
    const normalize = value => (value || '').replace(/\r\n?/g, '\n').trim();
    const groupKey = title => 'group:' + normalize(title).replace(/\s+/g, ' ').toLowerCase();
    const actualSource = () => {
        const h = readHeader();
        return h.username || (h.groupName ? groupKey(h.groupName) : '');
    };
    if (top !== window || location.protocol !== 'https:' ||
        !['www.tiktok.com', 'tiktok.com'].includes(location.host) ||
        !/^\/messages(?:\/|$)/.test(location.pathname)) return fail('page');
    if (!text.trim() || keys.length < 1 || keys.length > 10 || new Set(keys).size !== keys.length ||
        (forward ? keys.includes(source) : keys.length !== 1 || source !== keys[0])) return fail('targets');
    if (actualSource() !== source) return fail('source');
    if (action === 'check') return {code:'ok'};

    const dialogs = all(document, '[role="dialog"],[aria-modal="true"],[data-e2e="forward-dialog"],[class*="ForwardModal"]')
        .filter(shown).filter(el => !el.querySelector('[data-e2e="dm-new-chatbox"]'));
    const submit = (area, selector) => {
        const buttons = all(area, selector).filter(shown);
        if (buttons.length !== 1) return fail('button');
        if (disabled(buttons[0])) return fail('disabled');
        if (action !== 'commit') return {code:'ok'};
        if (actualSource() !== source) return fail('source');
        buttons[0].click();
        return {code:'clicked'};
    };

    if (!forward) {
        if (dialogs.length) return fail('overlay');
        const areas = all(document,'[data-e2e="dm-new-chat_bottom"],[data-e2e="message-input-area"]').filter(shown);
        const area = areas.find(el => !areas.some(other => el !== other && el.contains(other)));
        if (!area || areas.some(el => !el.contains(area))) return fail('editor');
        const fields = all(area, 'textarea,[contenteditable="true"]').filter(shown);
        if (fields.length !== 1 || disabled(fields[0]) || fields[0].readOnly) return fail('editor');
        const input = fields[0];
        const plain = input.tagName === 'TEXTAREA';
        const value = () => normalize(plain ? input.value : input.innerText);
        if (value() && value() !== text) return fail('draft');
        if (action === 'stage') {
            if (!value()) {
                input.focus();
                if (actualSource() !== source || !shown(input) || value()) return fail('changed');
                if (plain) {
                    Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype,'value').set.call(input, text);
                    input.dispatchEvent(new Event('input', {bubbles:true}));
                } else {
                    const transfer = new DataTransfer();
                    transfer.setData('text/plain', text);
                    const accepted = input.dispatchEvent(new ClipboardEvent('paste',
                        {bubbles:true, cancelable:true, clipboardData:transfer}));
                    if (accepted && !value() && document.activeElement === input)
                        document.execCommand('insertText', false, text);
                }
            }
            return {code:'staged'};
        }
        if (value() !== text) return fail('text');
        return submit(area, '[data-e2e="message-send-button"],[data-e2e="dm-new-chat-send"],' +
            'button[aria-label="send" i],button[aria-label="kirim" i],button[aria-label="send message" i],button[aria-label="kirim pesan" i]');
    }

    // Only tick explicit selection controls in a real Forward chooser.
    // Never guess by display name for a personal account or click row-level Send.
    const roots = dialogs.filter(el => !dialogs.some(other => other !== el && other.contains(el)));
    if (roots.length !== 1) return fail('picker');
    const modal = roots[0];
    const title = modal.getAttribute('aria-label') || modal.innerText.split('\n')[0];
    if (!modal.matches('[data-e2e="forward-dialog"],[class*="ForwardModal"]') &&
        !/^(forward|teruskan|teruskan pesan|forward message|forward to|teruskan ke)$/i.test(title.trim())) return fail('picker');
    const counter = (modal.innerText || '').match(/(?:^|\s|\()(\d+)\s*\/\s*(\d+)(?=\s|\)|$)/m);
    const limit = Number(modal.getAttribute('data-max-recipients') || counter?.[2]);
    if (limit > 0 && keys.length > limit) return {code:'limit', limit};
    const preview = all(modal, '[data-e2e="forward-message-preview"],[data-e2e="forward-text"],[class*="ForwardMessagePreview"]').filter(shown);
    if (preview.length && (preview.length !== 1 || normalize(preview[0].innerText) !== text)) return fail('preview');
    const controls = all(modal, 'input[type="checkbox"],[role="checkbox"][aria-checked],[role="option"][aria-selected]')
        .filter(el => !el.querySelector('input[type="checkbox"],[role="checkbox"][aria-checked]'));
    if (!controls.length) return fail('controls');
    const matches = new Map();
    const picked = new Set();
    for (const control of controls) {
        const checked = control.checked === true || control.getAttribute('aria-checked') === 'true' ||
            control.getAttribute('aria-selected') === 'true';
        const row = control.closest('[data-e2e="forward-recipient"],[data-e2e="user-list-item"],li,[role="listitem"],[role="option"],label,[class*="UserItem"],[class*="RecipientItem"]');
        if (!shown(row) || !modal.contains(row)) {
            if (checked) return fail('extra');
            continue;
        }
        const lines = row.innerText.split('\n').map(normalize).filter(Boolean);
        const handles = new Set(lines.filter(line => /^@[a-zA-Z0-9._]{1,24}$/.test(line)).map(line => line.slice(1).toLowerCase()));
        for (const link of all(row, 'a[href*="/@"]').filter(shown)) {
            const url = new URL(link.href, location.href);
            const match = url.pathname.match(/^\/@([a-zA-Z0-9._]{1,24})\/?$/);
            if (url.origin === location.origin && match) handles.add(match[1].toLowerCase());
        }
        const group = row.matches('[data-type="group"],[data-e2e*="group"]') ||
            lines.some(line => /^\d+\s+(anggota|members?)$/i.test(line));
        const key = handles.size === 1 && !group ? [...handles][0] :
            group && !handles.size && lines[0] ? groupKey(lines[0]) : '';
        if (checked && !keys.includes(key)) return fail('extra');
        if (!keys.includes(key)) continue;
        if (matches.has(key)) return fail('ambiguous');
        matches.set(key, control);
        if (checked) picked.add(key);
    }
    const total = modal.getAttribute('data-selected-count') ?? counter?.[1];
    if (total != null && Number(total) !== picked.size) return fail('extra');
    if (matches.size !== keys.length) return {code:'missing', count:matches.size};
    if (picked.size < keys.length) {
        if (action !== 'stage' || picked.size <= request.previous) return fail('changed');
        const control = matches.get(keys.find(key => !picked.has(key)));
        if (!shown(control) || disabled(control)) return fail('disabled');
        control.click();
        return {code:'selecting', count:picked.size};
    }
    // With no message preview or no reliable selection total, leave the
    // final tap to the user in TikTok. Virtual lists can hide extra checks.
    if (preview.length !== 1 || total == null) return fail('manual');
    return submit(modal, '[data-e2e="forward-send-button"],button[aria-label="forward" i],button[aria-label="teruskan" i],button[type="submit"]');
})
