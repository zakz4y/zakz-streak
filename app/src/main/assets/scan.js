// Each call is synchronous. Only 'open' may click, and only on a conversation row.
((command, index, inspectComposer) => {
    const all = (node, selector) => Array.from(node.querySelectorAll(selector));
    const shown = el => el && el.getClientRects().length > 0 &&
        getComputedStyle(el).visibility !== 'hidden' && !el.closest('[aria-hidden=true]');
    const handle = raw => {
        const value = (raw || '').trim().replace(/^@/, '');
        return /^[a-zA-Z0-9._]{1,24}$/.test(value) && !value.endsWith('.') ? value.toLowerCase() : '';
    };
    const profile = a => {
        try {
            const u = new URL(a.href, location.href);
            const path = u.pathname.match(/^\/@([^/]+)\/?$/);
            return u.origin === location.origin && path ? handle(path[1]) : '';
        } catch { return ''; }
    };
    const userId = '[data-e2e="user-unique-id"],[data-e2e="user-username"],[data-e2e="user-id"],' +
        '[class*="UniqueId"],[class*="UniqueID"],[class*="UserNameId"]';
    const name = '[data-e2e="user-nickname"],[data-e2e="chat-list-item-nickname"],' +
        '[data-e2e="chat-list-item-name"],[class*="Nickname"],[class*="NickName"],[class*="DisplayName"]';
    const chats = '[data-e2e="chat-list"],[data-e2e="conversation-list"],' +
        '[class*="DivChatList"],[class*="DivConversationList"],[class*="DivChatBoxList"]';
    const dmRow = '[data-e2e="dm-new-conversation-item"]';
    const chatRows = dmRow + ',[data-e2e="chat-list-item"],[data-e2e="conversation-item"],' +
        '[class*="DivChatItem"],[class*="DivChatListItem"],[class*="DivConversationItem"]';
    const people = '[role="dialog"],[aria-modal="true"],[data-e2e="following-list"],' +
        '[data-e2e="followers-list"],[data-e2e="friend-list"],[data-e2e="user-list"],' +
        '[class*="DivUserList"],[class*="DivFriendsList"],[class*="DivShareModal"],[class*="DivNewChat"]';
    const rows = 'li,[role="listitem"],[role="option"],[data-e2e="user-list-item"],' +
        '[class*="DivUserItem"],[class*="DivFriendItem"],[class*="DivUserCard"]';
    const isMessages = /^\/messages(?:\/|$)/.test(location.pathname);
    const chatbox = '[data-e2e="dm-new-chatbox"],[data-e2e="dm-chatbox"],[data-e2e="chat-box"]';
    const dialog = all(document, people).filter(shown).find(el =>
        !el.closest(dmRow + ',' + chatbox) && !el.querySelector(chatRows + ',' + chatbox) &&
        el.querySelector('img,a[href*="/@"],' + userId));
    const scrollable = n => n && n.scrollHeight > n.clientHeight + 2 &&
        /(auto|scroll|overlay)/.test(getComputedStyle(n).overflowY);
    const photoOf = img => (img?.currentSrc || img?.src || '').slice(0, 2048);

    // Only inspect identity headers on /messages. Never search the chat body,
    // previews or global profile links for a username.
    const specificHeader = '[class*="ChatHeaderContentWrapper"],[class*="DivChatHeader"],' +
        '[class*="ConversationHeader"],[data-e2e="chat-header"],[data-e2e="conversation-header"],' +
        '[data-e2e^="dm-"][data-e2e*="chat"][data-e2e$="header"],' +
        '[data-e2e="dm-new-chat_top"],[data-e2e="dm-new-chat-top"]';
    const messageArea = '[role="log"],[data-e2e*="message-item"],[data-e2e*="message-bubble"],' +
        '[data-e2e*="chat_bottom"],[data-e2e="dm-new-chat-item"],[data-e2e="dm-new-message-text"],' +
        '[class*="MessageItem"],[class*="MessageBubble"],[contenteditable="true"],textarea,footer';
    const excluded = chatRows + ',[role="dialog"],[aria-modal="true"],[class*="MessageList"],' +
        '[data-e2e*="message-list"],[data-e2e*="chat-main"],[data-e2e*="chat_main"],nav';
    const active = '[aria-selected="true"],[aria-current="true"],[data-active="true"],[data-selected="true"]';
    const blocked = '[aria-hidden="true"],[hidden],[inert],[data-active="false"]';
    const groupLabel = '[data-e2e*="group-name"],[data-e2e*="group_name"],[class*="GroupName"]';

    // Only call this on a bounded identity block, never the sidebar or history.
    // A loading profile, broken handle or member count alone is not a title.
    function groupTitle(el) {
        if (el.closest('[aria-busy="true"]') || el.querySelector('[aria-busy="true"],[role="progressbar"]') ||
            all(el, userId + ',a[href*="/@"]').some(shown) || el.matches('a[href*="/@"]')) return '';
        const visible = part => shown(part) &&
            !part.closest(blocked + ',button,[role="button"],[role="status"],time,svg,script,style');
        const named = all(el, groupLabel + ',' + name).find(visible);
        // Some titles sit in a text node next to the avatar and member count.
        const parts = [];
        const walker = document.createTreeWalker(el, NodeFilter.SHOW_TEXT);
        for (let node = walker.nextNode(); node; node = walker.nextNode()) {
            const text = node.textContent.trim();
            if (text && visible(node.parentElement)) parts.push(text);
        }
        if (parts.some(text => text.startsWith('@'))) return '';
        const title = (named?.innerText || parts[0] || '')
            .split('\n')[0].trim().replace(/\s+/g, ' ');
        if (!title || title.length > 100 || title.startsWith('@') ||
            /^(?:\d+\+?|\d{1,2}[:.]\d{2}(?:\s?[ap]m)?|\(?\d+\s*(?:members?|anggota|participants?|orang)\)?|[·•\-|.…]+)$/i.test(title) ||
            /^(?:loading|memuat|active now|aktif sekarang|online|offline|today|hari ini|yesterday|kemarin)[.…]*$/i.test(title)) return '';
        return title;
    }

    // Only the identity block chosen by locateHeader can confirm the group.
    // A bare title is useful when scanning, but can be a loading personal chat.
    function groupProof(el, title) {
        const visible = n => shown(n) && !n.closest(blocked + ',[aria-busy="true"]');
        if ([el, ...all(el, groupLabel)].some(n => n.matches(groupLabel) && visible(n) &&
            n.innerText.trim().split('\n')[0].replace(/\s+/g, ' ') === title)) return true;
        const count = /^\(?\s*[1-9]\d*\s*(members?|anggota|participants?|orang)\s*\)?$/i;
        // Read a separate subtitle only. A title such as "Team 3 members",
        // a hidden node, a preview or message text must never count as proof.
        return all(el, 'div,span,small,p,strong').some(n => visible(n) &&
            !n.closest('button,[role="status"],' + messageArea) && count.test(n.innerText.trim()));
    }

    function eligible(el) {
        if (el.closest(messageArea) || el.querySelector(messageArea)) return false;
        const container = el.closest(excluded);
        const pane = el.closest(chatbox);
        // Some layouts wrap the entire inbox in a dialog or MessageList.
        // Exclude controls inside the conversation, not its outer shell.
        return !container || (pane && container.contains(pane) && !container.matches(chatRows));
    }

    function profileBlock(node, stats, outside) {
        if (!eligible(node) || node.querySelector('li,[role="listitem"],' + chatRows)) return null;
        stats.top++;
        const has = selector => node.matches(selector) || all(node, selector).some(shown);
        const avatar = has('img,[data-e2e*="avatar"],[class*="Avatar"]');
        const link = has('[role="link"],a[href*="/@"]');
        const metadata = all(node, userId).some(item => shown(item) && handle(item.textContent));
        if (avatar) stats.avatars++;
        if (link) stats.links++;
        if (metadata) stats.ids++;
        if (outside && !(avatar && link)) return null;
        if (!avatar && !link) {
            // No avatar yet. Require an explicit title inside the top block.
            return has(groupLabel + ',' + name) && groupTitle(node) ? node : null;
        }

        // A user can name a group "@something". Require an identity
        // marker, or a distinct name above an explicit @handle.
        const lines = (node.innerText || '').split(/\n+/).map(s => s.trim()).filter(Boolean);
        const parts = all(node, 'span,div,p,small,strong').filter(part =>
            shown(part) && !part.childElementCount && !part.closest('button,' + blocked))
            .map(part => part.textContent.trim()).filter(Boolean);
        const paired = [lines, parts].some(list => list.some((s, i) =>
            i > 0 && !list[i - 1].startsWith('@') && s.startsWith('@') && handle(s)));
        if (paired) stats.pairs++;
        const profileLink = node.matches('a') ? profile(node) :
            all(node, 'a[href*="/@"]').filter(shown).some(profile);
        if (paired || metadata || (avatar && profileLink)) return node;
        return groupTitle(node) ? node : null;
    }

    // For builds with generated class names, inspect only the compact top
    // section. Never descend into history, a scrolling list or the composer.
    function profileAtTop(panel, stats) {
        if (!shown(panel) || panel.closest(blocked)) return null;
        const base = panel.getBoundingClientRect();
        let parent = panel;
        for (let depth = 0; depth < 5; depth++) {
            const node = Array.from(parent.children).find(child =>
                shown(child) && !child.closest(blocked) && child.getBoundingClientRect().height >= 12);
            if (!node || node.matches(messageArea + ',' + excluded + ',ul,ol,li,[role="list"],[role="listitem"]') ||
                scrollable(node)) break;
            const r = node.getBoundingClientRect();
            if (r.top < base.top - 4 || r.top > base.top + 48 || r.right <= base.left || r.left >= base.right) break;
            if (r.height > 132 || node.querySelector(messageArea)) {
                parent = node;
                continue;
            }
            return profileBlock(node, stats, false);
        }
        return null;
    }

    // When the pane starts at the history instead of the title, its direct
    // predecessor must be aligned above it and have both an avatar and a link.
    function profileAbove(panel, stats) {
        const node = panel.previousElementSibling;
        if (!shown(panel) || !shown(node) || panel.closest(blocked) || node.closest(blocked) ||
            node.matches('nav,aside,li,[role="listitem"],' + chatbox) || scrollable(node)) return null;
        const base = panel.getBoundingClientRect();
        const r = node.getBoundingClientRect();
        if (r.height < 24 || r.height > 132 || Math.abs(base.left - r.left) > 24 ||
            Math.abs(base.top - r.bottom) > 16 || r.top < -4 || r.top > 100) return null;
        return profileBlock(node, stats, true);
    }

    function locateHeader() {
        const panes = all(document, chatbox);
        // A specific chat header can be next to the pane. Generic headers must
        // be direct children of a known conversation pane.
        const nodes = new Set(all(document, specificHeader));
        for (const panel of panes) {
            for (const el of all(panel, ':scope > header,:scope > [role="banner"],:scope > [class*="ChatHeader"]'))
                nodes.add(el);
        }
        const stats = {markers:nodes.size, top:0, avatars:0, links:0, ids:0, pairs:0};
        const candidates = Array.from(nodes).filter(eligible);
        stats.rejected = nodes.size - candidates.length;
        const visible = candidates.filter(el => !el.closest(blocked) &&
            (shown(el) || (getComputedStyle(el).display === 'contents' &&
                all(el, 'a,div,span,p').some(shown))));
        // Collapse the wrapper, its title and adjacent header controls into
        // one header. A display:contents parent need not have a box itself.
        const roots = visible.filter(el => !visible.some(other => other !== el && other.contains(el)));
        const fallback = roots.length === 0;
        if (fallback) {
            for (const panel of panes) {
                for (const found of [profileAtTop(panel, stats), profileAbove(panel, stats)]) {
                    if (!found || roots.includes(found)) continue;
                    candidates.push(found);
                    roots.push(found);
                }
            }
        }
        const selected = roots.filter(el => el.matches(active) || el.closest(chatbox)?.matches(active));
        const root = selected.length === 1 ? selected[0] : roots.length === 1 ? roots[0] : null;
        const title = root && all(root, '[class*="ChatHeaderContentWrapper"]').find(shown);
        return {panes, candidates, roots, root, el:title || root, stats, fallback:fallback && !!root};
    }

    function header(located = locateHeader(), diagnostic = false) {
        const {el, root, roots} = located;
        if (!el) return {hasHeader:false, ambiguous:roots.length > 1};
        const ids = new Set();
        const links = el.matches('a') ? [el] : all(el, 'a[href*="/@"]');
        for (const a of links.filter(shown)) ids.add(profile(a));
        for (const id of all(el, userId).filter(shown)) ids.add(handle(id.textContent));
        const lines = (el.innerText || el.textContent || '').split(/\n+/).map(s => s.trim()).filter(Boolean);
        ids.delete('');
        if (!ids.size || located.fallback) {
            const labels = all(el, name + ',[aria-hidden="true"],[hidden],button').map(n => n.textContent.trim());
            for (const line of lines) {
                if (line.startsWith('@') && !labels.includes(line)) ids.add(handle(line));
            }
            // Some versions render the name and @handle in adjacent inline spans.
            for (const part of all(el, 'span,div,p,small,strong').filter(shown)) {
                if (part.childElementCount || part.closest(name + ',button,' + blocked)) continue;
                const text = part.textContent.trim();
                if (text.startsWith('@')) ids.add(handle(text));
            }
        }
        ids.delete('');
        if (ids.size === 0) {
            const groupName = groupTitle(el);
            const groupVerified = !!groupName && groupProof(el, groupName);
            if (diagnostic) return {hasHeader:true, group:!!groupName, groupVerified};
            return groupName ? {hasHeader:true, groupName, groupVerified, photo:photoOf(root.querySelector('img'))} : {hasHeader:true};
        }
        if (diagnostic || ids.size !== 1) return {hasHeader:true, unique:ids.size === 1, ambiguous:ids.size > 1};
        const username = Array.from(ids)[0];
        const label = all(el, name).find(shown)?.textContent.trim() ||
            (lines.length > 1 && !lines[0].startsWith('@') ? lines[0] : '');
        return {hasHeader:true, username, displayName:label.slice(0, 80), photo:photoOf(root.querySelector('img'))};
    }

    // Mounted rows may include a buffer outside the scrollport. Measure the
    // clipped list itself, not the full document or the entire row buffer.
    function sidebarState() {
        const outside = n => shown(n) && !n.closest(chatbox);
        let entries = all(document, dmRow).filter(outside);
        if (!entries.length) entries = all(document, chatRows).filter(outside);
        let box;
        for (let n = entries[0]?.parentElement; n && n !== document.body; n = n.parentElement) {
            if (scrollable(n) && !n.querySelector(chatbox)) { box = n; break; }
        }
        const listSelector = '[class*="DivListContainer"],' + chats;
        if (!box) box = entries[0]?.closest(listSelector);
        if (!entries.length) box = all(document, listSelector)
            .find(n => outside(n) && !n.querySelector(chatbox) && scrollable(n));
        const rect = box?.getBoundingClientRect();
        const top = Math.max(0, rect?.top || 0);
        const bottom = Math.min(innerHeight, rect?.bottom ?? innerHeight);
        const height = Math.max(0, bottom - top);
        let visible = 0, hit = 0, first = bottom, index = -1;
        function opaque(row) {
            if (row.checkVisibility) return row.checkVisibility({checkOpacity:true, checkVisibilityCSS:true});
            for (let n = row; n; n = n.parentElement)
                if (getComputedStyle(n).opacity === '0') return false;
            return true;
        }
        for (const row of entries) {
            const r = row.getBoundingClientRect();
            const y1 = Math.max(r.top, top), y2 = Math.min(r.bottom, bottom);
            if (y2 <= y1 || !r.width || r.right <= 0 || r.left >= innerWidth) continue;
            if (y1 < first) {
                first = y1;
                index = Number(row.closest('[data-index]')?.dataset.index ?? -1);
            }
            visible++;
            if (opaque(row) && row.contains(document.elementFromPoint(
                (Math.max(0, r.left) + Math.min(innerWidth, r.right)) / 2, (y1 + y2) / 2))) hit++;
        }
        const gap = Math.max(0, Math.round(first - top));
        const scroll = Math.round(box?.scrollTop || 0);
        // A virtual spacer can cover just the upper half while the bottom
        // rows remain mounted. Don't treat that partial render as stable.
        const blank = !hit || (!!box && height > 200 && gap >= height * .45);
        return {entries, box, top, bottom, blank,
            stamp:[scroll, Math.round(height), index, visible, gap].join('/'),
            metrics:{sidebarRows:entries.length, sidebarScroll:!!scrollable(box),
                sidebarVisible:visible, sidebarHit:hit, sidebarGap:gap, sidebarBlank:blank,
                sidebarY:scroll, sidebarHeight:Math.round(height)}};
    }
    // Internal to the injected delivery script. Never serialize DOM references.
    const statsKey = '__zakzViewStats';
    if (command === 'deliveryList' || command === 'deliveryReceipt') {
        const state = sidebarState();
        // Only numeric measurements survive the poll. No names, IDs, text,
        // images or DOM nodes are kept in the diagnostic record.
        const vv = window.visualViewport;
        const height = Math.round(vv?.height ?? innerHeight);
        const m = state.metrics;
        const s = window[statsKey] ||= {samples:0, empty:0, after:0,
            minHeight:height, maxOffset:0, minHit:m.sidebarHit, maxGap:0, maxScroll:0};
        s.samples++;
        if (state.blank) {
            s.empty++;
            if (command === 'deliveryReceipt') s.after++;
        }
        s.minHeight = Math.min(s.minHeight, height);
        s.maxOffset = Math.max(s.maxOffset, Math.round(vv?.offsetTop || 0));
        s.minHit = Math.min(s.minHit, m.sidebarHit);
        s.maxGap = Math.max(s.maxGap, m.sidebarGap);
        s.maxScroll = Math.max(s.maxScroll, m.sidebarY);
        return state;
    }

    // The outer DM list is often a reverse flex column. The actual scrolling
    // element is inside it. Never walk up into the page or the contact list.
    function historyState() {
        const lists = all(document, '[data-e2e="dm-new-message-list"]')
            .filter(n => n.closest(chatbox) && shown(n) && !n.closest(blocked));
        if (lists.length !== 1) return {ambiguous:lists.length > 1};
        const list = lists[0];
        const items = all(list, '[data-e2e="dm-new-chat-item"]');
        const tail = items[items.length - 1];
        let box;
        for (let n = tail?.parentElement; n && list.contains(n); n = n.parentElement) {
            if (scrollable(n)) { box = n; break; }
        }
        const reverse = !!box && getComputedStyle(box).flexDirection === 'column-reverse';
        const gap = box ? Math.max(0, Math.round(reverse ? -box.scrollTop :
            box.scrollHeight - box.clientHeight - box.scrollTop)) : 0;
        const busy = list.matches('[aria-busy="true"]') ||
            all(list, '[role="progressbar"],[data-e2e="dm-new-message-loading"]')
                .some(n => !n.closest('[data-e2e="dm-new-chat-item"]') && shown(n));
        const stamp = [items.length, (box || list).scrollHeight, (box || list).clientHeight, gap].join('/');
        return {list, box, tail, reverse, busy, gap, stamp, count:items.length};
    }
    if (command === 'deliveryHistory') return historyState();

    // Dedicated read-only command. Return scalar metrics only, never text,
    // attributes, URLs, profile details, or HTML from the page.
    if (command === 'diagnose') {
        if (!isMessages || dialog) return {messages:isMessages, dialog:!!dialog};
        const located = locateHeader();
        const {panes, candidates, roots, root, el} = located;
        const status = header(located, true);
        const viewport = window.visualViewport;
        const rect = el?.getBoundingClientRect();
        const pane = panes.find(node => shown(node) && !node.closest(blocked))?.getBoundingClientRect();
        // Inspect controls by presence and state only. Never read the draft.
        const controls = inspectComposer();
        const history = historyState();
        const stats = window[statsKey] || {};
        const metric = key => Number.isFinite(stats[key]) ? stats[key] : 0;
        return {
            polls:metric('samples'), emptyPolls:metric('empty'), emptyAfter:metric('after'),
            minHeight:metric('minHeight'), maxOffset:metric('maxOffset'), minHit:metric('minHit'),
            maxGap:metric('maxGap'), maxScroll:metric('maxScroll'),
            ...located.stats, fallback:located.fallback,
            dmItems:history.count ?? 0, dmGap:history.gap ?? 0, dmList:!!history.list,
            dmTexts:history.list ? all(history.list, '[data-e2e="dm-new-message-text"]').length : 0,
            layoutHeight:innerHeight, outerLocked:document.documentElement.hasAttribute('data-zakz-lock'),
            ...sidebarState().metrics,
            fields:controls.fields.length, editable:controls.editable,
            sendButtons:controls.buttons.length, sendEnabled:controls.sendEnabled,
            sendMethod:controls.method, icons:controls.icons, touchLocked:document.documentElement.hasAttribute('data-zakz-touch'),
            visibleHeight:Math.round(viewport?.height ?? innerHeight), offsetY:Math.round(viewport?.offsetTop || 0),
            scrollY:Math.round(window.scrollY),
            messages:true, rows:all(document, dmRow).filter(shown).length,
            panes:panes.length, boxes:panes.filter(el => el.getClientRects().length > 0).length,
            candidates:candidates.length, headers:roots.length,
            blocked:candidates.filter(el => el.closest(blocked)).length,
            inside:!!root?.closest(chatbox), selected:status.hasHeader,
            unique:!!status.unique, group:!!status.group, groupVerified:!!status.groupVerified, ambiguous:!!status.ambiguous,
            width:Math.round(viewport?.width || innerWidth),
            layout:innerWidth, scroll:Math.round(viewport?.pageLeft ?? scrollX),
            paneWidth:Math.round(pane?.width || 0),
            paneX:Math.round((pane?.left || 0) - (viewport?.offsetLeft || 0)),
            x:Math.round((rect?.left || 0) - (viewport?.offsetLeft || 0))
        };
    }

    // Reuse the same identity checks immediately before each delivery action.
    if (command === 'deliveryHeader') return isMessages ? header() : {error:'changed'};

    if (command === 'header' || command === 'open' || command === 'top') {
        if (!isMessages || dialog) return {error:'changed'};
        if (command === 'header') return header();
    }
    const inbox = isMessages && !dialog ? all(document, dmRow).filter(el =>
        shown(el) && !el.closest(chatbox)) : [];
    if (inbox.length) {
        let box = inbox[0].closest('[class*="DivListContainer"]');
        for (let n = inbox[0].parentElement; n && n !== document.body; n = n.parentElement) {
            if (scrollable(n)) { box = n; break; }
        }
        if (command === 'reset' || command === 'top') {
            if (box) box.scrollTop = 0;
            return {source:'inbox'};
        }
        if (command !== 'open' || !Number.isInteger(index) || index < 0 || index >= 100)
            return {error:'changed'};
        const numbered = inbox.some(el => el.closest('[data-index]'));
        const row = numbered ? inbox.find(el => el.closest('[data-index]')?.dataset.index === String(index))
            : inbox[index];
        if (!row) {
            const bottom = !box || box.scrollTop + box.clientHeight >= box.scrollHeight - 2;
            if (box && numbered && Number(inbox[0].closest('[data-index]')?.dataset.index) > index) {
                box.scrollTop = Math.max(0, box.scrollTop - 140);
                return {wait:true};
            }
            if (box && !bottom) box.scrollTop += Math.min(280, Math.max(1, box.clientHeight * .75));
            return {wait:true, bottom};
        }
        const before = header();
        const avatarUrl = photoOf(row.querySelector('img'));
        const alreadyActive = row.matches(active) || !!row.closest('[data-index]')?.matches(active) ||
            (!!before.photo && avatarUrl === before.photo &&
                inbox.filter(r => photoOf(r.querySelector('img')) === avatarUrl).length === 1);
        row.click();
        return {previous:before.username || '', previousGroup:before.groupName || '', alreadyActive};
    }
    if (command === 'open') return {wait:true};
    if (command === 'top') return {error:'changed'};
    const chat = isMessages && (all(document, chats).find(el => shown(el) && !el.matches(chatRows)) ||
        all(document, chatRows).find(shown)?.parentElement);
    const root = dialog || chat;
    if (!root) return {error: 'list'};

    const rowSelector = dialog ? rows : chatRows;
    const rowSet = new Set(all(root, rowSelector).filter(el => {
        const parentRow = el.parentElement.closest(rowSelector);
        return shown(el) && (!parentRow || parentRow === root || !root.contains(parentRow));
    }));
    // TikTok sometimes virtualizes rows without list semantics. Use the avatar's smallest
    // parent with profile metadata. Never walk the entire inbox or message pane.
    for (const img of all(root, 'img').filter(shown)) {
        const parentRow = img.closest(rowSelector);
        if (parentRow && parentRow !== root && root.contains(parentRow)) continue;
        for (let n = img.parentElement; n && n !== root; n = n.parentElement) {
            if (n.querySelectorAll('img').length > 1) break;
            if (n.querySelector('a[href*="/@"],' + userId) || (n.matches('a[href*="/@"]') && n.parentElement === root) ||
                (dialog && n.querySelector('span,p,strong') && n.getBoundingClientRect().height >= 32)) {
                rowSet.add(n);
                break;
            }
        }
    }
    if (!rowSet.size && dialog) {
        for (const a of all(root, 'a[href*="/@"]').filter(shown)) rowSet.add(a);
    }
    const entries = Array.from(rowSet);
    if (!entries.length && command === 'reset') return {error:'list'};
    let box = root;
    for (let n = entries[0]?.parentElement; n && root.contains(n); n = n.parentElement) {
        if (scrollable(n)) { box = n; break; }
    }
    if (!scrollable(box) && scrollable(root.parentElement) && root.parentElement !== document.body)
        box = root.parentElement;
    const source = dialog ? 'people' : 'messages';
    if (command === 'reset') {
        box.scrollTop = 0;
        return {source};
    }
    if (source !== command) return {error:'changed'};
    const bounds = box.getBoundingClientRect();
    const items = [];
    let skipped = 0;
    for (const row of entries) {
        const rect = row.getBoundingClientRect();
        if (rect.bottom <= bounds.top || rect.top >= bounds.bottom || !rect.height) continue;
        const avatar = row.querySelector('img');
        // In chat rows, a profile URL must belong to the avatar or name, never a message link.
        const links = row.matches('a') ? [row] : all(row, 'a[href*="/@"]').filter(a =>
            dialog || a.contains(avatar) || a.querySelector(name) || a.closest(name));
        const identities = links.filter(shown).map(profile).filter(Boolean);
        for (const el of all(row, userId).filter(shown)) {
            const id = handle(el.textContent);
            if (id) identities.push(id);
        }
        if (dialog && !identities.length) {
            for (const el of all(row, 'p,span,strong,small,div').filter(el => !el.childElementCount && shown(el))) {
                const text = el.textContent.trim();
                if (text.startsWith('@') && handle(text) && !el.closest(name)) identities.push(handle(text));
            }
        }
        if (new Set(identities).size !== 1) { skipped++; continue; }
        const username = identities[0];
        const label = all(row, name).find(shown) || (dialog && all(row, 'strong,span,p').find(el =>
            shown(el) && !el.childElementCount && !el.closest('button') &&
            !el.matches(userId) && handle(el.textContent) !== username && el.textContent.trim()));
        const displayName = label ? label.textContent.trim().slice(0, 80) : '';
        const photo = photoOf(avatar);
        items.push({username, displayName, photo});
    }
    const pos = Math.round(box.scrollTop);
    const bottom = box.scrollHeight - box.clientHeight - pos < 3;
    if (!bottom) box.scrollTop += Math.max(1, Math.floor(box.clientHeight * .75));
    return {source, items, skipped, pos, bottom};
})
