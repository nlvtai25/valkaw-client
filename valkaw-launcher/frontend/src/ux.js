import {
    GetSystemMemoryMB,
    GetGameState,
    GetGameLogs,
    StopGame,
    OpenLogFolder,
    LaunchQuickPlay,
    GetQuickResume,
    SwitchAccount,
    ListJavaRuntimes,
    TestJavaMajor,
    InstallTemurin,
    ListProfileMods,
    ToggleProfileMod,
    CloneInstance,
    ImportMrpackDialog,
    ImportMrpackPath,
    SaveConfig,
    GetResourceBrowserContext,
    SearchModrinth,
    GetModrinthProjectVersions,
    DownloadResource,
    ListModpackInstances,
    LaunchInstance,
    OpenInstanceFolder,
    OpenResourceDir,
} from '../wailsjs/go/core/App';
import { EventsOn } from '../wailsjs/runtime/runtime';

const el = (id) => document.getElementById(id);

let toastSeq = 0;

export function showToast(title, body = '', kind = 'info', ms = 3600) {
    const stack = el('toastStack');
    if (!stack) return;
    const node = document.createElement('div');
    node.className = `toast toast-${kind}`;
    node.dataset.id = String(++toastSeq);
    node.innerHTML = `
        <div class="toast-body">
            <strong>${escapeHtml(title)}</strong>
            ${body ? `<span>${escapeHtml(body)}</span>` : ''}
        </div>
        <button class="toast-close" type="button" aria-label="Dismiss">✕</button>
    `;
    const dismiss = () => {
        node.classList.add('out');
        setTimeout(() => node.remove(), 180);
    };
    node.querySelector('.toast-close').addEventListener('click', dismiss);
    stack.appendChild(node);
    while (stack.children.length > 4) {
        stack.firstElementChild.remove();
    }
    if (ms > 0) setTimeout(dismiss, ms);
}

function escapeHtml(s) {
    return String(s ?? '').replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
}

function formatDuration(ms) {
    const sec = Math.max(0, Math.floor(ms / 1000));
    const m = Math.floor(sec / 60);
    const s = sec % 60;
    return `${String(m).padStart(2, '0')}m ${String(s).padStart(2, '0')}s`;
}

