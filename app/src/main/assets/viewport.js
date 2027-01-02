// Locking manual composition and locking the outer scroll are independent.
// Leave both native chat scrollers, their spacers and any existing draft intact.
((outer, touch = false, restore = false, desktopWidth = 0) => {
    const key = '__zakzInboxLayout';
    const inbox = () => location.protocol === 'https:' &&
        /^(www\.)?tiktok\.com$/.test(location.host) && /^\/messages(?:\/|$)/.test(location.pathname);
    const root = document.documentElement;
    const visual = window.visualViewport;
    // Let Chromium fit the declared width. A hand-computed reciprocal density
    // rounds differently from WebView at fractional densities (e.g. 520 dpi).
    const metaKey = '__zakzDesktopViewport';
    function releaseMeta() {
        const saved = window[metaKey];
        if (!saved) return;
        if (saved.node.content === saved.applied) {
            if (saved.added) saved.node.remove();
            else if (saved.original === null) saved.node.removeAttribute('content');
            else saved.node.content = saved.original;
        }
        delete window[metaKey];
    }
    if (desktopWidth && inbox() && document.head) {
        const applied = 'width=' + desktopWidth + ',user-scalable=no';
        const existing = document.head.querySelector('meta[name="viewport" i]');
        if (!existing || existing.content !== applied) {
            const node = existing || document.createElement('meta');
            window[metaKey] = {node, added:!existing, original:node.getAttribute('content'), applied};
            node.name = 'viewport';
            node.content = applied;
            if (!existing) document.head.appendChild(node);
        }
    } else releaseMeta();
    const footer = '[data-e2e="dm-new-chat_bottom"],[data-e2e="message-input-area"],[data-e2e="dm-new-chat-bottom"]';
    const pane = '[data-e2e="dm-new-chatbox"],[data-e2e="dm-chatbox"],[data-e2e="chat-box"]';
    const sensitive = el => el instanceof Element && (el.closest(footer) ||
        (el.closest(pane) && el.closest('footer,textarea,[contenteditable="true"],[data-e2e="message-send-button"]')));
    const reset = blur => {
        if (blur && sensitive(document.activeElement)) document.activeElement.blur();
        if (window.scrollY || window.scrollX) window.scrollTo({top:0, left:0, behavior:'instant'});
        if (document.body) {
            document.body.scrollTop = 0;
            document.body.scrollLeft = 0;
        }
        // A scaled WebView can pan its visual viewport while scrollY stays
        // zero. Align only the root so neither nested scroller is moved.
        if (visual && (visual.offsetTop > 1 || visual.offsetLeft > 1))
            root.scrollIntoView({block:'start', inline:'start', behavior:'instant'});
    };
    if (!inbox() || !document.body) { window[key]?.dispose(); return; }
    if (restore) reset(true);
    if (!outer && !touch) { window[key]?.dispose(); return; }
    if (window[key]) { window[key].update(outer, touch); return; }
    const style = document.createElement('style');
    style.textContent = `
        html[data-zakz-lock], html[data-zakz-lock] body {
            box-sizing:border-box!important;
            height:100%!important; min-height:0!important; margin:0!important;
            overflow:hidden!important; overscroll-behavior:none!important;
        }
    `;
    const inputs = ['pointerdown','touchstart','mousedown','click','dblclick','contextmenu','keydown'];
    let protect = false;
    // Focusing the web editor may pan an overflow-hidden page even without
    // showing the Android keyboard. Ignore scrolls of the list and history.
    let frame = 0;
    function keepOrigin(event) {
        if (frame || !protect || !root.hasAttribute('data-zakz-lock')) return;
        if (event.target !== document && event.target !== document.body &&
            event.target !== root && event.target !== visual) return;
        frame = requestAnimationFrame(() => {
            if (protect && root.hasAttribute('data-zakz-lock') && inbox()) reset(false);
            frame = 0;
        });
    }
    function guard(event) {
        // An explicit, pre-verified queue action is independent of human taps.
        if (!protect || !event.isTrusted || !inbox() || !sensitive(event.target)) return;
        if (event.cancelable) event.preventDefault();
        event.stopImmediatePropagation();
    }
    function apply() {
        if (!inbox()) { dispose(); return; }
        if (!document.querySelector('[data-e2e="dm-new-conversation-item"],[data-e2e="conversation-item"],[data-e2e="chat-list-item"],' + pane)) return;
        observer.disconnect();
        reset(false);
        if (!style.isConnected) document.head.appendChild(style);
        root.setAttribute('data-zakz-lock', '');
    }
    function update(lock, manual) {
        if (manual && !protect) reset(true);
        protect = manual;
        root.toggleAttribute('data-zakz-touch', protect);
        if (!lock) {
            observer.disconnect();
            root.removeAttribute('data-zakz-lock');
            style.remove();
        } else if (!style.isConnected) {
            observer.observe(document.body, {childList:true, subtree:true});
            apply();
        }
    }
    function dispose() {
        update(false, false);
        if (frame) cancelAnimationFrame(frame);
        visual?.removeEventListener('scroll', keepOrigin);
        visual?.removeEventListener('resize', keepOrigin);
        window.removeEventListener('scroll', keepOrigin, true);
        window.removeEventListener('popstate', checkRoute);
        for (const type of inputs) window.removeEventListener(type, guard, true);
        delete window[key];
    }
    function checkRoute() { if (!inbox()) { releaseMeta(); dispose(); } }
    const observer = new MutationObserver(apply);
    window[key] = {dispose, update};
    window.addEventListener('scroll', keepOrigin, {capture:true, passive:true});
    visual?.addEventListener('scroll', keepOrigin, {passive:true});
    visual?.addEventListener('resize', keepOrigin, {passive:true});
    for (const type of inputs) window.addEventListener(type, guard, {capture:true, passive:false});
    window.addEventListener('popstate', checkRoute);
    update(outer, touch);
})
