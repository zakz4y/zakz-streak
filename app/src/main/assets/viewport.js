// Preserve TikTok's own dimensions, scroll containers and virtual row spacers.
(enabled => {
    const key = '__zakzInboxLayout';
    const inbox = () => location.protocol === 'https:' &&
        /^(www\.)?tiktok\.com$/.test(location.host) && /^\/messages(?:\/|$)/.test(location.pathname);
    if (!enabled || !inbox()) { window[key]?.dispose(); return; }
    if (window[key] || !document.body) return;
    const style = document.createElement('style');
    style.textContent = `
        html[data-zakz-lock], html[data-zakz-lock] body {
            box-sizing:border-box!important;
            height:100vh!important; height:100dvh!important;
            min-height:0!important; margin:0!important;
            overflow:hidden!important; overscroll-behavior:none!important;
        }
    `;
    function apply() {
        if (!inbox()) { dispose(); return; }
        if (!document.querySelector('[data-e2e="dm-new-conversation-item"],[data-e2e="conversation-item"],[data-e2e="chat-list-item"],[data-e2e="dm-new-chatbox"],[data-e2e="dm-chatbox"],[data-e2e="chat-box"]')) return;
        observer.disconnect();
        if (window.scrollY || window.scrollX) window.scrollTo(0, 0);
        document.head.appendChild(style);
        document.documentElement.setAttribute('data-zakz-lock', '');
    }
    function dispose() {
        observer.disconnect();
        window.removeEventListener('popstate', checkRoute);
        document.documentElement.removeAttribute('data-zakz-lock');
        style.remove();
        delete window[key];
    }
    function checkRoute() { if (!inbox()) dispose(); }
    const observer = new MutationObserver(apply);
    window[key] = {dispose};
    observer.observe(document.body, {childList:true, subtree:true});
    window.addEventListener('popstate', checkRoute);
    apply();
})
