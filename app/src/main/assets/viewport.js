// Applied only to desktop Messages. Leave login, other routes and pinch zoom alone.
(enabled => {
    const key = '__zakzInboxLayout';
    const inInbox = () => location.protocol === 'https:' &&
        /^(www\.)?tiktok\.com$/.test(location.host) && /^\/messages(?:\/|$)/.test(location.pathname);
    if (!enabled || !inInbox()) { window[key]?.dispose(); return; }
    if (window[key]) { window[key].refresh(); return; }
    if (!document.body) return;
    const paneSelector = '[data-e2e="dm-new-chatbox"],[data-e2e="dm-chatbox"],[data-e2e="chat-box"]';
    const rowSelector = '[data-e2e="dm-new-conversation-item"],[data-e2e="conversation-item"],[data-e2e="chat-list-item"]';
    const marker = 'data-zakz-layout';
    const style = document.createElement('style');
    style.textContent = `
        html[data-zakz-layout="root"],html[data-zakz-layout="root"] body {
            height:100vh!important; height:100dvh!important; min-height:0!important;
            overflow:hidden!important; overscroll-behavior:none!important; margin:0!important;
        }
        [data-zakz-layout="frame"],[data-zakz-layout="pane"],[data-zakz-layout="sidebar"] {
            box-sizing:border-box!important; min-height:0!important;
            height:var(--zakz-room)!important; max-height:var(--zakz-room)!important;
            overflow:hidden!important;
        }
        [data-zakz-layout="sidebar"] {
            overflow-y:auto!important; overscroll-behavior-y:contain!important;
            touch-action:pan-y pinch-zoom!important;
        }
        [data-zakz-layout="pane"] [role="log"] {min-height:0; overscroll-behavior-y:contain;}
    `;
    document.head.appendChild(style);
    const marked = new Map();
    const clear = el => {
        el.removeAttribute(marker);
        el.style.removeProperty('--zakz-room');
        marked.delete(el);
    };
    let frame;
    function apply() {
        frame = null;
        if (!inInbox()) return dispose();
        const row = Array.from(document.querySelectorAll(rowSelector)).find(el => el.getClientRects().length);
        const pane = Array.from(document.querySelectorAll(paneSelector)).find(el => el.getClientRects().length);
        const next = new Map();
        if (row && !pane?.contains(row)) {
            let list;
            for (let n = row.parentElement; n && n !== document.body && !n.contains(pane); n = n.parentElement) {
                if (/(auto|scroll|overlay)/.test(getComputedStyle(n).overflowY) ||
                    n.matches('[data-e2e="chat-list"],[data-e2e="conversation-list"],[class*="DivListContainer"]')) {
                    list = n; break;
                }
            }
            list ??= row.closest('aside,[role="list"]') || row.parentElement;
            if (list && list !== document.body && !list.contains(pane)) {
                next.set(document.documentElement, 'root');
                // Clamp the common parent and outer wrappers, never a virtual list's spacer.
                let container = list.parentElement;
                while (container && pane && !container.contains(pane)) container = container.parentElement;
                for (let n = container; n && n !== document.body && n !== document.documentElement; n = n.parentElement)
                    next.set(n, 'frame');
                next.set(list, 'sidebar');
                if (pane) next.set(pane, 'pane');
            }
        }
        for (const el of marked.keys()) if (!next.has(el)) clear(el);
        if (!marked.size && next.size && window.scrollY) window.scrollTo(0, 0);
        for (const [el, role] of next) {
            if (role !== 'root') {
                const room = Math.max(1, innerHeight - Math.max(0, el.getBoundingClientRect().top)) + 'px';
                if (el.style.getPropertyValue('--zakz-room') !== room) el.style.setProperty('--zakz-room', room);
            }
            if (marked.get(el) !== role) el.setAttribute(marker, role);
            marked.set(el, role);
        }
    }
    function refresh() { if (frame == null) frame = requestAnimationFrame(apply); }
    const observer = new MutationObserver(refresh);
    function dispose() {
        observer.disconnect();
        cancelAnimationFrame(frame);
        window.removeEventListener('resize', refresh);
        window.removeEventListener('popstate', refresh);
        for (const n of marked.keys()) clear(n);
        style.remove();
        delete window[key];
    }
    window[key] = {refresh, dispose};
    observer.observe(document.body, {childList:true, subtree:true});
    window.addEventListener('resize', refresh);
    window.addEventListener('popstate', refresh);
    apply();
})
