// Shared by delivery and read-only diagnostics. No draft or message text is read here.
(() => {
    const panels = '[data-e2e="dm-new-chatbox"],[data-e2e="dm-chatbox"],[data-e2e="chat-box"]';
    const editors = '[data-e2e="dm-new-chat_bottom"],[data-e2e="message-input-area"],[data-e2e="dm-new-chat-bottom"]';
    const interactive = 'button,[role="button"],input[type="submit"]';
    const rendered = el => el.isConnected && el.getClientRects().length && !el.closest('[hidden],[inert]') &&
        getComputedStyle(el).visibility === 'visible' &&
        (el.checkVisibility ? el.checkVisibility({checkOpacity:true}) : getComputedStyle(el).opacity !== '0');
    const shown = el => rendered(el) && !el.closest('[aria-hidden="true"]');
    const all = (root, selector) => Array.from(root.querySelectorAll(selector)).filter(shown);
    const enabled = el => !el.readOnly && !el.closest(':disabled,[disabled],[aria-disabled="true"],[aria-busy="true"],[data-disabled="true"]') &&
        getComputedStyle(el).pointerEvents !== 'none';
    const areas = all(document, editors).filter(el => el.closest(panels));
    // The send icon can be a sibling of the inner input area in the same footer.
    const area = areas.find(el => areas.every(child => el.contains(child)));
    const pane = area?.closest(panels);
    const fields = area ? all(area,'textarea,[contenteditable="true"]') : [];
    const input = fields.length === 1 ? fields[0] : null;
    const methods = new Map();
    const disabled = new Set();
    const icons = new Set();
    const sendLabel = /^(?:send(?: (?:a |the )?message)?|kirim(?: pesan)?)(?:\s*\((?:enter|return)\))?$/i;
    const other = /emoji|sticker|stiker|image|photo|gambar|foto|attachment|attach|upload|video|gif|voice|search|sisip|unggah|like|heart|share/i;
    const marker = /^(?:(?:dm-new-chat|dm-new|dm-chat|message-input|message)-)?send(?:-message)?(?:-button|-btn|-icon)?$/i;
    const marked = el => marker.test((el.getAttribute('data-e2e') || '').replace(/_/g,'-'));
    const sendClass = /(?:^|[\s-])(?:(?:Div|Button|Icon)?(?:Message)?(?:SendButton|SendIcon|SendMessageButton)(?:Wrapper)?|ButtonSend|SvgSend)(?=$|[\s-])/;
    const attrs = el => ['aria-label','title','data-e2e','data-icon','name'].map(a => el.getAttribute(a) || '');
    if (area) for (const node of area.querySelectorAll(interactive + ',[aria-label],[title],[data-e2e],[data-icon],[class*="Send"],svg')) {
        if (node.closest('textarea,[contenteditable="true"]') || !rendered(node)) continue;
        // Some versions use a labeled wrapper around a decorative SVG. Ignore
        // hidden variants of the icon even if their parent is visible.
        let button = node.closest(interactive);
        if (!button) {
            button = node;
            for (let parent = node.parentElement; parent && parent !== area; parent = parent.parentElement) {
                if (marked(parent) || sendClass.test(parent.getAttribute('class') || '') ||
                    sendLabel.test((parent.getAttribute('aria-label') || '').trim())) {
                    button = parent;
                    break;
                }
            }
        }
        if (!area.contains(button) || !shown(button) || button.closest('a[href]')) continue;
        if (node.matches('svg')) icons.add(button);
        const labels = [...attrs(node), ...attrs(button)];
        if (other.test(labels.join(' '))) continue;
        const icon = node.getAttribute('data-icon') || '';
        const title = node.matches('svg') ? node.querySelector('title')?.textContent : '';
        const caption = node.matches('button,[role="button"]') && !node.querySelector('textarea,[contenteditable]') ?
            node.innerText : '';
        let method = 0;
        if (marked(node)) method = 1;
        else if ([...labels.slice(0,2), title, caption].some(v => sendLabel.test((v || '').trim().replace(/\s+/g,' ')))) method = 2;
        else if (/^(send|paper-plane|paper-airplane)$/i.test(icon) || sendClass.test(node.getAttribute('class') || '')) method = 3;
        else if (node.matches('button[type="submit"],input[type="submit"]') && input && node.form &&
            input.closest('form') === node.form && area.contains(node.form) && !node.hasAttribute('formaction') &&
            !node.querySelector('svg,img,[data-icon],[aria-label],[title]') && !labels.some(Boolean) && !caption.trim()) method = 4;
        if (!method) continue;
        // A nested SVG and its button describe a single actionable control.
        if (!enabled(button) || node.closest('[aria-disabled="true"],[disabled],[data-disabled="true"]')) disabled.add(button);
        methods.set(button, Math.min(method, methods.get(button) || method));
    }
    const buttons = [...methods.keys()];
    const send = buttons.length === 1 ? buttons[0] : null;
    return {area, pane, fields, input, buttons, send,
        editable:!!input && enabled(input), sendEnabled:!!send && !disabled.has(send),
        method:methods.get(send) || 0, icons:icons.size};
})