export function initUX(ctx) {
    const { getCfg, setCfg, showPage, applyMode, refreshInstances, launchGame } = ctx;

    /* ==================================================================
       1. Background Idle Pause (0% CPU/GPU FX when hidden/blurred/running)
       ================================================================== */
    let gameRunning = false;
    let windowBlurred = false;

    function syncFxPaused() {
        const paused = document.hidden || windowBlurred || gameRunning;
        document.body.classList.toggle('fx-paused', paused);
        const badge = el('fxPausedBadge');
        if (badge) badge.classList.toggle('hidden', !paused);
    }

    document.addEventListener('visibilitychange', syncFxPaused);
    window.addEventListener('blur', () => { windowBlurred = true; syncFxPaused(); });
    window.addEventListener('focus', () => { windowBlurred = false; syncFxPaused(); });
    syncFxPaused();

    /* ==================================================================
       2. Account Switcher
       ================================================================== */
    const accountBtn = el('accountSwitcherBtn');
    const accountPop = el('accountPopover');
    const accountList = el('accountList');
    const accountInput = el('accountInput');
    const accountAddBtn = el('accountAddBtn');

    function syncAccountUI() {
        const c = getCfg() || {};
        const name = (c.username || 'Player').trim() || 'Player';
        const lbl = el('accountLabel');
        const av = el('accountAvatar');
        const chip = el('userChip');
        const wl = el('welcome');
        if (lbl) lbl.textContent = name;
        if (av) av.textContent = name[0].toUpperCase();
        if (chip) chip.textContent = name;
        if (wl) wl.textContent = `Welcome back, ${name}`;

        if (!accountList) return;
        const saved = Array.isArray(c.savedAccounts) && c.savedAccounts.length
            ? c.savedAccounts
            : [name];
        const unique = [...new Set([name, ...saved])].slice(0, 8);
        accountList.innerHTML = unique.map((u) => {
            const active = u.toLowerCase() === name.toLowerCase();
            return `<button class="account-item${active ? ' active' : ''}" type="button" data-user="${escapeHtml(u)}">
                <span class="account-avatar sm">${escapeHtml(u[0].toUpperCase())}</span>
                <span class="account-item-name">${escapeHtml(u)}</span>
                ${active ? '<span class="account-check">✓</span>' : ''}
            </button>`;
        }).join('');
        accountList.querySelectorAll('.account-item').forEach((btn) => {
            btn.addEventListener('click', () => handleSwitchAccount(btn.dataset.user));
        });
    }

    async function handleSwitchAccount(username) {
        const name = (username || '').trim();
        if (!name) return;
        try {
            const updated = await SwitchAccount(name);
            setCfg(updated);
            syncAccountUI();
            if (accountInput) accountInput.value = '';
            accountPop?.classList.add('hidden');
            showToast('Account switched', `Signed in as ${updated.username}`, 'ok', 2600);
        } catch (e) {
            showToast('Account error', String(e), 'bad');
        }
    }

    accountBtn?.addEventListener('click', (e) => {
        e.stopPropagation();
        syncAccountUI();
        accountPop?.classList.toggle('hidden');
    });
    accountAddBtn?.addEventListener('click', () => handleSwitchAccount(accountInput?.value));
    accountInput?.addEventListener('keydown', (e) => {
        if (e.key === 'Enter') {
            e.preventDefault();
            handleSwitchAccount(accountInput.value);
        }
    });
    document.addEventListener('click', (e) => {
        if (accountPop && !accountPop.classList.contains('hidden') && !e.target.closest('.greet-right')) {
            accountPop.classList.add('hidden');
        }
    });

    /* ==================================================================
       3. Quick Resume ("JUMP BACK IN")
       ================================================================== */
    async function refreshQuickResume() {
        const wrap = el('quickResumeWrap');
        const strip = el('quickResumeStrip');
        if (!wrap || !strip) return;
        let items = [];
        try {
            items = (await GetQuickResume()) || [];
        } catch (_) {
            items = [];
        }
        if (!items.length) {
            wrap.classList.add('hidden');
            strip.innerHTML = '';
            return;
        }
        wrap.classList.remove('hidden');
        strip.innerHTML = items.map((it) => `
            <button class="qr-card" type="button" data-kind="${escapeHtml(it.kind)}" data-target="${escapeHtml(it.target)}">
                <span class="qr-badge ${it.kind === 'multiplayer' ? 'mp' : 'sp'}">${it.kind === 'multiplayer' ? 'MP' : 'SP'}</span>
                <span class="qr-info">
                    <strong>${escapeHtml(it.name)}</strong>
                    <small>${escapeHtml(it.meta || it.target)}</small>
                </span>
                <span class="qr-go">▶</span>
            </button>
        `).join('');
        strip.querySelectorAll('.qr-card').forEach((card) => {
            card.addEventListener('click', async () => {
                const { kind, target } = card.dataset;
                showToast('Launching quick play', target, 'info', 2500);
                try {
                    const res = await LaunchQuickPlay(kind, target);
                    const status = el('status');
                    if (status) status.textContent = res;
                    if (String(res).startsWith('error')) {
                        showToast('Quick play failed', String(res), 'bad');
                    }
                } catch (e) {
                    showToast('Quick play error', String(e), 'bad');
                }
            });
        });
    }

    el('version')?.addEventListener('change', () => setTimeout(refreshQuickResume, 150));
    document.querySelectorAll('input[name="profile"]').forEach((r) => {
        r.addEventListener('change', () => setTimeout(refreshQuickResume, 150));
    });

    /* ==================================================================
       4. Live Console Drawer + Running Dock Controls
       ================================================================== */
    const consoleDrawer = el('consoleDrawer');
    const consoleOutput = el('consoleOutput');
    const consoleDot = el('consoleDot');
    const consoleMeta = el('consoleMeta');
    const runningBar = el('runningBar');
    const runTimer = el('runTimer');
    const playBtn = el('playBtn');
    const stopBtn = el('stopGameBtn');
    let timerInterval = null;
    let startedAtMs = 0;

    function appendConsoleLine(line) {
        if (!consoleOutput) return;
        const nearBottom = consoleOutput.scrollHeight - consoleOutput.scrollTop - consoleOutput.clientHeight < 60;
        const div = document.createElement('div');
        div.className = 'log-line';
        if (/ERROR|FATAL|Exception/i.test(line)) div.classList.add('err');
        else if (/WARN/i.test(line)) div.classList.add('warn');
        div.textContent = line;
        consoleOutput.appendChild(div);
        while (consoleOutput.children.length > 400) {
            consoleOutput.firstElementChild.remove();
        }
        if (nearBottom) consoleOutput.scrollTop = consoleOutput.scrollHeight;
    }

    function applyGameState(state) {
        const running = !!(state && state.running);
        gameRunning = running;
        syncFxPaused();
        runningBar?.classList.toggle('hidden', !running);
        playBtn?.classList.toggle('hidden', running);
        if (consoleDot) consoleDot.classList.toggle('live', running);
        if (timerInterval) {
            clearInterval(timerInterval);
            timerInterval = null;
        }
        if (running) {
            startedAtMs = state.started || Date.now();
            if (consoleMeta) consoleMeta.textContent = `PID ${state.pid || '?'} • ${state.version || ''}`;
            const tick = () => {
                if (runTimer) runTimer.textContent = `Running • ${formatDuration(Date.now() - startedAtMs)}`;
            };
            tick();
            timerInterval = setInterval(tick, 1000);
        } else {
            if (consoleMeta) consoleMeta.textContent = 'Idle';
            // Refresh Play button visibility based on install status when exited.
            const installBtn = el('installBtn');
            if (playBtn && installBtn && installBtn.classList.contains('hidden')) {
                playBtn.classList.remove('hidden');
            }
        }
    }

    function toggleConsole(forceOpen) {
        if (!consoleDrawer) return;
        const open = typeof forceOpen === 'boolean' ? forceOpen : consoleDrawer.classList.contains('hidden');
        consoleDrawer.classList.toggle('hidden', !open);
        el('consoleToggleBtn')?.classList.toggle('active', open);
        if (open && consoleOutput) {
            consoleOutput.scrollTop = consoleOutput.scrollHeight;
        }
    }

    el('consoleToggleBtn')?.addEventListener('click', () => toggleConsole());
    el('consoleCloseBtn')?.addEventListener('click', () => toggleConsole(false));
    el('consoleClearBtn')?.addEventListener('click', () => {
        if (consoleOutput) consoleOutput.innerHTML = '';
    });
    el('consoleCopyBtn')?.addEventListener('click', async () => {
        const text = consoleOutput?.innerText || '';
        try {
            await navigator.clipboard.writeText(text);
            showToast('Console copied', `${text.split('\n').length} lines`, 'ok', 2000);
        } catch (_) {
            showToast('Copy failed', 'Clipboard unavailable', 'bad');
        }
    });
    el('consoleFolderBtn')?.addEventListener('click', async () => {
        try { await OpenLogFolder(); } catch (e) { showToast('Folder error', String(e), 'bad'); }
    });
    stopBtn?.addEventListener('click', async () => {
        stopBtn.disabled = true;
        try {
            await StopGame();
            showToast('Stopping game', 'Sent terminate signal', 'info', 2200);
        } catch (e) {
            showToast('Stop failed', String(e), 'bad');
        } finally {
            stopBtn.disabled = false;
        }
    });

    EventsOn('game:state', (state) => {
        applyGameState(state);
        if (state && state.running) {
            showToast('Game started', `MC ${state.version || ''}`, 'ok', 2200);
        }
    });
    EventsOn('game:log', (line) => appendConsoleLine(String(line)));

    // Toast feedback for resource downloads (only when the modal browser is open
    // so inline Discover installs don't emit duplicate toasts).
    let lastResourceToastPct = -1;
    EventsOn('resource:progress', (file, downloaded, total) => {
        if (!total || total <= 0) return;
        const pct = Math.round((downloaded / total) * 100);
        if (pct === 100 && lastResourceToastPct !== 100) {
            lastResourceToastPct = 100;
            if (!el('resourceModal')?.classList.contains('hidden')) {
                showToast('Download complete', file || 'Resource installed', 'ok', 3000);
            }
        } else if (pct < 100) {
            lastResourceToastPct = pct;
        }
    });

    /* ==================================================================
       5. Settings: 5 Sub-Tabs + Auto-Save + RAM Slider + Java Manager
       ================================================================== */
    const stabs = [...document.querySelectorAll('.stab')];
    const panes = [...document.querySelectorAll('.stab-pane')];

    function setSettingsTab(name) {
        stabs.forEach((b) => b.classList.toggle('active', b.dataset.stab === name));
        panes.forEach((p) => p.classList.toggle('hidden', p.dataset.stabPane !== name));
        if (name === 'java') {
            refreshJavaRuntimes();
            syncRamSliderUI();
        }
    }
    stabs.forEach((b) => b.addEventListener('click', () => setSettingsTab(b.dataset.stab)));
    setSettingsTab('general');

    let configLoaded = false;
    const autoSaveBadge = el('autoSaveBadge');
    let autoSaveTimer = null;
    function markSaving() {
        if (!autoSaveBadge) return;
        autoSaveBadge.textContent = 'Saving…';
        autoSaveBadge.classList.add('saving');
    }
    function markSaved(ok = true) {
        if (!autoSaveBadge) return;
        autoSaveBadge.classList.remove('saving');
        autoSaveBadge.textContent = ok ? '✓ Auto-saved' : '⚠ Save failed';
    }
    function scheduleAutoSave() {
        if (!configLoaded) return;
        markSaving();
        clearTimeout(autoSaveTimer);
        autoSaveTimer = setTimeout(async () => {
            const c = getCfg() || {};
            c.javaPath = el('javaPath')?.value ?? c.javaPath;
            c.gameDir = el('gameDir')?.value ?? c.gameDir;
            c.memoryMB = parseInt(el('memoryMB')?.value) || 4096;
            c.windowWidth = parseInt(el('windowWidth')?.value) || 1600;
            c.windowHeight = parseInt(el('windowHeight')?.value) || 900;
            c.autoUpdate = !!el('autoUpdate')?.checked;
            const ar = document.querySelector('input[name="afterRun"]:checked');
            if (ar) c.afterRun = ar.value;
            try {
                const res = await SaveConfig(c);
                const ok = res === 'ok';
                markSaved(ok);
                if (!ok) showToast('Auto-save failed', res, 'bad');
            } catch (e) {
                markSaved(false);
            }
        }, 350);
    }

    ['javaPath', 'gameDir', 'memoryMB', 'windowWidth', 'windowHeight', 'windowPreset', 'autoUpdate'].forEach((id) => {
        const node = el(id);
        if (!node) return;
        node.addEventListener('input', scheduleAutoSave);
        node.addEventListener('change', scheduleAutoSave);
    });
    document.querySelectorAll('input[name="afterRun"]').forEach((r) => {
        r.addEventListener('change', scheduleAutoSave);
    });

    // RAM Slider scaled to physical system memory.
    let sysMemMB = 16384;
    const ramSlider = el('memorySlider');
    const ramInput = el('memoryMB');
    const ramLabel = el('ramValueLabel');
    const ramRecZone = el('ramRecZone');
    const ramGcSummary = el('ramGcSummary');

    function syncRamSliderUI() {
        if (!ramSlider || !ramInput) return;
        const maxMB = Math.max(4096, Math.min(32768, Math.floor(sysMemMB / 256) * 256));
        ramSlider.min = '1024';
        ramSlider.max = String(maxMB);
        const cur = Math.max(1024, Math.min(maxMB, parseInt(ramInput.value) || 4096));
        ramSlider.value = String(cur);
        if (ramLabel) {
            ramLabel.textContent = `${(cur / 1024).toFixed(1)} GB / ${Math.round(sysMemMB / 1024)} GB`;
        }
        if (ramRecZone) {
            const min = 1024;
            const span = Math.max(1, maxMB - min);
            const leftPct = Math.max(0, ((4096 - min) / span) * 100);
            const rightPct = Math.min(100, ((Math.min(8192, maxMB) - min) / span) * 100);
            ramRecZone.style.left = `${leftPct}%`;
            ramRecZone.style.width = `${Math.max(4, rightPct - leftPct)}%`;
        }
        if (ramGcSummary) {
            const gcNote = cur <= 4096
                ? 'G1GC • 4M regions • fast startup'
                : 'G1GC • 8M regions • AlwaysPreTouch';
            ramGcSummary.textContent = gcNote;
        }
    }

    ramSlider?.addEventListener('input', () => {
        if (!ramInput) return;
        ramInput.value = ramSlider.value;
        syncRamSliderUI();
        scheduleAutoSave();
    });
    ramInput?.addEventListener('input', syncRamSliderUI);

    // Java Runtime Manager table.
    async function refreshJavaRuntimes() {
        const tbody = el('javaManagerTable')?.querySelector('tbody');
        if (!tbody) return;
        tbody.innerHTML = '<tr><td colspan="4" class="muted small">Scanning runtimes…</td></tr>';
        let rows = [];
        try {
            rows = (await ListJavaRuntimes()) || [];
        } catch (e) {
            tbody.innerHTML = `<tr><td colspan="4" class="muted small">Error: ${escapeHtml(e)}</td></tr>`;
            return;
        }
        tbody.innerHTML = rows.map((r) => {
            const cls = r.status === 'Active' ? 'ok' : r.status === 'Installed' ? 'inst' : 'miss';
            const canInstall = r.status === 'Not installed' && r.major >= 17;
            return `<tr>
                <td><strong>Java ${r.major}</strong></td>
                <td class="muted">${escapeHtml(r.mcRange)}</td>
                <td><span class="j-status ${cls}">${escapeHtml(r.status)}</span></td>
                <td class="j-actions">
                    ${r.path ? `<button class="btn ghost small j-test" type="button" data-major="${r.major}">Test</button>` : ''}
                    ${canInstall ? `<button class="btn primary small j-install" type="button" data-major="${r.major}">Install</button>` : ''}
                </td>
            </tr>`;
        }).join('');

        tbody.querySelectorAll('.j-test').forEach((btn) => {
            btn.addEventListener('click', async () => {
                const major = parseInt(btn.dataset.major);
                btn.disabled = true;
                try {
                    const out = await TestJavaMajor(major);
                    showToast(`Java ${major} OK`, out, 'ok', 3500);
                } catch (e) {
                    showToast(`Java ${major} failed`, String(e), 'bad');
                } finally {
                    btn.disabled = false;
                }
            });
        });
        tbody.querySelectorAll('.j-install').forEach((btn) => {
            btn.addEventListener('click', async () => {
                const major = parseInt(btn.dataset.major);
                btn.disabled = true;
                btn.textContent = 'Installing…';
                showToast(`Installing Java ${major}`, 'Downloading Temurin LTS…', 'info', 3500);
                try {
                    const path = await InstallTemurin(major);
                    showToast(`Java ${major} ready`, path, 'ok', 3500);
                    refreshJavaRuntimes();
                } catch (e) {
                    showToast(`Install failed`, String(e), 'bad');
                    btn.disabled = false;
                    btn.textContent = 'Install';
                }
            });
        });
    }
    el('refreshJavaBtn')?.addEventListener('click', refreshJavaRuntimes);

    /* ==================================================================
       6. Discover Page (Full-page Modrinth + Installed Mods toggles)
       ================================================================== */
    const dtabs = [...document.querySelectorAll('.dtab')];
    const browsePane = el('discoverBrowsePane');
    const installedPane = el('discoverInstalledPane');
    let discoverTab = 'mod';
    let installedMods = [];

    function setDiscoverTab(tab) {
        discoverTab = tab;
        dtabs.forEach((b) => b.classList.toggle('active', b.dataset.dtab === tab));
        const isInstalled = tab === 'installed';
        browsePane?.classList.toggle('hidden', isInstalled);
        installedPane?.classList.toggle('hidden', !isInstalled);
        if (isInstalled) refreshInstalledMods();
        else searchDiscover();
    }
    dtabs.forEach((b) => b.addEventListener('click', () => setDiscoverTab(b.dataset.dtab)));

    async function searchDiscover() {
        const grid = el('discoverGrid');
        const status = el('discoverStatus');
        const ctxEl = el('discoverContext');
        if (!grid) return;
        grid.innerHTML = '';
        if (status) status.textContent = 'Searching Modrinth…';
        try {
            const rctx = await GetResourceBrowserContext();
            if (ctxEl) {
                const label = rctx.profileLabel || (rctx.profile === 'vk' ? 'VulkanMod' : 'Sodium');
                ctxEl.textContent = `Minecraft ${rctx.gameVersion || '-'} • ${rctx.loader || 'fabric'} • ${label}`;
            }
            const query = el('discoverQuery')?.value || '';
            const type = discoverTab === 'resourcepack' ? 'resourcepack' : 'mod';
            const loader = type === 'mod' ? (rctx.loader || 'fabric') : '';
            const raw = await SearchModrinth(query, type, rctx.gameVersion || getCfg()?.version || '', loader, 'relevance', 0, 12, '', true);
            const data = JSON.parse(raw);
            const hits = data.hits || [];
            if (!hits.length) {
                if (status) status.textContent = 'No results found.';
                return;
            }
            if (status) status.textContent = `Showing ${hits.length} results for ${type === 'mod' ? 'Mods' : 'Resource Packs'}.`;
            grid.innerHTML = hits.map((h) => {
                const icon = h.icon_url || h.icon_url_png || '';
                const dls = h.downloads ? `${(h.downloads >= 1e6 ? (h.downloads / 1e6).toFixed(1) + 'M' : h.downloads >= 1e3 ? Math.round(h.downloads / 1e3) + 'K' : h.downloads)} dl` : '';
                return `<div class="discover-card">
                    <div class="dc-top">
                        ${icon ? `<img src="${escapeHtml(icon)}" alt="" loading="lazy" referrerpolicy="no-referrer" onerror="this.style.display='none'">` : '<div class="dc-ph">M</div>'}
                        <div class="dc-meta">
                            <strong>${escapeHtml(h.title || h.slug || '')}</strong>
                            <small>${escapeHtml(h.author || h.team || '')}${dls ? ' • ' + dls : ''}</small>
                        </div>
                    </div>
                    <p class="dc-desc">${escapeHtml(h.description || '')}</p>
                    <button class="btn primary small dc-install" type="button" data-slug="${escapeHtml(h.slug || h.project_id || '')}" data-title="${escapeHtml(h.title || h.slug || '')}">Install</button>
                </div>`;
            }).join('');
            grid.querySelectorAll('.dc-install').forEach((btn) => {
                btn.addEventListener('click', async () => {
                    const slug = btn.dataset.slug;
                    const title = btn.dataset.title;
                    btn.disabled = true;
                    btn.textContent = '…';
                    try {
                        const verRaw = await GetModrinthProjectVersions(slug, rctx.gameVersion || getCfg()?.version || '', loader);
                        const vers = JSON.parse(verRaw) || [];
                        const first = vers[0];
                        const file = first && ((first.files || []).find((f) => f.primary) || (first.files || [])[0]);
                        if (!file || !file.url) {
                            showToast('No compatible file', title, 'warn');
                            btn.disabled = false;
                            btn.textContent = 'Install';
                            return;
                        }
                        await DownloadResource(file.url, file.filename, type, slug);
                        btn.textContent = 'Installed';
                        showToast('Installed', `${title} (${file.filename})`, 'ok', 3000);
                        refreshInstalledMods(true);
                    } catch (e) {
                        showToast('Install failed', String(e), 'bad');
                        btn.disabled = false;
                        btn.textContent = 'Install';
                    }
                });
            });
        } catch (e) {
            if (status) status.textContent = 'Search failed: ' + e;
        }
    }

    el('discoverSearchBtn')?.addEventListener('click', searchDiscover);
    el('discoverQuery')?.addEventListener('keydown', (e) => {
        if (e.key === 'Enter') {
            e.preventDefault();
            searchDiscover();
        }
    });

    async function refreshInstalledMods(silent = false) {
        const list = el('installedModsList');
        const status = el('installedModsStatus');
        const badge = el('installedCountBadge');
        try {
            installedMods = (await ListProfileMods()) || [];
        } catch (e) {
            if (!silent && status) status.textContent = 'Failed to list mods: ' + e;
            return;
        }
        if (badge) badge.textContent = String(installedMods.length);
        if (silent) return;
        renderInstalledMods();
    }

    function renderInstalledMods() {
        const list = el('installedModsList');
        const status = el('installedModsStatus');
        if (!list) return;
        const q = (el('installedFilter')?.value || '').trim().toLowerCase();
        const filtered = q
            ? installedMods.filter((m) => m.name.toLowerCase().includes(q) || m.filename.toLowerCase().includes(q))
            : installedMods;
        if (!filtered.length) {
            list.innerHTML = '<div class="inst-empty"><p class="muted small">No installed mods found in this profile.</p></div>';
            if (status) status.textContent = '';
            return;
        }
        if (status) status.textContent = `${filtered.length} mod(s)`;
        list.innerHTML = filtered.map((m) => `
            <div class="imod-row${m.enabled ? '' : ' disabled'}">
                <div class="imod-info">
                    <strong>${escapeHtml(m.name)}</strong>
                    <small>${escapeHtml(m.filename)} • ${m.sizeKB} KB</small>
                </div>
                <div class="imod-right">
                    ${m.conflict ? '<span class="badge-conflict">Conflict</span>' : ''}
                    <label class="toggle-switch" title="${m.enabled ? 'Disable mod' : 'Enable mod'}">
                        <input type="checkbox" data-file="${escapeHtml(m.filename)}" ${m.enabled ? 'checked' : ''} />
                        <span class="slider"></span>
                    </label>
                </div>
            </div>
        `).join('');
        list.querySelectorAll('input[type="checkbox"]').forEach((chk) => {
            chk.addEventListener('change', async () => {
                const file = chk.dataset.file;
                chk.disabled = true;
                try {
                    const enabled = await ToggleProfileMod(file);
                    showToast(enabled ? 'Mod enabled' : 'Mod disabled', file.replace(/\.disabled$/i, ''), 'ok', 2200);
                    await refreshInstalledMods(false);
                } catch (e) {
                    showToast('Toggle failed', String(e), 'bad');
                    chk.checked = !chk.checked;
                    chk.disabled = false;
                }
            });
        });
    }

    el('installedFilter')?.addEventListener('input', renderInstalledMods);
    el('refreshInstalledBtn')?.addEventListener('click', () => refreshInstalledMods(false));

    // Refresh Discover whenever user switches to Resources page.
    document.querySelectorAll('.nav[data-page="resources"]').forEach((btn) => {
        btn.addEventListener('click', () => {
            refreshInstalledMods(true);
            if (discoverTab === 'installed') refreshInstalledMods(false);
            else searchDiscover();
        });
    });

    /* ==================================================================
       7. Instances: Filter, Grid/List Toggle, Clone Button, .mrpack Drop
       ================================================================== */
    const instFilter = el('instFilter');
    const instList = el('instanceList');
    const viewGridBtn = el('instViewGrid');
    const viewListBtn = el('instViewList');
    const dropzone = el('mrpackDropzone');

    function setInstView(mode) {
        if (!instList) return;
        const isGrid = mode === 'grid';
        instList.classList.toggle('inst-grid-view', isGrid);
        instList.classList.toggle('inst-list-view', !isGrid);
        viewGridBtn?.classList.toggle('active', isGrid);
        viewListBtn?.classList.toggle('active', !isGrid);
    }
    viewGridBtn?.addEventListener('click', () => setInstView('grid'));
    viewListBtn?.addEventListener('click', () => setInstView('list'));

    function filterInstanceRows() {
        const q = (instFilter?.value || '').trim().toLowerCase();
        if (!instList) return;
        instList.querySelectorAll('.instance-row').forEach((row) => {
            const text = row.textContent.toLowerCase();
            row.classList.toggle('hidden', !!q && !text.includes(q));
        });
    }
    instFilter?.addEventListener('input', filterInstanceRows);

    // Decorate each rendered instance row with a Clone button via MutationObserver.
    if (instList) {
        const decorateRows = () => {
            instList.querySelectorAll('.instance-row').forEach((row) => {
                if (row.querySelector('.clone-inst')) return;
                const playBtnInRow = row.querySelector('.play-inst');
                const id = playBtnInRow?.dataset.id;
                const actions = row.querySelector('.hub-actions');
                if (!id || !actions) return;
                const cloneBtn = document.createElement('button');
                cloneBtn.className = 'btn ghost small clone-inst';
                cloneBtn.type = 'button';
                cloneBtn.textContent = 'Clone';
                cloneBtn.addEventListener('click', async () => {
                    cloneBtn.disabled = true;
                    try {
                        const created = await CloneInstance(id, '');
                        showToast('Instance cloned', created.name || created.id, 'ok', 2800);
                        await refreshInstances();
                    } catch (e) {
                        showToast('Clone failed', String(e), 'bad');
                        cloneBtn.disabled = false;
                    }
                });
                actions.appendChild(cloneBtn);
            });
            filterInstanceRows();
        };
        const obs = new MutationObserver(decorateRows);
        obs.observe(instList, { childList: true });
    }

    async function importMrpackWithFeedback(filePath) {
        showToast('Importing modpack', filePath ? filePath.split(/[\\/]/).pop() : 'Choose a .mrpack file', 'info', 3000);
        try {
            const id = filePath ? await ImportMrpackPath(filePath) : await ImportMrpackDialog();
            if (!id) return;
            showToast('Modpack imported', `Created instance ${id}`, 'ok', 3600);
            await refreshInstances();
        } catch (e) {
            showToast('Import failed', String(e), 'bad');
        }
    }

    dropzone?.addEventListener('click', () => importMrpackWithFeedback(''));
    dropzone?.addEventListener('keydown', (e) => {
        if (e.key === 'Enter' || e.key === ' ') {
            e.preventDefault();
            importMrpackWithFeedback('');
        }
    });
    dropzone?.addEventListener('dragover', (e) => {
        e.preventDefault();
        dropzone.classList.add('dragover');
    });
    dropzone?.addEventListener('dragleave', () => dropzone.classList.remove('dragover'));
    dropzone?.addEventListener('drop', (e) => {
        e.preventDefault();
        dropzone.classList.remove('dragover');
        const file = e.dataTransfer?.files?.[0];
        if (!file) return;
        const name = file.name || '';
        if (!name.toLowerCase().endsWith('.mrpack')) {
            showToast('Unsupported file', 'Please drop a .mrpack file', 'warn');
            return;
        }
        importMrpackWithFeedback(file.path || '');
    });

    /* ==================================================================
       8. Command Palette (Ctrl+K)
       ================================================================== */
    const cmdModal = el('commandPaletteModal');
    const cmdInput = el('cmdPaletteInput');
    const cmdList = el('cmdPaletteList');
    let cmdItems = [];
    let cmdFiltered = [];
    let cmdIndex = 0;

    async function buildCommands() {
        const base = [
            { group: 'Navigate', label: 'Go to Play', hint: 'Home', run: () => { applyMode('valkaw'); showPage('play'); } },
            { group: 'Navigate', label: 'Go to Discover', hint: 'Mods & Packs', run: () => { applyMode('valkaw'); showPage('resources'); setDiscoverTab('mod'); } },
            { group: 'Navigate', label: 'Manage Installed Mods', hint: 'Toggle jars', run: () => { applyMode('valkaw'); showPage('resources'); setDiscoverTab('installed'); } },
            { group: 'Navigate', label: 'Go to Instances', hint: 'Modrinth mode', run: () => applyMode('modrinth') },
            { group: 'Navigate', label: 'Settings: Java & RAM', hint: 'Runtime', run: () => { showPage('settings'); setSettingsTab('java'); } },
            { group: 'Navigate', label: 'Settings: Graphics', hint: 'GPU', run: () => { showPage('settings'); setSettingsTab('graphics'); } },
            { group: 'Navigate', label: 'Settings: Window', hint: 'Resolution', run: () => { showPage('settings'); setSettingsTab('window'); } },
            { group: 'Action', label: 'Play Active Profile', hint: 'Launch', run: () => { applyMode('valkaw'); showPage('play'); launchGame(); } },
            { group: 'Action', label: 'Toggle Live Console', hint: 'Logs', run: () => { applyMode('valkaw'); showPage('play'); toggleConsole(); } },
            { group: 'Action', label: 'Open Mods Folder', hint: 'Explorer', run: () => OpenResourceDir('mod') },
            { group: 'Action', label: 'Open Logs Folder', hint: 'Explorer', run: () => OpenLogFolder() },
            { group: 'Action', label: 'Import .mrpack Modpack', hint: 'Modrinth', run: () => { applyMode('modrinth'); importMrpackWithFeedback(''); } },
        ];
        try {
            const insts = (await ListModpackInstances()) || [];
            for (const inst of insts) {
                base.push({
                    group: 'Instance',
                    label: `Launch ${inst.name || inst.id}`,
                    hint: `${inst.mcVersion || ''} • ${inst.loader || ''}`,
                    run: async () => {
                        showToast('Launching instance', inst.name || inst.id, 'info', 2500);
                        await LaunchInstance(inst.id);
                    },
                });
                base.push({
                    group: 'Instance',
                    label: `Open folder: ${inst.name || inst.id}`,
                    hint: 'Instance',
                    run: () => OpenInstanceFolder(inst.id),
                });
            }
        } catch (_) {}
        cmdItems = base;
    }

    function renderPalette() {
        if (!cmdList) return;
        const q = (cmdInput?.value || '').trim().toLowerCase();
        cmdFiltered = q
            ? cmdItems.filter((it) => it.label.toLowerCase().includes(q) || it.group.toLowerCase().includes(q) || (it.hint || '').toLowerCase().includes(q))
            : cmdItems;
        if (cmdIndex >= cmdFiltered.length) cmdIndex = Math.max(0, cmdFiltered.length - 1);
        if (!cmdFiltered.length) {
            cmdList.innerHTML = '<div class="cmd-empty">No matching commands</div>';
            return;
        }
        cmdList.innerHTML = cmdFiltered.map((it, i) => `
            <button class="cmd-row${i === cmdIndex ? ' active' : ''}" type="button" data-idx="${i}">
                <span class="cmd-group">${escapeHtml(it.group)}</span>
                <span class="cmd-label">${escapeHtml(it.label)}</span>
                <span class="cmd-hint">${escapeHtml(it.hint || '')}</span>
            </button>
        `).join('');
        cmdList.querySelectorAll('.cmd-row').forEach((row) => {
            row.addEventListener('click', () => runPaletteIndex(parseInt(row.dataset.idx)));
            row.addEventListener('mouseenter', () => {
                cmdIndex = parseInt(row.dataset.idx);
                cmdList.querySelectorAll('.cmd-row').forEach((r, idx) => r.classList.toggle('active', idx === cmdIndex));
            });
        });
    }

    function runPaletteIndex(idx) {
        const item = cmdFiltered[idx];
        closePalette();
        if (item && item.run) item.run();
    }

    async function openPalette() {
        if (!cmdModal) return;
        await buildCommands();
        cmdIndex = 0;
        if (cmdInput) cmdInput.value = '';
        cmdModal.classList.remove('hidden');
        renderPalette();
        setTimeout(() => cmdInput?.focus(), 20);
    }

    function closePalette() {
        cmdModal?.classList.add('hidden');
    }

    el('cmdPaletteBtn')?.addEventListener('click', openPalette);
    cmdModal?.addEventListener('click', (e) => { if (e.target === cmdModal) closePalette(); });
    cmdInput?.addEventListener('input', () => { cmdIndex = 0; renderPalette(); });
    cmdInput?.addEventListener('keydown', (e) => {
        if (e.key === 'ArrowDown') {
            e.preventDefault();
            if (cmdFiltered.length) { cmdIndex = (cmdIndex + 1) % cmdFiltered.length; renderPalette(); }
        } else if (e.key === 'ArrowUp') {
            e.preventDefault();
            if (cmdFiltered.length) { cmdIndex = (cmdIndex - 1 + cmdFiltered.length) % cmdFiltered.length; renderPalette(); }
        } else if (e.key === 'Enter') {
            e.preventDefault();
            runPaletteIndex(cmdIndex);
        } else if (e.key === 'Escape') {
            e.preventDefault();
            closePalette();
        }
    });
    document.addEventListener('keydown', (e) => {
        if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
            e.preventDefault();
            if (cmdModal?.classList.contains('hidden')) openPalette();
            else closePalette();
        } else if (e.key === 'Escape' && cmdModal && !cmdModal.classList.contains('hidden')) {
            closePalette();
        }
    });

    /* ==================================================================
       9. Initial Hydration
       ================================================================== */
    function onConfigLoaded() {
        configLoaded = true;
        syncAccountUI();
        syncRamSliderUI();
        refreshQuickResume();
        refreshInstalledMods(true);
    }

    (async () => {
        try {
            const mem = await GetSystemMemoryMB();
            if (mem && mem > 0) sysMemMB = mem;
        } catch (_) {}
        syncRamSliderUI();
        try {
            const state = await GetGameState();
            applyGameState(state);
            const logs = await GetGameLogs();
            if (Array.isArray(logs)) logs.forEach(appendConsoleLine);
        } catch (_) {}
    })();

    return { onConfigLoaded, refreshInstalledMods };
}
