(() => {
  'use strict';

  // ── State ─────────────────────────────────────────────────────────────────────
  let ws = null;
  let reconnectTimer = null;
  let authenticated = false;
  let authBlocked = false; // true when denied/revoked so we wait for explicit user retry
  const PERMANENT_WEB_UUID = 'WEB-DEVICE-MAIN';
  const CLIENT_UI_VERSION = '6';
  let serverName = 'Stream Dock Pro PC';
  let workspaces = []; // [{ uuid, display_name, status, workspace }]
  let activeWorkspaceUuid = PERMANENT_WEB_UUID;
  let activeProfileId = '';
  let activeTab = 'panel';

  let liveState = null;
  let audioState = {
    pc_volume_percent: 80,
    pc_muted: false,
    spotify_volume_percent: 85,
    spotify_muted: false,
    spotify_running: false
  };
  let vmState = null;
  let vmTarget = 'STRIP0';
  const VM_TARGETS = ['STRIP0', 'STRIP3', 'STRIP4', 'BUSA1', 'BUSA2', 'BUSB1'];
  const VM_LABELS = {
    STRIP0: 'VM Mic',
    STRIP3: 'VM VAIO',
    STRIP4: 'VM AUX',
    BUSA1: 'VM A1',
    BUSA2: 'VM A2',
    BUSB1: 'VM B1'
  };

  let monitorLive = true;
  let monitorTimer = null;
  let audioPollTimer = null;
  let latestMetrics = null;
  const HISTORY_LEN = 30;
  const cpuHistory = [];
  const gpuHistory = [];
  const ramHistory = [];

  const toggleStates = Object.create(null);
  const lastTapTimes = Object.create(null);
  const pendingTapTimers = Object.create(null);
  let autoReturnTimer = null;
  let pendingConfirmFn = null;
  let touchStartX = null;
  let touchStartY = null;

  const webClientId = (() => {
    let id = localStorage.getItem('sd_web_viewer_id');
    if (!id) {
      id = 'WEBVIEW-' + Math.random().toString(36).slice(2, 10).toUpperCase();
      localStorage.setItem('sd_web_viewer_id', id);
    }
    return id;
  })();

  let enteredPin = '';

  // ── DOM References ────────────────────────────────────────────────────────────
  const $ = (id) => document.getElementById(id);
  const appShell = $('appShell');
  const connDot = $('connDot');
  const serverSubtitle = $('serverSubtitle');
  const obsLiveChip = $('obsLiveChip');
  const obsRecChip = $('obsRecChip');
  const layoutToggleBtn = $('layoutToggleBtn');
  const themeToggleBtn = $('themeToggleBtn');
  const themeIconSun = $('themeIconSun');
  const themeIconMoon = $('themeIconMoon');
  const fullscreenBtn = $('fullscreenBtn');

  const panelView = $('panelView');
  const monitorView = $('monitorView');
  const profileBar = $('profileBar');
  const deckGrid = $('deckGrid');
  const deckWell = $('deckWell');
  const volumeDocks = $('volumeDocks');

  const monitorSubtitle = $('monitorSubtitle');
  const monitorLiveToggle = $('monitorLiveToggle');
  const monitorRefreshBtn = $('monitorRefreshBtn');
  const monitorContent = $('monitorContent');

  const navPanelBtn = $('navPanelBtn');
  const navMonitorBtn = $('navMonitorBtn');

  const securityOverlay = $('securityOverlay');
  const securityIcon = $('securityIcon');
  const securityTitle = $('securityTitle');
  const securityDesc = $('securityDesc');
  const verifyBox = $('verifyBox');
  const verifyCode = $('verifyCode');
  const pinForm = $('pinForm');
  const pinInput = $('pinInput');
  const pinError = $('pinError');
  const retryAuthBtn = $('retryAuthBtn');

  const confirmModal = $('confirmModal');
  const confirmTitle = $('confirmTitle');
  const confirmBody = $('confirmBody');
  const confirmCancelBtn = $('confirmCancelBtn');
  const confirmOkBtn = $('confirmOkBtn');
  const toastEl = $('toast');

  // ── Theme (MacStudioDark / MacStudioLight) ────────────────────────────────────
  function applyTheme(theme) {
    const resolved = theme === 'light' ? 'light' : 'dark';
    document.documentElement.setAttribute('data-theme', resolved);
    localStorage.setItem('sd_web_theme', resolved);
    const meta = $('themeColorMeta');
    if (meta) meta.content = resolved === 'light' ? '#F2F2F7' : '#161618';
    themeIconSun.classList.toggle('hidden', resolved !== 'dark');
    themeIconMoon.classList.toggle('hidden', resolved === 'dark');
  }

  applyTheme(localStorage.getItem('sd_web_theme') || 'dark');

  themeToggleBtn.addEventListener('click', () => {
    const current = document.documentElement.getAttribute('data-theme');
    applyTheme(current === 'dark' ? 'light' : 'dark');
  });

  fullscreenBtn.addEventListener('click', () => {
    if (!document.fullscreenElement) {
      document.documentElement.requestFullscreen?.().catch(() => {});
    } else {
      document.exitFullscreen?.().catch(() => {});
    }
  });

  // ── Layout / Position Mode (Vertical barra arriba vs Horizontal barra derecha) ──
  let lastPhysicalLandscape = window.innerWidth > window.innerHeight;

  function applyLayoutMode(mode, { persist = false, announce = false } = {}) {
    const resolved = mode === 'side' ? 'side' : 'top';
    appShell.setAttribute('data-layout', resolved);
    if (layoutToggleBtn) {
      layoutToggleBtn.classList.toggle('active', resolved === 'side');
      layoutToggleBtn.title = resolved === 'side'
        ? 'Cambiar a vista vertical (barra superior)'
        : 'Cambiar a vista horizontal (barra derecha)';
    }
    if (persist) {
      localStorage.setItem('sd_web_layout', resolved);
    }
    if (announce) {
      showToast(resolved === 'side' ? 'Modo horizontal · Barra derecha' : 'Modo vertical · Barra superior');
    }
  }

  const savedLayout = localStorage.getItem('sd_web_layout');
  applyLayoutMode(savedLayout || (lastPhysicalLandscape ? 'side' : 'top'));

  if (layoutToggleBtn) {
    layoutToggleBtn.addEventListener('click', () => {
      vibrate(8);
      const current = appShell.getAttribute('data-layout') === 'side' ? 'side' : 'top';
      const next = current === 'side' ? 'top' : 'side';
      applyLayoutMode(next, { persist: true, announce: true });
      try {
        const targetOrientation = next === 'side' ? 'landscape' : 'portrait';
        screen.orientation?.lock?.(targetOrientation)?.catch?.(() => {});
      } catch (_) {}
    });
  }

  function handleViewportOrientationChange() {
    const isLandscapeNow = window.innerWidth > window.innerHeight;
    if (isLandscapeNow !== lastPhysicalLandscape) {
      lastPhysicalLandscape = isLandscapeNow;
      applyLayoutMode(isLandscapeNow ? 'side' : 'top', { persist: false, announce: false });
    }
  }

  window.addEventListener('resize', handleViewportOrientationChange);
  window.addEventListener('orientationchange', () => setTimeout(handleViewportOrientationChange, 120));

  // ── Helpers ───────────────────────────────────────────────────────────────────
  function escapeHtml(str) {
    return String(str ?? '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function showToast(msg) {
    if (!msg) return;
    toastEl.textContent = msg;
    toastEl.classList.add('show');
    clearTimeout(toastEl._timer);
    toastEl._timer = setTimeout(() => toastEl.classList.remove('show'), 2400);
  }

  function vibrate(ms = 12) {
    try { navigator.vibrate?.(ms); } catch (_) {}
  }

  function detectBrowserDisplayName() {
    const ua = navigator.userAgent || '';
    let browser = 'Navegador';
    if (/Edg/i.test(ua)) browser = 'Edge';
    else if (/OPR|Opera/i.test(ua)) browser = 'Opera';
    else if (/Firefox/i.test(ua)) browser = 'Firefox';
    else if (/Chrome|CriOS/i.test(ua)) browser = 'Chrome';
    else if (/Safari/i.test(ua)) browser = 'Safari';

    let device = 'Móvil';
    if (/iPhone/i.test(ua)) device = 'iPhone';
    else if (/iPad/i.test(ua)) device = 'iPad';
    else if (/Android/i.test(ua)) device = 'Android';
    else if (/Windows/i.test(ua)) device = 'Windows';
    else if (/Mac/i.test(ua)) device = 'Mac';
    return `${browser} · ${device}`;
  }

  function formatVerificationCode(code) {
    const clean = String(code || '').replace(/\D/g, '').padStart(6, '0').slice(0, 6);
    return `${clean.slice(0, 3)} · ${clean.slice(3, 6)}`;
  }

  // ── Security Overlay UI ───────────────────────────────────────────────────────
  function showSecurityState(mode, opts = {}) {
    securityOverlay.classList.add('show');
    verifyBox.classList.add('hidden');
    pinForm.classList.add('hidden');
    retryAuthBtn.classList.add('hidden');
    securityIcon.classList.remove('danger');

    if (mode === 'connecting') {
      securityTitle.textContent = 'Conectando al servidor...';
      securityDesc.textContent = 'Estableciendo conexión segura en red local con Stream Dock Pro PC.';
    } else if (mode === 'not_registered') {
      securityIcon.classList.add('danger');
      securityTitle.textContent = 'Dispositivo Web no registrado';
      securityDesc.textContent = 'Abre «🌐 Web» en Stream Dock Pro en tu PC y crea tu PIN permanente de 6 dígitos para activar tu perfil web.';
      retryAuthBtn.classList.remove('hidden');
    } else if (mode === 'pin') {
      securityTitle.textContent = 'PIN de 6 dígitos requerido';
      securityDesc.textContent = 'Ingresa el PIN permanente de 6 dígitos que configuraste en «🌐 Web» en Stream Dock Pro PC.';
      pinForm.classList.remove('hidden');
      pinError.textContent = 'PIN incorrecto. Verifica el PIN de 6 dígitos en «🌐 Web» en tu PC.';
      pinError.classList.toggle('hidden', !opts.invalid);
      if (opts.invalid) {
        securityIcon.classList.add('danger');
      }
      pinInput.value = '';
      setTimeout(() => pinInput.focus(), 60);
    } else if (mode === 'pending') {
      securityTitle.textContent = 'Confirmación requerida en el PC';
      securityDesc.textContent = 'PIN verificado. Ahora confirma el acceso en la ventana de Stream Dock Pro en tu PC.';
      verifyCode.textContent = formatVerificationCode(opts.code || '000000');
      verifyBox.classList.remove('hidden');
    } else if (mode === 'denied') {
      securityIcon.classList.add('danger');
      securityTitle.textContent = opts.revoked ? 'Sesión revocada desde el PC' : 'Acceso rechazado';
      securityDesc.textContent = opts.revoked
        ? 'El servidor PC cerró las sesiones web activas o actualizó el PIN. Tu perfil web sigue guardado.'
        : 'La solicitud de acceso fue rechazada en Stream Dock Pro PC.';
      retryAuthBtn.classList.remove('hidden');
    } else if (mode === 'offline') {
      securityIcon.classList.add('danger');
      securityTitle.textContent = 'Servidor desconectado';
      securityDesc.textContent = 'Esperando reconexión con Stream Dock Pro PC en la red local...';
    }
  }

  function hideSecurityOverlay() {
    securityOverlay.classList.remove('show');
  }

  pinForm.addEventListener('submit', (e) => {
    e.preventDefault();
    const cleaned = pinInput.value.replace(/\D/g, '').trim();
    if (cleaned.length !== 6) {
      pinError.textContent = 'El PIN debe tener exactamente 6 dígitos numéricos.';
      pinError.classList.remove('hidden');
      pinInput.focus();
      return;
    }
    pinError.classList.add('hidden');
    enteredPin = cleaned;
    sendRegisterWebViewer();
  });

  retryAuthBtn.addEventListener('click', () => {
    authBlocked = false;
    enteredPin = '';
    showSecurityState('connecting');
    if (!ws || ws.readyState !== WebSocket.OPEN) {
      connect();
    } else {
      sendRegisterWebViewer();
    }
  });

  // ── WebSocket Connection ──────────────────────────────────────────────────────
  function setConnStatus(state, text) {
    connDot.className = 'status-dot' + (state ? ' ' + state : '');
    if (text) serverSubtitle.textContent = text;
  }

  function sendWs(type, payload = {}, targetUuid = null) {
    if (!ws || ws.readyState !== WebSocket.OPEN) return false;
    ws.send(JSON.stringify({
      type,
      uuid: targetUuid || activeWorkspaceUuid || webClientId,
      timestamp: Date.now(),
      payload
    }));
    return true;
  }

  function sendRegisterWebViewer() {
    if (!ws || ws.readyState !== WebSocket.OPEN) return;
    ws.send(JSON.stringify({
      type: 'register_web_viewer',
      uuid: webClientId,
      timestamp: Date.now(),
      payload: {
        display_name: detectBrowserDisplayName(),
        pin: enteredPin || undefined,
        lang: (navigator.language || 'es').slice(0, 2)
      }
    }));
  }

  function connect() {
    clearTimeout(reconnectTimer);
    if (ws) {
      try { ws.onclose = null; ws.close(); } catch (_) {}
    }

    const proto = location.protocol === 'https:' ? 'wss:' : 'ws:';
    setConnStatus('', 'Conectando...');
    if (!authenticated && !authBlocked) {
      showSecurityState('connecting');
    }

    ws = new WebSocket(`${proto}//${location.host}/ws`);

    ws.onopen = () => {
      if (!authBlocked) {
        sendRegisterWebViewer();
      }
    };

    ws.onmessage = (ev) => {
      try {
        handleMessage(JSON.parse(ev.data));
      } catch (_) {}
    };

    ws.onclose = () => {
      authenticated = false;
      stopPolling();
      setConnStatus('error', 'Desconectado');
      if (!authBlocked) {
        showSecurityState('offline');
        reconnectTimer = setTimeout(connect, 2500);
      }
    };

    ws.onerror = () => {
      try { ws.close(); } catch (_) {}
    };
  }

  // ── Incoming Messages ─────────────────────────────────────────────────────────
  function handleMessage(msg) {
    const type = msg.type;
    const payload = msg.payload || {};

    switch (type) {
      case 'auth_required': {
        authenticated = false;
        stopPolling();
        const reason = payload.reason || 'approval_required';
        if (reason === 'not_registered') {
          authBlocked = true;
          enteredPin = '';
          showSecurityState('not_registered');
        } else if (reason === 'pin_required' || reason === 'invalid_pin') {
          if (reason === 'invalid_pin') enteredPin = '';
          showSecurityState('pin', { invalid: reason === 'invalid_pin' });
        } else if (reason === 'denied_by_host') {
          authBlocked = true;
          enteredPin = '';
          showSecurityState('denied', { revoked: false });
        } else if (reason === 'session_revoked') {
          authBlocked = true;
          enteredPin = '';
          showSecurityState('denied', { revoked: true });
        } else {
          sendRegisterWebViewer();
        }
        break;
      }

      case 'pairing_pending': {
        authenticated = false;
        showSecurityState('pending', { code: payload.code || '' });
        break;
      }

      case 'web_viewer_ack': {
        if (payload.web_ui_version && String(payload.web_ui_version) !== CLIENT_UI_VERSION) {
          const reloadKey = 'sd_web_reloaded_' + String(payload.web_ui_version);
          if (!sessionStorage.getItem(reloadKey)) {
            sessionStorage.setItem(reloadKey, '1');
            window.location.reload();
            return;
          }
        }
        authenticated = true;
        authBlocked = false;
        hideSecurityOverlay();
        serverName = payload.server_name || 'Stream Dock Pro PC';
        activeWorkspaceUuid = payload.device_uuid || PERMANENT_WEB_UUID;
        setConnStatus('connected', serverName);
        applyWorkspacesList(Array.isArray(payload.workspaces) ? payload.workspaces : []);
        sendWs('get_live_state', {});
        syncPollingState();
        break;
      }

      case 'web_workspaces': {
        applyWorkspacesList(Array.isArray(payload.workspaces) ? payload.workspaces : []);
        break;
      }

      case 'db_sync': {
        handleDbSync(msg.uuid, payload);
        break;
      }

      case 'set_active_profile': {
        if (msg.uuid && msg.uuid === activeWorkspaceUuid && payload.active_profile_id) {
          const wsObj = getActiveWorkspace();
          if (wsObj && wsObj.profiles.some((p) => p.id === payload.active_profile_id)) {
            activeProfileId = payload.active_profile_id;
            renderProfileBar();
            renderDeck();
          }
        }
        break;
      }

      case 'live_state': {
        liveState = payload;
        updateLiveBadges();
        if (activeTab === 'panel') renderDeck();
        break;
      }

      case 'system_metrics': {
        latestMetrics = payload;
        pushHistory(cpuHistory, Number(payload.cpu_usage_percent || 0));
        pushHistory(ramHistory, Number(payload.ram_usage_percent || 0));
        if (payload.gpu_available && payload.gpu_usage_percent != null) {
          pushHistory(gpuHistory, Number(payload.gpu_usage_percent));
        }
        if (activeTab === 'monitor') renderMonitor();
        break;
      }

      case 'audio_state': {
        audioState = Object.assign({}, audioState, payload);
        if (activeTab === 'panel') renderVolumeDocks();
        break;
      }

      case 'voicemeeter_state': {
        vmState = payload;
        if (activeTab === 'panel') renderVolumeDocks();
        break;
      }

      case 'action_result': {
        if (payload.ok === false && payload.message) {
          showToast(payload.message);
        }
        break;
      }
    }
  }

  function pushHistory(arr, val) {
    arr.push(Math.max(0, Math.min(100, val)));
    if (arr.length > HISTORY_LEN) arr.shift();
  }

  // ── Workspaces & Live Sync ────────────────────────────────────────────────────
  function hasConfiguredButtons(wsItem) {
    const btns = wsItem?.workspace?.buttons;
    return Array.isArray(btns) && btns.some((b) => b.action_type && b.action_type !== 'NONE');
  }

  function applyWorkspacesList(list) {
    workspaces = list;
    if (workspaces.length === 0) {
      activeWorkspaceUuid = PERMANENT_WEB_UUID;
      activeProfileId = '';
      renderProfileBar();
      renderDeck();
      return;
    }

    const permanentWs = workspaces.find((w) => w.uuid === PERMANENT_WEB_UUID) || workspaces[0];
    activeWorkspaceUuid = permanentWs.uuid;
    ensureActiveProfile();
    renderProfileBar();
    renderDeck();
    syncPollingState();
  }

  function getActiveWorkspaceItem() {
    return workspaces.find((w) => w.uuid === activeWorkspaceUuid) || workspaces[0] || null;
  }

  function getActiveWorkspace() {
    const item = getActiveWorkspaceItem();
    return item ? item.workspace : null;
  }

  function getActiveProfile() {
    const wsObj = getActiveWorkspace();
    if (!wsObj || !Array.isArray(wsObj.profiles) || wsObj.profiles.length === 0) return null;
    return wsObj.profiles.find((p) => p.id === activeProfileId) || wsObj.profiles[0];
  }

  function ensureActiveProfile() {
    const wsObj = getActiveWorkspace();
    if (!wsObj || !Array.isArray(wsObj.profiles) || wsObj.profiles.length === 0) {
      activeProfileId = '';
      return;
    }
    if (!wsObj.profiles.some((p) => p.id === activeProfileId)) {
      const def = wsObj.profiles.find((p) => p.id === wsObj.active_profile_id)
        || wsObj.profiles.find((p) => p.is_default)
        || wsObj.profiles[0];
      activeProfileId = def.id;
    }
  }

  function handleDbSync(uuid, payload) {
    if (!uuid || uuid !== activeWorkspaceUuid) return;
    let item = workspaces.find((w) => w.uuid === uuid);

    if (payload.workspace) {
      if (item) {
        item.workspace = payload.workspace;
      } else {
        item = {
          uuid,
          display_name: '🌐 Dispositivo Web',
          status: 'Online',
          workspace: payload.workspace
        };
        workspaces.unshift(item);
      }
      if (uuid === activeWorkspaceUuid) {
        ensureActiveProfile();
        const activeProf = getActiveProfile();
        if (activeProf && activeProf.voicemeeter_dock_target) {
          vmTarget = String(activeProf.voicemeeter_dock_target).toUpperCase();
        }
        renderProfileBar();
        renderDeck();
        syncPollingState();
      }
      return;
    }

    if (payload.button && item && item.workspace) {
      const btn = payload.button;
      const isDelete = payload.action === 'delete_button' || btn.action_type === 'NONE';
      const arr = item.workspace.buttons || (item.workspace.buttons = []);
      const idx = arr.findIndex((b) => b.profile_id === btn.profile_id && b.position === btn.position);
      if (isDelete) {
        if (idx >= 0) arr.splice(idx, 1);
      } else if (idx >= 0) {
        arr[idx] = btn;
      } else {
        arr.push(btn);
      }
      if (uuid === webClientId && activeWorkspaceUuid !== webClientId && !isDelete) {
        activeWorkspaceUuid = webClientId;
        localStorage.setItem('sd_web_last_ws', activeWorkspaceUuid);
        ensureActiveProfile();
        renderProfileBar();
      }
      if (uuid === activeWorkspaceUuid && activeTab === 'panel') {
        renderDeck();
        syncPollingState();
      }
    }
  }

  function updateLiveBadges() {
    const obs = liveState?.obs;
    obsLiveChip.classList.toggle('hidden', !(obs && obs.is_streaming));
    obsRecChip.classList.toggle('hidden', !(obs && obs.is_recording));
  }

  // ── Navigation (Solo 2 pestañas: Panel y Monitor PC) ──────────────────────────
  function switchTab(tab) {
    activeTab = tab === 'monitor' ? 'monitor' : 'panel';
    panelView.classList.toggle('active', activeTab === 'panel');
    monitorView.classList.toggle('active', activeTab === 'monitor');
    navPanelBtn.classList.toggle('active', activeTab === 'panel');
    navMonitorBtn.classList.toggle('active', activeTab === 'monitor');

    if (activeTab === 'monitor') {
      if (latestMetrics) renderMonitor();
      if (authenticated) sendWs('get_system_metrics', {});
    } else {
      renderDeck();
    }
    syncPollingState();
  }

  navPanelBtn.addEventListener('click', () => switchTab('panel'));
  navMonitorBtn.addEventListener('click', () => switchTab('monitor'));

  // ── Polling Management ────────────────────────────────────────────────────────
  function stopPolling() {
    clearInterval(monitorTimer);
    monitorTimer = null;
    clearInterval(audioPollTimer);
    audioPollTimer = null;
  }

  function syncPollingState() {
    stopPolling();
    if (!authenticated || document.visibilityState !== 'visible') return;

    if (activeTab === 'monitor' && monitorLive) {
      sendWs('get_system_metrics', {});
      monitorTimer = setInterval(() => {
        if (authenticated && activeTab === 'monitor' && monitorLive && document.visibilityState === 'visible') {
          sendWs('get_system_metrics', {});
        }
      }, 1500);
    }

    if (activeTab === 'panel') {
      const wsObj = getActiveWorkspace();
      const prof = getActiveProfile();
      const { showPc, showSpotify, showVm } = profileVolumeDocksFlags(wsObj, prof);
      const needsAudio = showPc || showSpotify;
      const needsVm = showVm;
      if (needsAudio || needsVm) {
        if (needsAudio) sendWs('get_audio_state', {});
        if (needsVm) sendWs('voicemeeter_get_state', {});
        audioPollTimer = setInterval(() => {
          if (!authenticated || activeTab !== 'panel' || document.visibilityState !== 'visible') return;
          if (needsAudio) sendWs('get_audio_state', {});
          if (needsVm) sendWs('voicemeeter_get_state', {});
        }, 3000);
      }
    }
  }

  document.addEventListener('visibilitychange', syncPollingState);

  monitorLiveToggle.addEventListener('click', () => {
    monitorLive = !monitorLive;
    monitorLiveToggle.classList.toggle('active', monitorLive);
    monitorLiveToggle.innerHTML = monitorLive
      ? '<span class="mini-dot"></span> En vivo'
      : '<span class="mini-dot"></span> Pausado';
    syncPollingState();
  });

  monitorRefreshBtn.addEventListener('click', () => {
    if (authenticated) {
      sendWs('get_system_metrics', {});
      showToast('Actualizando métricas...');
    }
  });

  // ── TAB 1: Profile Bar & Deck Grid (1:1 Android GridScreen, Read-Only) ────────
  function selectProfile(profileId, autoReturnSec = 0) {
    const wsObj = getActiveWorkspace();
    if (!wsObj) return;
    const prevId = activeProfileId;
    if (!wsObj.profiles.some((p) => p.id === profileId)) return;

    activeProfileId = profileId;
    const prof = getActiveProfile();
    if (prof && prof.voicemeeter_dock_target) {
      vmTarget = prof.voicemeeter_dock_target.toUpperCase();
    }
    renderProfileBar();
    renderDeck();
    syncPollingState();

    clearTimeout(autoReturnTimer);
    const returnDelay = autoReturnSec > 0 ? autoReturnSec : Number(prof?.auto_return_seconds || 0);
    if (returnDelay > 0) {
      const targetBack = prof?.auto_return_profile_id || prevId;
      if (targetBack && targetBack !== profileId) {
        autoReturnTimer = setTimeout(() => selectProfile(targetBack, 0), returnDelay * 1000);
      }
    }
  }

  function renderProfileBar() {
    const wsObj = getActiveWorkspace();
    if (!wsObj || !Array.isArray(wsObj.profiles) || wsObj.profiles.length === 0) {
      profileBar.innerHTML = '';
      profileBar.classList.add('hidden');
      return;
    }
    profileBar.classList.remove('hidden');
    profileBar.innerHTML = wsObj.profiles.map((p) => {
      const active = p.id === activeProfileId ? ' active' : '';
      return `<button type="button" class="profile-pill${active}" data-profile-id="${escapeHtml(p.id)}">${escapeHtml(p.name || 'Perfil')}</button>`;
    }).join('');

    profileBar.querySelectorAll('.profile-pill').forEach((btn) => {
      btn.addEventListener('click', () => {
        vibrate(8);
        selectProfile(btn.dataset.profileId, 0);
      });
    });
  }

  // Horizontal touch swipe between profiles (same as Android HorizontalPager)
  deckWell.addEventListener('touchstart', (e) => {
    if (e.target.closest('.volume-docks')) return;
    touchStartX = e.touches[0].clientX;
    touchStartY = e.touches[0].clientY;
  }, { passive: true });

  deckWell.addEventListener('touchend', (e) => {
    if (touchStartX === null) return;
    const dx = e.changedTouches[0].clientX - touchStartX;
    const dy = e.changedTouches[0].clientY - touchStartY;
    touchStartX = null;
    touchStartY = null;
    if (Math.abs(dx) < 65 || Math.abs(dy) > Math.abs(dx) * 0.7) return;

    const wsObj = getActiveWorkspace();
    if (!wsObj || wsObj.profiles.length <= 1) return;
    const idx = wsObj.profiles.findIndex((p) => p.id === activeProfileId);
    if (idx < 0) return;
    const nextIdx = dx < 0 ? idx + 1 : idx - 1;
    if (nextIdx >= 0 && nextIdx < wsObj.profiles.length) {
      vibrate(10);
      const nextProf = wsObj.profiles[nextIdx];
      selectProfile(nextProf.id, 0);
      if (appShell.getAttribute('data-layout') === 'side') {
        showToast(nextProf.name || 'Perfil');
      }
    }
  }, { passive: true });

  function renderDeck() {
    const wsObj = getActiveWorkspace();
    const prof = getActiveProfile();

    if (!wsObj || !prof) {
      deckGrid.style.gridTemplateColumns = '1fr';
      deckGrid.style.gridTemplateRows = '1fr';
      deckGrid.innerHTML = `
        <div class="empty-state">
          <h3>Sin paneles configurados</h3>
          <p>Crea un Panel Dock con tus botones en <strong>Stream Dock Pro PC</strong> y aparecerá aquí automáticamente.</p>
        </div>`;
      volumeDocks.classList.add('hidden');
      return;
    }

    const cols = Math.min(8, Math.max(1, Number(prof.grid_cols || wsObj.grid_cols || 4)));
    const rows = Math.min(8, Math.max(1, Number(prof.grid_rows || wsObj.grid_rows || 5)));
    const totalSlots = cols * rows;

    deckGrid.style.setProperty('--grid-cols', String(cols));
    deckGrid.style.setProperty('--grid-rows', String(rows));
    deckGrid.style.setProperty('--grid-aspect', (cols / rows).toFixed(4));
    deckGrid.style.gridTemplateColumns = `repeat(${cols}, minmax(0, 1fr))`;
    deckGrid.style.gridTemplateRows = `repeat(${rows}, minmax(0, 1fr))`;
    deckGrid.classList.toggle('dense-grid', cols >= 6 || rows >= 6);

    const byPos = new Map();
    for (const b of (wsObj.buttons || [])) {
      if (b.profile_id === prof.id) {
        byPos.set(Number(b.position), b);
      }
    }

    // Track occupied cells from col_span / row_span
    const occupied = new Set();
    deckGrid.innerHTML = '';

    for (let pos = 0; pos < totalSlots; pos++) {
      if (occupied.has(pos)) continue;

      const btn = byPos.get(pos);
      const r = Math.floor(pos / cols);
      const c = pos % cols;

      if (!btn || !btn.action_type || btn.action_type === 'NONE') {
        const empty = document.createElement('div');
        empty.className = 'deck-tile empty';
        empty.style.gridColumn = `${c + 1}`;
        empty.style.gridRow = `${r + 1}`;
        deckGrid.appendChild(empty);
        continue;
      }

      const colSpan = Math.min(Math.max(1, Number(btn.col_span || 1)), cols - c);
      const rowSpan = Math.min(Math.max(1, Number(btn.row_span || 1)), rows - r);
      for (let dr = 0; dr < rowSpan; dr++) {
        for (let dc = 0; dc < colSpan; dc++) {
          if (dr !== 0 || dc !== 0) {
            occupied.add((r + dr) * cols + (c + dc));
          }
        }
      }

      const key = `${prof.id}:${pos}`;
      const isToggled = Boolean(btn.toggle_state_enabled && toggleStates[key]);
      const label = (isToggled && btn.toggle_label) ? btn.toggle_label : (btn.label || '');
      const bgColor = (isToggled && btn.toggle_color) ? btn.toggle_color : (btn.background_color || '#242428');
      const iconName = (isToggled && btn.toggle_icon) ? btn.toggle_icon : (btn.icon_name || 'none');

      const tally = computeTally(btn);
      const tile = document.createElement('button');
      tile.type = 'button';
      tile.className = 'deck-tile' + (tally.cls ? ' ' + tally.cls : '');
      tile.style.gridColumn = `${c + 1} / span ${colSpan}`;
      tile.style.gridRow = `${r + 1} / span ${rowSpan}`;
      tile.style.background = normalizeColor(bgColor);

      let badgeHtml = '';
      if (tally.badge) {
        badgeHtml = `<span class="tile-badge">${escapeHtml(tally.badge)}</span>`;
      } else if (btn.is_push_to_talk) {
        badgeHtml = `<span class="tile-badge">PTT</span>`;
      } else if (btn.toggle_state_enabled) {
        badgeHtml = `<span class="tile-badge">${isToggled ? 'ON' : 'OFF'}</span>`;
      }

      tile.innerHTML = `
        ${badgeHtml}
        ${renderButtonIcon(iconName, btn.action_type, btn.action_value)}
        ${label ? `<span class="tile-label">${escapeHtml(label)}</span>` : ''}
      `;

      bindTileInteractions(tile, btn, key);
      deckGrid.appendChild(tile);
    }

    renderVolumeDocks();
  }

  function normalizeColor(hex) {
    if (!hex || typeof hex !== 'string') return '#242428';
    const trimmed = hex.trim();
    if (/^#[0-9a-fA-F]{6}$/.test(trimmed)) return trimmed;
    if (/^#[0-9a-fA-F]{8}$/.test(trimmed)) {
      // Android #AARRGGBB -> CSS #RRGGBB
      return '#' + trimmed.slice(3, 9);
    }
    return '#242428';
  }

  function computeTally(btn) {
    if (!liveState) return { cls: '', badge: '' };
    const obs = liveState.obs;
    const type = String(btn.action_type || '').toUpperCase();
    const val = String(btn.action_value || '').toUpperCase();

    if (type === 'OBS_SCENE_SWITCH' && obs) {
      if ((val.includes('STREAM') || val === 'TOGGLE_STREAM') && obs.is_streaming) {
        return { cls: 'tally-live', badge: 'LIVE' };
      }
      if ((val.includes('RECORD') || val === 'TOGGLE_RECORD') && obs.is_recording) {
        return { cls: 'tally-rec', badge: 'REC' };
      }
      if (obs.current_scene && btn.action_value && obs.current_scene.toLowerCase() === btn.action_value.toLowerCase()) {
        return { cls: 'tally-active', badge: 'ACTIVA' };
      }
    }

    if (val.includes('MIC_MUTE') && liveState.mic_muted) {
      return { cls: 'tally-live', badge: 'MUTE' };
    }
    return { cls: '', badge: '' };
  }

  // ── Button Interaction (Tap, Double-Tap, Long-Press, Push-to-Talk, Confirm) ──
  function isDestructiveAction(btn, actionType, actionValue) {
    if (btn.require_confirmation) return true;
    const t = String(actionType || '').toUpperCase();
    const v = String(actionValue || '').toUpperCase();
    if (t === 'SYSTEM_COMMAND' && (v === 'SHUTDOWN' || v === 'REBOOT' || v === 'SLEEP')) return true;
    if (t === 'KEYBOARD_HOTKEY' && v === 'ALT+F4') return true;
    if (t === 'TIKTOK_LIVE_STUDIO' && v === 'LIVE_START_END') return true;
    if (t === 'OBS_SCENE_SWITCH' && (v === 'START_STREAM' || v === 'STOP_STREAM' || v === 'TOGGLE_STREAM')) return true;
    return false;
  }

  function confirmThenRun(btn, fn) {
    confirmTitle.textContent = `Confirmar: ${btn.label || 'Acción crítica'}`;
    confirmBody.textContent = 'Esta acción puede afectar tu PC o transmisión en vivo. ¿Deseas ejecutarla ahora?';
    pendingConfirmFn = fn;
    confirmModal.classList.remove('hidden');
  }

  confirmCancelBtn.addEventListener('click', () => {
    pendingConfirmFn = null;
    confirmModal.classList.add('hidden');
  });

  confirmOkBtn.addEventListener('click', () => {
    const fn = pendingConfirmFn;
    pendingConfirmFn = null;
    confirmModal.classList.add('hidden');
    if (fn) fn();
  });

  function dispatchAction(btn, actionType, actionValue, eventKind = 'press') {
    const type = String(actionType || '');
    const val = String(actionValue || '');

    if (type === 'NAVIGATE' && eventKind === 'press') {
      if (val === 'PANEL:PC_MONITOR') {
        switchTab('monitor');
        return;
      }
      selectProfile(val, Number(btn.folder_auto_return_sec || 0));
      return;
    }

    const payload = {
      profile_id: btn.profile_id,
      position: btn.position,
      action_type: type,
      action_value: val,
      event: eventKind
    };
    if (type === 'MULTI_ACTION' && Array.isArray(btn.macro_steps) && btn.macro_steps.length > 0) {
      payload.macro_steps = btn.macro_steps;
    }
    sendWs('action', payload, activeWorkspaceUuid);
  }

  function executeButtonAction(btn, key, actionType, actionValue) {
    const run = () => {
      vibrate(14);
      let finalValue = actionValue;
      if (btn.toggle_state_enabled && actionType === btn.action_type) {
        const nextState = !toggleStates[key];
        toggleStates[key] = nextState;
        if (!nextState && btn.toggle_action_value) {
          finalValue = btn.toggle_action_value;
        }
        renderDeck();
      }
      dispatchAction(btn, actionType, finalValue, 'press');
    };

    if (isDestructiveAction(btn, actionType, actionValue)) {
      confirmThenRun(btn, run);
    } else {
      run();
    }
  }

  function bindTileInteractions(tile, btn, key) {
    let longPressTimer = null;
    let longPressed = false;
    let pttActive = false;

    tile.addEventListener('pointerdown', (e) => {
      if (e.button !== 0 && e.pointerType === 'mouse') return;
      tile.classList.add('pressed');
      longPressed = false;

      if (btn.is_push_to_talk) {
        pttActive = true;
        vibrate(12);
        dispatchAction(btn, btn.action_type, btn.action_value, 'press');
        return;
      }

      if (btn.long_press_action_type) {
        longPressTimer = setTimeout(() => {
          longPressed = true;
          tile.classList.remove('pressed');
          executeButtonAction(btn, key, btn.long_press_action_type, btn.long_press_action_value || '');
        }, 520);
      }
    });

    const release = () => {
      tile.classList.remove('pressed');
      clearTimeout(longPressTimer);
      if (pttActive) {
        pttActive = false;
        dispatchAction(btn, btn.action_type, btn.action_value, 'up');
      }
    };

    tile.addEventListener('pointerup', release);
    tile.addEventListener('pointercancel', release);
    tile.addEventListener('pointerleave', release);

    tile.addEventListener('click', (e) => {
      e.preventDefault();
      if (btn.is_push_to_talk || longPressed) return;

      if (btn.double_tap_action_type) {
        const now = Date.now();
        const prev = lastTapTimes[key] || 0;
        if (now - prev < 290) {
          clearTimeout(pendingTapTimers[key]);
          lastTapTimes[key] = 0;
          executeButtonAction(btn, key, btn.double_tap_action_type, btn.double_tap_action_value || '');
          return;
        }
        lastTapTimes[key] = now;
        clearTimeout(pendingTapTimers[key]);
        pendingTapTimers[key] = setTimeout(() => {
          executeButtonAction(btn, key, btn.action_type, btn.action_value);
        }, 295);
      } else {
        executeButtonAction(btn, key, btn.action_type, btn.action_value);
      }
    });
  }

  // ── Profile Vertical Volume Docks ─────────────────────────────────────────────
  function profileVolumeDocksFlags(wsObj, prof) {
    if (!prof) return { showPc: false, showSpotify: false, showVm: false };
    const btns = Array.isArray(wsObj?.buttons) ? wsObj.buttons : [];
    const hasLegacyPc = btns.some(
      (b) => b.profile_id === prof.id && String(b.action_value || '').toUpperCase() === 'VOLUME_SLIDER_PC'
    );
    const hasLegacySpotify = btns.some(
      (b) => b.profile_id === prof.id && String(b.action_value || '').toUpperCase() === 'VOLUME_SLIDER_SPOTIFY'
    );
    return {
      showPc: Boolean(prof.show_pc_volume_dock) || hasLegacyPc,
      showSpotify: Boolean(prof.show_spotify_volume_dock) || hasLegacySpotify,
      showVm: Boolean(prof.show_voicemeeter_volume_dock)
    };
  }

  function renderVolumeDocks() {
    const wsObj = getActiveWorkspace();
    const prof = getActiveProfile();
    if (!prof) {
      volumeDocks.classList.add('hidden');
      return;
    }

    const { showPc, showSpotify, showVm } = profileVolumeDocksFlags(wsObj, prof);

    if (!showPc && !showSpotify && !showVm) {
      volumeDocks.classList.add('hidden');
      volumeDocks.innerHTML = '';
      return;
    }

    volumeDocks.classList.remove('hidden');
    volumeDocks.innerHTML = '';

    if (showPc) {
      volumeDocks.appendChild(createFaderDock({
        kind: 'pc',
        title: 'PC',
        percent: clampPercent(audioState.pc_volume_percent),
        muted: Boolean(audioState.pc_muted),
        onChange: (val) => {
          audioState.pc_volume_percent = val;
          sendWs('action', {
            profile_id: prof.id,
            position: -1,
            action_type: 'MEDIA_CONTROL',
            action_value: `PC_SET_VOL:${val}`,
            event: 'press'
          });
        },
        onMute: () => {
          audioState.pc_muted = !audioState.pc_muted;
          renderVolumeDocks();
          sendWs('action', {
            profile_id: prof.id,
            position: -1,
            action_type: 'MEDIA_CONTROL',
            action_value: 'VOLUME_MUTE',
            event: 'press'
          });
        }
      }));
    }

    if (showSpotify) {
      volumeDocks.appendChild(createFaderDock({
        kind: 'spotify',
        title: 'Spotify',
        percent: clampPercent(audioState.spotify_volume_percent),
        muted: Boolean(audioState.spotify_muted),
        onChange: (val) => {
          audioState.spotify_volume_percent = val;
          sendWs('action', {
            profile_id: prof.id,
            position: -1,
            action_type: 'MEDIA_CONTROL',
            action_value: `SPOTIFY_SET_VOL:${val}`,
            event: 'press'
          });
        },
        onMute: () => {
          audioState.spotify_muted = !audioState.spotify_muted;
          renderVolumeDocks();
          sendWs('action', {
            profile_id: prof.id,
            position: -1,
            action_type: 'MEDIA_CONTROL',
            action_value: 'SPOTIFY_MUTE',
            event: 'press'
          });
        }
      }));
    }

    if (showVm) {
      const vmMetrics = resolveVoicemeeterTargetState(vmTarget);
      volumeDocks.appendChild(createFaderDock({
        kind: 'voicemeeter',
        title: VM_LABELS[vmTarget] || 'VM',
        percent: vmMetrics.percent,
        muted: vmMetrics.muted,
        onCycleTitle: () => {
          const i = VM_TARGETS.indexOf(vmTarget);
          vmTarget = VM_TARGETS[(i + 1) % VM_TARGETS.length];
          vibrate(8);
          renderVolumeDocks();
        },
        onChange: (val) => {
          sendWs('action', {
            profile_id: prof.id,
            position: -1,
            action_type: 'VOICEMEETER',
            action_value: `VOLUME_SLIDER_VM_${vmTarget}:${val}`,
            event: 'press'
          });
        },
        onMute: () => {
          const muteAction = {
            STRIP0: 'VOICEMEETER_TOGGLE:Strip[0].Mute',
            STRIP3: 'VOICEMEETER_TOGGLE:Strip[3].Mute',
            STRIP4: 'VOICEMEETER_TOGGLE:Strip[4].Mute',
            BUSA1: 'VOICEMEETER_OUTPUT_A1',
            BUSA2: 'VOICEMEETER_OUTPUT_A2',
            BUSB1: 'VOICEMEETER_OUTPUT_B1'
          }[vmTarget] || 'VOICEMEETER_TOGGLE:Strip[0].Mute';
          sendWs('action', {
            profile_id: prof.id,
            position: -1,
            action_type: 'VOICEMEETER',
            action_value: muteAction,
            event: 'press'
          });
        }
      }));
    }
  }

  function clampPercent(v) {
    const n = Math.round(Number(v ?? 0));
    return Math.max(0, Math.min(100, isNaN(n) ? 0 : n));
  }

  function resolveVoicemeeterTargetState(target) {
    if (!vmState) return { percent: 80, muted: false };
    const mapGain = (db) => clampPercent(((Number(db ?? 0) + 60) / 72) * 100);
    const strips = Array.isArray(vmState.strips) ? vmState.strips : [];
    const buses = Array.isArray(vmState.buses) ? vmState.buses : [];
    const lookup = (arr, idx) => arr.find((x) => Number(x.index) === idx) || arr[idx];

    if (target === 'STRIP0') { const s = lookup(strips, 0); return s ? { percent: mapGain(s.gain), muted: !!s.mute } : { percent: 80, muted: false }; }
    if (target === 'STRIP3') { const s = lookup(strips, 3); return s ? { percent: mapGain(s.gain), muted: !!s.mute } : { percent: 80, muted: false }; }
    if (target === 'STRIP4') { const s = lookup(strips, 4); return s ? { percent: mapGain(s.gain), muted: !!s.mute } : { percent: 80, muted: false }; }
    if (target === 'BUSA1') { const b = lookup(buses, 0); return b ? { percent: mapGain(b.gain), muted: !!b.mute } : { percent: 80, muted: false }; }
    if (target === 'BUSA2') { const b = lookup(buses, 1); return b ? { percent: mapGain(b.gain), muted: !!b.mute } : { percent: 80, muted: false }; }
    if (target === 'BUSB1') { const b = lookup(buses, 5) || lookup(buses, 3); return b ? { percent: mapGain(b.gain), muted: !!b.mute } : { percent: 80, muted: false }; }
    return { percent: 80, muted: false };
  }

  function createFaderDock({ kind, title, percent, muted, onChange, onMute, onCycleTitle }) {
    const dock = document.createElement('div');
    dock.className = `fader-dock ${kind}${muted ? ' muted' : ''}`;

    const titleEl = document.createElement('div');
    titleEl.className = 'fader-title';
    titleEl.textContent = title;
    if (onCycleTitle) {
      titleEl.title = 'Toca para cambiar canal';
      titleEl.addEventListener('click', onCycleTitle);
    }

    const valEl = document.createElement('div');
    valEl.className = 'fader-val';
    valEl.textContent = `${percent}%`;

    const wrap = document.createElement('div');
    wrap.className = 'fader-track-wrap';
    const track = document.createElement('div');
    track.className = 'fader-track';
    const fill = document.createElement('div');
    fill.className = 'fader-fill';
    fill.style.height = `${percent}%`;
    track.appendChild(fill);
    wrap.appendChild(track);

    let lastSentAt = 0;
    let trailingTimer = null;

    const updateFromPointer = (clientY, forceImmediate = false) => {
      const rect = track.getBoundingClientRect();
      const ratio = 1 - (clientY - rect.top) / Math.max(1, rect.height);
      const next = clampPercent(ratio * 100);
      fill.style.height = `${next}%`;
      valEl.textContent = `${next}%`;

      const now = Date.now();
      clearTimeout(trailingTimer);
      if (forceImmediate || now - lastSentAt >= 45 || next === 0 || next === 100) {
        lastSentAt = now;
        onChange(next);
      } else {
        trailingTimer = setTimeout(() => {
          lastSentAt = Date.now();
          onChange(next);
        }, 50);
      }
    };

    wrap.addEventListener('pointerdown', (e) => {
      wrap.setPointerCapture(e.pointerId);
      updateFromPointer(e.clientY, true);
    });
    wrap.addEventListener('pointermove', (e) => {
      if (e.buttons === 0 && e.pointerType === 'mouse') return;
      if (wrap.hasPointerCapture(e.pointerId)) {
        updateFromPointer(e.clientY, false);
      }
    });
    wrap.addEventListener('pointerup', (e) => {
      if (wrap.hasPointerCapture(e.pointerId)) {
        updateFromPointer(e.clientY, true);
        wrap.releasePointerCapture(e.pointerId);
      }
    });

    const muteBtn = document.createElement('button');
    muteBtn.type = 'button';
    muteBtn.className = `fader-mute-btn${muted ? ' muted' : ''}`;
    muteBtn.textContent = muted ? '🔇' : '🔊';
    muteBtn.addEventListener('click', () => {
      vibrate(10);
      onMute();
    });

    dock.append(titleEl, valEl, wrap, muteBtn);
    return dock;
  }

  // ── TAB 2: MONITOR PC (1:1 SystemMonitorScreen.kt) ────────────────────────────
  function detectCpuBrand(name) {
    const n = String(name || '').toLowerCase();
    if (n.includes('amd') || n.includes('ryzen') || n.includes('threadripper') || n.includes('epyc')) {
      return { id: 'amd', badge: 'AMD', accent: '#ED1C24' };
    }
    if (n.includes('intel') || n.includes('core') || n.includes('xeon') || n.includes('pentium')) {
      return { id: 'intel', badge: 'INTEL', accent: '#00A6FF' };
    }
    return { id: 'generic', badge: 'CPU', accent: '#38BDF8' };
  }

  function detectGpuBrand(name) {
    const n = String(name || '').toLowerCase();
    if (n.includes('nvidia') || n.includes('geforce') || n.includes('rtx') || n.includes('gtx') || n.includes('quadro')) {
      return { id: 'nvidia', badge: 'NVIDIA', accent: '#76B900' };
    }
    if (n.includes('amd') || n.includes('radeon') || n.includes('rx ')) {
      return { id: 'amd', badge: 'AMD', accent: '#ED1C24' };
    }
    if (n.includes('intel') || n.includes('arc') || n.includes('uhd') || n.includes('iris')) {
      return { id: 'intel', badge: 'INTEL', accent: '#00A6FF' };
    }
    return { id: 'generic', badge: 'GPU', accent: '#38BDF8' };
  }

  function cleanModelName(name) {
    return String(name || 'Desconocido')
      .replace(/\(R\)|\(TM\)|CPU|Processor|with Radeon Graphics/gi, '')
      .replace(/\s+/g, ' ')
      .trim();
  }

  function formatSpeed(kbps) {
    const v = Number(kbps || 0);
    if (v >= 1024) return `${(v / 1024).toFixed(2)} MB/s`;
    return `${v.toFixed(0)} KB/s`;
  }

  function formatUptime(sec) {
    const total = Math.max(0, Math.floor(Number(sec || 0)));
    const d = Math.floor(total / 86400);
    const h = Math.floor((total % 86400) / 3600);
    const m = Math.floor((total % 3600) / 60);
    if (d > 0) return `${d}d ${h}h ${m}m`;
    if (h > 0) return `${h}h ${m}m`;
    return `${m}m`;
  }

  function tempChipClass(temp) {
    if (temp >= 85) return 'temp-hot';
    if (temp >= 75) return 'temp-warm';
    return '';
  }

  function renderSparklineSvg(values, color) {
    if (!values || values.length < 2) {
      return `<div class="sparkline-wrap"><svg class="sparkline-svg" viewBox="0 0 300 60" preserveAspectRatio="none"></svg></div>`;
    }
    const w = 300;
    const h = 60;
    const pad = 4;
    const pts = values.map((v, i) => {
      const x = (i / (values.length - 1)) * w;
      const y = h - pad - (Math.max(0, Math.min(100, v)) / 100) * (h - pad * 2);
      return [x.toFixed(1), y.toFixed(1)];
    });
    const linePath = pts.map((p, i) => `${i === 0 ? 'M' : 'L'}${p[0]},${p[1]}`).join(' ');
    const areaPath = `${linePath} L${w},${h} L0,${h} Z`;
    const gradId = 'g' + Math.random().toString(36).slice(2, 8);

    return `
      <div class="sparkline-wrap">
        <svg class="sparkline-svg" viewBox="0 0 ${w} ${h}" preserveAspectRatio="none">
          <defs>
            <linearGradient id="${gradId}" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stop-color="${color}" stop-opacity="0.35"/>
              <stop offset="100%" stop-color="${color}" stop-opacity="0.02"/>
            </linearGradient>
          </defs>
          <path d="${areaPath}" fill="url(#${gradId})"/>
          <path d="${linePath}" fill="none" stroke="${color}" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/>
        </svg>
      </div>`;
  }

  function renderMonitor() {
    if (!latestMetrics) return;
    const m = latestMetrics;
    monitorSubtitle.textContent = `${serverName} · ${new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' })}`;

    const cpuBrand = detectCpuBrand(m.cpu_name);
    const cpuPct = Math.round(Number(m.cpu_usage_percent || 0));
    const cpuGhz = m.cpu_freq_mhz ? `${(m.cpu_freq_mhz / 1000).toFixed(2)} GHz` : '';

    const cpuCard = `
      <article class="hw-card brand-${cpuBrand.id}">
        <div class="hw-header">
          <div>
            <div class="hw-title-row">
              <span class="brand-pill ${cpuBrand.id}">${cpuBrand.badge}</span>
              <span class="hw-name">${escapeHtml(cleanModelName(m.cpu_name))}</span>
            </div>
            <div class="hw-meta">${m.cpu_cores || 0} núcleos${cpuGhz ? ' · ' + cpuGhz : ''}</div>
          </div>
          <div class="hw-big-val" style="color:${cpuBrand.accent}">${cpuPct}%</div>
        </div>
        <div class="hw-stats-row">
          ${m.cpu_temp_c != null ? `<span class="stat-chip ${tempChipClass(m.cpu_temp_c)}">🌡️ ${Math.round(m.cpu_temp_c)}°C</span>` : ''}
          ${cpuGhz ? `<span class="stat-chip">⚡ ${cpuGhz}</span>` : ''}
          <span class="stat-chip">🧩 ${m.cpu_cores || 0} cores</span>
        </div>
        ${renderSparklineSvg(cpuHistory, cpuBrand.accent)}
      </article>`;

    let gpuCard = '';
    if (m.gpu_available) {
      const gpuBrand = detectGpuBrand(m.gpu_name);
      const gpuPct = m.gpu_usage_percent != null ? Math.round(Number(m.gpu_usage_percent)) : null;
      const vramUsedGb = m.gpu_vram_used_mb != null ? (m.gpu_vram_used_mb / 1024).toFixed(1) : null;
      const vramTotalGb = m.gpu_vram_total_mb != null ? (m.gpu_vram_total_mb / 1024).toFixed(1) : null;
      const vramPct = (m.gpu_vram_used_mb != null && m.gpu_vram_total_mb > 0)
        ? Math.min(100, Math.round((m.gpu_vram_used_mb / m.gpu_vram_total_mb) * 100))
        : 0;

      gpuCard = `
        <article class="hw-card brand-${gpuBrand.id}">
          <div class="hw-header">
            <div>
              <div class="hw-title-row">
                <span class="brand-pill ${gpuBrand.id}">${gpuBrand.badge}</span>
                <span class="hw-name">${escapeHtml(cleanModelName(m.gpu_name || 'GPU'))}</span>
              </div>
              <div class="hw-meta">Tarjeta gráfica dedicada</div>
            </div>
            <div class="hw-big-val" style="color:${gpuBrand.accent}">${gpuPct != null ? gpuPct + '%' : '—'}</div>
          </div>
          <div class="hw-stats-row">
            ${m.gpu_temp_c != null ? `<span class="stat-chip ${tempChipClass(m.gpu_temp_c)}">🌡️ ${Math.round(m.gpu_temp_c)}°C</span>` : ''}
            ${m.gpu_power_watts != null ? `<span class="stat-chip">⚡ ${Math.round(m.gpu_power_watts)} W</span>` : ''}
            ${m.gpu_fan_percent != null ? `<span class="stat-chip">🌀 ${m.gpu_fan_percent}%</span>` : ''}
            ${m.gpu_clock_mhz != null ? `<span class="stat-chip">⏱️ ${m.gpu_clock_mhz} MHz</span>` : ''}
          </div>
          ${vramUsedGb != null && vramTotalGb != null ? `
            <div class="progress-row">
              <div class="progress-head"><span>VRAM</span><span>${vramUsedGb} / ${vramTotalGb} GB (${vramPct}%)</span></div>
              <div class="progress-bar"><div class="progress-fill" style="width:${vramPct}%;background:${gpuBrand.accent}"></div></div>
            </div>` : ''}
          ${renderSparklineSvg(gpuHistory, gpuBrand.accent)}
        </article>`;
    }

    const ramUsedGb = (Number(m.ram_used_mb || 0) / 1024).toFixed(1);
    const ramTotalGb = (Number(m.ram_total_mb || 0) / 1024).toFixed(1);
    const ramPct = Math.round(Number(m.ram_usage_percent || 0));

    const ramCard = `
      <article class="hw-card">
        <div class="hw-header">
          <div>
            <div class="hw-name">Memoria RAM</div>
            <div class="hw-meta">${ramUsedGb} GB en uso de ${ramTotalGb} GB</div>
          </div>
          <div class="hw-big-val" style="color:var(--accent-purple)">${ramPct}%</div>
        </div>
        <div class="progress-bar"><div class="progress-fill" style="width:${ramPct}%;background:var(--accent-purple)"></div></div>
        ${renderSparklineSvg(ramHistory, '#BF5AF2')}
      </article>`;

    const netCard = `
      <article class="hw-card">
        <div class="hw-name">Red</div>
        <div class="two-col-grid">
          <div class="mini-metric">
            <span class="mini-metric-label">↓ Descarga</span>
            <span class="mini-metric-val" style="color:var(--accent-green)">${formatSpeed(m.net_download_kbps)}</span>
          </div>
          <div class="mini-metric">
            <span class="mini-metric-label">↑ Subida</span>
            <span class="mini-metric-val" style="color:var(--accent)">${formatSpeed(m.net_upload_kbps)}</span>
          </div>
        </div>
      </article>`;

    const disks = Array.isArray(m.disks) ? m.disks : [];
    const disksCard = disks.length > 0 ? `
      <article class="hw-card">
        <div class="hw-name">Almacenamiento</div>
        ${disks.map((d) => {
          const pct = Math.min(100, Math.round(Number(d.usage_percent || 0)));
          const color = pct >= 90 ? 'var(--accent-red)' : pct >= 80 ? 'var(--accent-amber)' : 'var(--accent)';
          return `
            <div class="progress-row">
              <div class="progress-head">
                <span>💾 ${escapeHtml(d.mount)}</span>
                <span>${Number(d.used_gb || 0).toFixed(0)} / ${Number(d.total_gb || 0).toFixed(0)} GB (${pct}%)</span>
              </div>
              <div class="progress-bar"><div class="progress-fill" style="width:${pct}%;background:${color}"></div></div>
            </div>`;
        }).join('')}
      </article>` : '';

    const summaryCard = `
      <article class="hw-card">
        <div class="hw-name">Sistema</div>
        <div class="two-col-grid">
          <div class="mini-metric">
            <span class="mini-metric-label">⏱️ Tiempo activo</span>
            <span class="mini-metric-val">${formatUptime(m.uptime_seconds)}</span>
          </div>
          <div class="mini-metric">
            <span class="mini-metric-label">⚙️ Procesos</span>
            <span class="mini-metric-val">${Number(m.process_count || 0)}</span>
          </div>
        </div>
      </article>`;

    monitorContent.innerHTML = cpuCard + gpuCard + ramCard + netCard + disksCard + summaryCard;
  }

  // ── Icon Mapper (1:1 Android IconMapper + Base64 + Emoji) ─────────────────────
  const SVG_ICONS = {
    home: '<path d="M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z"/>',
    play: '<polygon points="6 4 20 12 6 20 6 4"/>',
    pause: '<rect x="6" y="4" width="4" height="16" rx="1"/><rect x="14" y="4" width="4" height="16" rx="1"/>',
    stop: '<rect x="5" y="5" width="14" height="14" rx="2"/>',
    next: '<polygon points="5 4 15 12 5 20 5 4"/><line x1="19" y1="5" x2="19" y2="19"/>',
    prev: '<polygon points="19 20 9 12 19 4 19 20"/><line x1="5" y1="19" x2="5" y2="5"/>',
    vol_up: '<polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M15.54 8.46a5 5 0 0 1 0 7.07"/><path d="M19.07 4.93a10 10 0 0 1 0 14.14"/>',
    vol_down: '<polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M15.54 8.46a5 5 0 0 1 0 7.07"/>',
    mute: '<polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><line x1="23" y1="9" x2="17" y2="15"/><line x1="17" y1="9" x2="23" y2="15"/>',
    mic: '<path d="M12 1a3 3 0 0 0-3 3v8a3 3 0 0 0 6 0V4a3 3 0 0 0-3-3z"/><path d="M19 10v2a7 7 0 0 1-14 0v-2"/><line x1="12" y1="19" x2="12" y2="23"/><line x1="8" y1="23" x2="16" y2="23"/>',
    mic_off: '<line x1="1" y1="1" x2="23" y2="23"/><path d="M9 9v3a3 3 0 0 0 5.12 2.12M15 9.34V4a3 3 0 0 0-5.94-.6"/><path d="M17 16.95A7 7 0 0 1 5 12v-2m14 0v2"/><line x1="12" y1="19" x2="12" y2="23"/><line x1="8" y1="23" x2="16" y2="23"/>',
    record: '<circle cx="12" cy="12" r="7" fill="currentColor"/>',
    computer: '<rect x="2" y="3" width="20" height="14" rx="2"/><line x1="8" y1="21" x2="16" y2="21"/><line x1="12" y1="17" x2="12" y2="21"/>',
    keyboard: '<rect x="2" y="5" width="20" height="14" rx="2"/><path d="M6 9h.01M10 9h.01M14 9h.01M18 9h.01M6 13h.01M10 13h.01M14 13h.01M18 13h.01M8 16h8"/>',
    settings: '<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06A1.65 1.65 0 0 0 4.68 15a1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9"/>',
    power: '<path d="M18.36 6.64a9 9 0 1 1-12.73 0"/><line x1="12" y1="2" x2="12" y2="12"/>',
    lock: '<rect x="3" y="11" width="18" height="11" rx="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/>',
    apps: '<rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/>',
    folder: '<path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"/>',
    launch: '<path d="M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6"/><polyline points="15 3 21 3 21 9"/><line x1="10" y1="14" x2="21" y2="3"/>',
    web: '<circle cx="12" cy="12" r="10"/><line x1="2" y1="12" x2="22" y2="12"/><path d="M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z"/>',
    public: '<circle cx="12" cy="12" r="10"/><line x1="2" y1="12" x2="22" y2="12"/><path d="M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z"/>',
    game: '<rect x="2" y="6" width="20" height="12" rx="4"/><path d="M6 12h4m-2-2v4m7-1h.01M18 11h.01"/>',
    tv: '<rect x="2" y="7" width="20" height="15" rx="2"/><polyline points="17 2 12 7 7 2"/>',
    stream: '<circle cx="12" cy="12" r="2"/><path d="M16.24 7.76a6 6 0 0 1 0 8.49m-8.48-.01a6 6 0 0 1 0-8.49m11.31-2.82a10 10 0 0 1 0 14.14m-14.14 0a10 10 0 0 1 0-14.14"/>',
    chat: '<path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/>',
    info: '<circle cx="12" cy="12" r="10"/><line x1="12" y1="16" x2="12" y2="12"/><line x1="12" y1="8" x2="12.01" y2="8"/>',
    warning: '<path d="M10.29 3.86 1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/>',
    error: '<circle cx="12" cy="12" r="10"/><line x1="15" y1="9" x2="9" y2="15"/><line x1="9" y1="9" x2="15" y2="15"/>',
    default: '<circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="3" fill="currentColor"/>'
  };

  function inferFallbackIcon(actionType, actionValue) {
    const t = String(actionType || '').toUpperCase();
    const v = String(actionValue || '').toUpperCase();
    if (t === 'OPEN_URL') return 'web';
    if (t === 'OBS_SCENE_SWITCH') return v.includes('RECORD') ? 'record' : 'stream';
    if (t === 'TIKTOK_LIVE_STUDIO') return 'tv';
    if (t === 'KEYBOARD_HOTKEY') return 'keyboard';
    if (t === 'LAUNCH_APP') return 'launch';
    if (t === 'NAVIGATE') return 'folder';
    if (t === 'SYSTEM_COMMAND') return v === 'LOCK_PC' ? 'lock' : 'power';
    if (t === 'VOICEMEETER') return 'mic';
    if (t === 'MEDIA_CONTROL') {
      if (v.includes('MUTE')) return 'mute';
      if (v.includes('UP')) return 'vol_up';
      if (v.includes('DOWN')) return 'vol_down';
      if (v.includes('NEXT')) return 'next';
      if (v.includes('PREV')) return 'prev';
      return 'play';
    }
    return 'default';
  }

  function renderButtonIcon(iconName, actionType, actionValue) {
    const raw = String(iconName || '').trim();
    if (raw.startsWith('data:image/')) {
      return `<img class="tile-icon-img" src="${escapeHtml(raw)}" alt="" />`;
    }
    const lower = raw.toLowerCase();
    if (lower && lower !== 'none' && SVG_ICONS[lower]) {
      return `<svg class="tile-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">${SVG_ICONS[lower]}</svg>`;
    }
    // Non-ASCII emoji or symbol stored directly in icon_name
    if (raw && lower !== 'none' && /[^\x00-\x7F]/.test(raw)) {
      return `<span class="tile-emoji">${escapeHtml(raw)}</span>`;
    }
    const fallback = inferFallbackIcon(actionType, actionValue);
    return `<svg class="tile-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">${SVG_ICONS[fallback]}</svg>`;
  }

  // ── Boot ──────────────────────────────────────────────────────────────────────
  connect();
})();
