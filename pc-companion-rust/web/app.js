(() => {
  'use strict';

  // ── State ─────────────────────────────────────────────────────────────────────
  let ws = null;
  let reconnectTimer = null;
  let authenticated = false;
  let authBlocked = false; // true when denied/revoked so we wait for explicit user retry
  let authNonce = '';
  const PERMANENT_WEB_UUID = 'WEB-DEVICE-MAIN';
  const CLIENT_UI_VERSION = '9';
  let serverName = 'Stream Dock Pro PC';
  let workspaces = []; // [{ uuid, display_name, status, workspace }]
  let activeWorkspaceUuid = PERMANENT_WEB_UUID;
  let activeProfileId = '';
  let activeTab = 'panel';

  let liveState = null;
  let audioMixerState = null;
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

  // Pure-JS SHA-256 & HMAC-SHA256 (funciona sobre http:// en LAN donde crypto.subtle no está disponible)
  function sha256Bytes(bytes) {
    const K = [
      0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
      0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
      0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
      0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
      0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
      0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
      0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
      0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2
    ];
    let h0 = 0x6a09e667, h1 = 0xbb67ae85, h2 = 0x3c6ef372, h3 = 0xa54ff53a;
    let h4 = 0x510e527f, h5 = 0x9b05688c, h6 = 0x1f83d9ab, h7 = 0x5be0cd19;
    const bitLenHi = Math.floor((bytes.length * 8) / 0x100000000);
    const bitLenLo = (bytes.length * 8) >>> 0;
    const paddedLen = Math.ceil((bytes.length + 9) / 64) * 64;
    const padded = new Uint8Array(paddedLen);
    padded.set(bytes);
    padded[bytes.length] = 0x80;
    const dv = new DataView(padded.buffer);
    dv.setUint32(paddedLen - 8, bitLenHi, false);
    dv.setUint32(paddedLen - 4, bitLenLo, false);

    const w = new Uint32Array(64);
    for (let off = 0; off < paddedLen; off += 64) {
      for (let i = 0; i < 16; i++) w[i] = dv.getUint32(off + i * 4, false);
      for (let i = 16; i < 64; i++) {
        const s0 = ((w[i - 15] >>> 7) | (w[i - 15] << 25)) ^ ((w[i - 15] >>> 18) | (w[i - 15] << 14)) ^ (w[i - 15] >>> 3);
        const s1 = ((w[i - 2] >>> 17) | (w[i - 2] << 15)) ^ ((w[i - 2] >>> 19) | (w[i - 2] << 13)) ^ (w[i - 2] >>> 10);
        w[i] = (w[i - 16] + s0 + w[i - 7] + s1) >>> 0;
      }
      let a = h0, b = h1, c = h2, d = h3, e = h4, f = h5, g = h6, h = h7;
      for (let i = 0; i < 64; i++) {
        const S1 = ((e >>> 6) | (e << 26)) ^ ((e >>> 11) | (e << 21)) ^ ((e >>> 25) | (e << 7));
        const ch = (e & f) ^ (~e & g);
        const temp1 = (h + S1 + ch + K[i] + w[i]) >>> 0;
        const S0 = ((a >>> 2) | (a << 30)) ^ ((a >>> 13) | (a << 19)) ^ ((a >>> 22) | (a << 10));
        const maj = (a & b) ^ (a & c) ^ (b & c);
        const temp2 = (S0 + maj) >>> 0;
        h = g; g = f; f = e; e = (d + temp1) >>> 0;
        d = c; c = b; b = a; a = (temp1 + temp2) >>> 0;
      }
      h0 = (h0 + a) >>> 0; h1 = (h1 + b) >>> 0; h2 = (h2 + c) >>> 0; h3 = (h3 + d) >>> 0;
      h4 = (h4 + e) >>> 0; h5 = (h5 + f) >>> 0; h6 = (h6 + g) >>> 0; h7 = (h7 + h) >>> 0;
    }
    const out = new Uint8Array(32);
    const outDv = new DataView(out.buffer);
    [h0, h1, h2, h3, h4, h5, h6, h7].forEach((v, idx) => outDv.setUint32(idx * 4, v, false));
    return out;
  }

  function computePinProof(pin, nonce, clientId) {
    const enc = new TextEncoder();
    let keyBytes = enc.encode(String(pin || '').trim());
    if (keyBytes.length > 64) keyBytes = sha256Bytes(keyBytes);
    const keyBlock = new Uint8Array(64);
    keyBlock.set(keyBytes);
    const iPad = new Uint8Array(64);
    const oPad = new Uint8Array(64);
    for (let i = 0; i < 64; i++) {
      iPad[i] = keyBlock[i] ^ 0x36;
      oPad[i] = keyBlock[i] ^ 0x5c;
    }
    const msgBytes = enc.encode(`${String(nonce || '').trim()}:${String(clientId || '').trim()}`);
    const innerInput = new Uint8Array(64 + msgBytes.length);
    innerInput.set(iPad, 0);
    innerInput.set(msgBytes, 64);
    const innerHash = sha256Bytes(innerInput);
    const outerInput = new Uint8Array(96);
    outerInput.set(oPad, 0);
    outerInput.set(innerHash, 64);
    const digest = sha256Bytes(outerInput);
    return Array.from(digest).map((b) => b.toString(16).padStart(2, '0')).join('');
  }

  function sendRegisterWebViewer() {
    if (!ws || ws.readyState !== WebSocket.OPEN) return;
    const cleanPin = String(enteredPin || '').replace(/[\s·-]/g, '');
    const payload = {
      display_name: detectBrowserDisplayName(),
      lang: (navigator.language || 'es').slice(0, 2)
    };
    if (cleanPin) {
      if (authNonce) {
        payload.pin_proof = computePinProof(cleanPin, authNonce, webClientId);
      } else {
        payload.pin = cleanPin;
      }
    }
    ws.send(JSON.stringify({
      type: 'register_web_viewer',
      uuid: webClientId,
      timestamp: Date.now(),
      payload
    }));
  }

  function connect() {
    clearTimeout(reconnectTimer);
    if (ws) {
      try { ws.onclose = null; ws.close(); } catch (_) {}
    }

    authNonce = '';
    const proto = location.protocol === 'https:' ? 'wss:' : 'ws:';
    setConnStatus('', 'Conectando...');
    if (!authenticated && !authBlocked) {
      showSecurityState('connecting');
    }

    ws = new WebSocket(`${proto}//${location.host}/ws`);

    ws.onopen = () => {
      // Si el usuario aún no ingresó PIN, registrar inmediatamente (para sesiones ya aprobadas o pedir PIN).
      // Si ya hay PIN ingresado, esperar `auth_challenge` para enviar `pin_proof` sin texto plano.
      if (!authBlocked && !enteredPin) {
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
      authNonce = '';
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
      case 'auth_challenge': {
        if (payload.nonce) {
          authNonce = String(payload.nonce);
        }
        if (!authenticated && !authBlocked && enteredPin) {
          sendRegisterWebViewer();
        }
        break;
      }

      case 'auth_required': {
        if (payload.nonce) {
          authNonce = String(payload.nonce);
        }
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

      case 'audio_mixer_state': {
        audioMixerState = payload;
        if (activeTab === 'panel') {
          renderVolumeDocks();
          updateAudioSliderTilesInPlace();
        }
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
      const { showPc, showSpotify, showVm, customBars } = profileVolumeDocksFlags(wsObj, prof);
      const profBtns = Array.isArray(wsObj?.buttons) ? wsObj.buttons.filter((b) => b.profile_id === prof?.id) : [];
      const hasAudioMixerTile = profBtns.some((b) => {
        const t = String(b.action_type || '').toUpperCase();
        const v = String(b.action_value || '').toUpperCase();
        return t === 'AUDIO_MIXER' || v.startsWith('VOLUME_SLIDER_DEVICE:') || v.startsWith('VOLUME_SLIDER_APP:') || v.startsWith('VOLUME_SLIDER_MIC') || v.startsWith('DEVICE_MUTE:') || v.startsWith('APP_MUTE:');
      });
      const needsAudio = showPc || showSpotify;
      const needsVm = showVm;
      const needsMixer = customBars.length > 0 || hasAudioMixerTile;
      if (needsAudio || needsVm || needsMixer) {
        if (needsAudio) sendWs('get_audio_state', {});
        if (needsVm) sendWs('voicemeeter_get_state', {});
        if (needsMixer) sendWs('get_audio_mixer', {});
        audioPollTimer = setInterval(() => {
          if (!authenticated || activeTab !== 'panel' || document.visibilityState !== 'visible') return;
          if (needsAudio) sendWs('get_audio_state', {});
          if (needsVm) sendWs('voicemeeter_get_state', {});
          if (needsMixer) sendWs('get_audio_mixer', {});
        }, 2500);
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

    // Multi-directional span placement (expands into nearest free cells without altering btn.position)
    const placements = computeDeckGridPlacements(rows, cols, byPos);
    deckGrid.innerHTML = '';

    for (const p of placements) {
      const pos = p.position;
      const btn = p.btn;

      if (!btn) {
        const empty = document.createElement('div');
        empty.className = 'deck-tile empty';
        empty.style.gridColumn = `${p.col + 1}`;
        empty.style.gridRow = `${p.row + 1}`;
        deckGrid.appendChild(empty);
        continue;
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
      tile.style.gridColumn = `${p.col + 1} / span ${p.colSpan}`;
      tile.style.gridRow = `${p.row + 1} / span ${p.rowSpan}`;
      tile.style.background = normalizeColor(bgColor);

      let badgeHtml = '';
      if (tally.badge) {
        badgeHtml = `<span class="tile-badge">${escapeHtml(tally.badge)}</span>`;
      } else if (btn.is_push_to_talk) {
        badgeHtml = `<span class="tile-badge">PTT</span>`;
      } else if (btn.toggle_state_enabled) {
        badgeHtml = `<span class="tile-badge">${isToggled ? 'ON' : 'OFF'}</span>`;
      }

      const valUpper = String(btn.action_value || '').toUpperCase();
      const isAudioSliderTile =
        valUpper.startsWith('VOLUME_SLIDER_DEVICE:') ||
        valUpper.startsWith('VOLUME_SLIDER_APP:') ||
        valUpper === 'VOLUME_SLIDER_MIC' ||
        valUpper.startsWith('VOLUME_SLIDER_MIC:');

      if (isAudioSliderTile) {
        const resolved = resolveAudioSliderActionState(btn.action_value || '');
        tile.classList.add('audio-slider-tile');
        tile.dataset.audioSliderValue = btn.action_value || '';
        const fillColor = resolved.muted ? 'rgba(239, 68, 68, 0.28)' : 'rgba(255, 255, 255, 0.24)';
        tile.innerHTML = `
          <div class="audio-tile-fill" style="height:${resolved.percent}%;background:${fillColor}"></div>
          <span class="tile-badge">${resolved.muted ? 'MUTE' : `${resolved.percent}%`}</span>
          ${renderButtonIcon(iconName, btn.action_type, btn.action_value)}
          ${label ? `<span class="tile-label">${escapeHtml(label)}</span>` : ''}
        `;
        bindAudioSliderTileInteractions(tile, btn);
      } else {
        tile.innerHTML = `
          ${badgeHtml}
          ${renderButtonIcon(iconName, btn.action_type, btn.action_value)}
          ${label ? `<span class="tile-label">${escapeHtml(label)}</span>` : ''}
        `;
        bindTileInteractions(tile, btn, key);
      }
      deckGrid.appendChild(tile);
    }

    renderVolumeDocks();
  }

  function isDeckTileActive(btn) {
    if (!btn) return false;
    const hasAction = Boolean(btn.action_type && btn.action_type !== 'NONE');
    const isDial = String(btn.widget_kind || '').toLowerCase() === 'dial';
    const hasLabel = Boolean(btn.label && String(btn.label).trim() !== '');
    const icon = String(btn.icon_name || '').trim().toLowerCase();
    const hasIcon = Boolean(icon && icon !== 'none' && icon !== 'default');
    return hasAction || isDial || hasLabel || hasIcon || Number(btn.col_span || 1) > 1 || Number(btn.row_span || 1) > 1;
  }

  function findBestSpanRect(anchorRow, anchorCol, requestedColSpan, requestedRowSpan, rows, cols, occupied, btn) {
    const maxW = Math.min(Math.max(1, requestedColSpan), cols);
    const maxH = Math.min(Math.max(1, requestedRowSpan), rows);

    let bestRow = anchorRow;
    let bestCol = anchorCol;
    let bestW = 1;
    let bestH = 1;
    let bestArea = 1;
    let bestDimDiff = (maxW - 1) + (maxH - 1);
    let bestShiftScore = 0;

    for (let h = maxH; h >= 1; h--) {
      const minStartRow = Math.max(0, anchorRow - h + 1);
      const maxStartRow = Math.min(anchorRow, rows - h);
      if (minStartRow > maxStartRow) continue;

      for (let w = maxW; w >= 1; w--) {
        const area = w * h;
        if (area < bestArea) continue;

        const minStartCol = Math.max(0, anchorCol - w + 1);
        const maxStartCol = Math.min(anchorCol, cols - w);
        if (minStartCol > maxStartCol) continue;

        const dimDiff = (maxW - w) + (maxH - h);

        for (let sr = maxStartRow; sr >= minStartRow; sr--) {
          for (let sc = maxStartCol; sc >= minStartCol; sc--) {
            const shiftScore = (anchorCol - sc) + (anchorRow - sr);
            const isBetter = area > bestArea
              || (area === bestArea && dimDiff < bestDimDiff)
              || (area === bestArea && dimDiff === bestDimDiff && shiftScore < bestShiftScore);
            if (!isBetter) continue;

            let fits = true;
            for (let rr = sr; rr < sr + h && fits; rr++) {
              for (let cc = sc; cc < sc + w; cc++) {
                if (rr === anchorRow && cc === anchorCol) continue;
                if (occupied.has(rr * cols + cc)) {
                  fits = false;
                  break;
                }
              }
            }

            if (fits) {
              bestRow = sr;
              bestCol = sc;
              bestW = w;
              bestH = h;
              bestArea = area;
              bestDimDiff = dimDiff;
              bestShiftScore = shiftScore;
            }
          }
        }
      }
    }

    return {
      position: anchorRow * cols + anchorCol,
      row: bestRow,
      col: bestCol,
      colSpan: bestW,
      rowSpan: bestH,
      btn
    };
  }

  function computeDeckGridPlacements(rows, cols, byPos) {
    const safeRows = Math.max(1, rows);
    const safeCols = Math.max(1, cols);
    const totalSlots = safeRows * safeCols;
    const occupied = new Set();
    const activePositions = [];

    for (let pos = 0; pos < totalSlots; pos++) {
      const btn = byPos.get(pos);
      if (isDeckTileActive(btn)) {
        occupied.add(pos);
        activePositions.push(pos);
      }
    }

    const placements = [];

    for (const pos of activePositions) {
      const btn = byPos.get(pos);
      const anchorRow = Math.floor(pos / safeCols);
      const anchorCol = pos % safeCols;
      const reqColSpan = Math.min(Math.max(1, Number(btn.col_span || 1)), 4);
      const reqRowSpan = Math.min(Math.max(1, Number(btn.row_span || 1)), 4);

      const placement = (reqColSpan === 1 && reqRowSpan === 1)
        ? { position: pos, row: anchorRow, col: anchorCol, colSpan: 1, rowSpan: 1, btn }
        : findBestSpanRect(anchorRow, anchorCol, reqColSpan, reqRowSpan, safeRows, safeCols, occupied, btn);

      for (let rr = placement.row; rr < placement.row + placement.rowSpan; rr++) {
        for (let cc = placement.col; cc < placement.col + placement.colSpan; cc++) {
          occupied.add(rr * safeCols + cc);
        }
      }
      placements.push(placement);
    }

    for (let pos = 0; pos < totalSlots; pos++) {
      if (!occupied.has(pos)) {
        placements.push({
          position: pos,
          row: Math.floor(pos / safeCols),
          col: pos % safeCols,
          colSpan: 1,
          rowSpan: 1,
          btn: null
        });
      }
    }

    placements.sort((a, b) => a.position - b.position);
    return placements;
  }

  function resolveAudioMixerTarget(kind, target) {
    if (!audioMixerState) return { percent: 80, muted: false };
    const k = String(kind || 'output').toLowerCase();
    if (k === 'mic') {
      return {
        percent: clampPercent(audioMixerState.mic_volume_percent ?? 80),
        muted: Boolean(audioMixerState.mic_muted)
      };
    }
    if (k === 'app') {
      const sessions = Array.isArray(audioMixerState.sessions) ? audioMixerState.sessions : [];
      const needle = String(target || '').toLowerCase();
      const s = sessions.find((x) =>
        String(x.process_name || x.app_name || '').toLowerCase() === needle ||
        String(x.display_name || '').toLowerCase() === needle
      );
      if (s) return { percent: clampPercent(s.volume_percent), muted: Boolean(s.muted) };
      return { percent: 100, muted: false };
    }
    const allDevs = []
      .concat(Array.isArray(audioMixerState.outputs) ? audioMixerState.outputs : [])
      .concat(Array.isArray(audioMixerState.inputs) ? audioMixerState.inputs : []);
    const needle = String(target || '').toLowerCase();
    const d = allDevs.find((x) =>
      String(x.id || '').toLowerCase() === needle ||
      String(x.name || '').toLowerCase() === needle
    );
    if (d) return { percent: clampPercent(d.volume_percent), muted: Boolean(d.muted) };
    return { percent: 80, muted: false };
  }

  function resolveAudioSliderActionState(actionValue) {
    const raw = String(actionValue || '');
    const upper = raw.toUpperCase();
    if (upper === 'VOLUME_SLIDER_MIC' || upper.startsWith('VOLUME_SLIDER_MIC:')) {
      return resolveAudioMixerTarget('mic', 'DEFAULT_MIC');
    }
    if (upper.startsWith('VOLUME_SLIDER_DEVICE:')) {
      const target = raw.slice('VOLUME_SLIDER_DEVICE:'.length);
      return resolveAudioMixerTarget('output', target);
    }
    if (upper.startsWith('VOLUME_SLIDER_APP:')) {
      const target = raw.slice('VOLUME_SLIDER_APP:'.length);
      return resolveAudioMixerTarget('app', target);
    }
    return { percent: 80, muted: false };
  }

  function updateAudioSliderTilesInPlace() {
    if (!deckGrid) return;
    deckGrid.querySelectorAll('.deck-tile.audio-slider-tile').forEach((tile) => {
      if (tile.dataset.dragging === '1') return;
      const resolved = resolveAudioSliderActionState(tile.dataset.audioSliderValue || '');
      const fill = tile.querySelector('.audio-tile-fill');
      const badge = tile.querySelector('.tile-badge');
      if (fill) {
        fill.style.height = `${resolved.percent}%`;
        fill.style.background = resolved.muted ? 'rgba(239, 68, 68, 0.28)' : 'rgba(255, 255, 255, 0.24)';
      }
      if (badge) {
        badge.textContent = resolved.muted ? 'MUTE' : `${resolved.percent}%`;
      }
    });
  }

  function bindAudioSliderTileInteractions(tile, btn) {
    const raw = String(btn.action_value || '');
    const upper = raw.toUpperCase();
    let startY = 0;
    let moved = false;
    let lastSentAt = 0;

    const sendLevel = (pct) => {
      if (upper === 'VOLUME_SLIDER_MIC' || upper.startsWith('VOLUME_SLIDER_MIC:')) {
        sendWs('set_mic_volume', { volume: pct });
      } else if (upper.startsWith('VOLUME_SLIDER_DEVICE:')) {
        sendWs('set_device_volume', { device_id: raw.slice('VOLUME_SLIDER_DEVICE:'.length), volume: pct });
      } else if (upper.startsWith('VOLUME_SLIDER_APP:')) {
        sendWs('set_app_volume', { process_name: raw.slice('VOLUME_SLIDER_APP:'.length), volume: pct });
      }
    };

    const sendMute = () => {
      if (upper === 'VOLUME_SLIDER_MIC' || upper.startsWith('VOLUME_SLIDER_MIC:')) {
        sendWs('toggle_mic_mute', {});
      } else if (upper.startsWith('VOLUME_SLIDER_DEVICE:')) {
        sendWs('toggle_device_mute', { device_id: raw.slice('VOLUME_SLIDER_DEVICE:'.length) });
      } else if (upper.startsWith('VOLUME_SLIDER_APP:')) {
        sendWs('toggle_app_mute', { process_name: raw.slice('VOLUME_SLIDER_APP:'.length) });
      }
    };

    const applyY = (clientY, force) => {
      const rect = tile.getBoundingClientRect();
      const ratio = 1 - (clientY - rect.top) / Math.max(1, rect.height);
      const pct = clampPercent(ratio * 100);
      const fill = tile.querySelector('.audio-tile-fill');
      const badge = tile.querySelector('.tile-badge');
      if (fill) fill.style.height = `${pct}%`;
      if (badge) badge.textContent = `${pct}%`;
      const now = Date.now();
      if (force || now - lastSentAt >= 45 || pct === 0 || pct === 100) {
        lastSentAt = now;
        sendLevel(pct);
      }
    };

    tile.addEventListener('pointerdown', (e) => {
      startY = e.clientY;
      moved = false;
      tile.dataset.dragging = '1';
      tile.setPointerCapture(e.pointerId);
    });
    tile.addEventListener('pointermove', (e) => {
      if (!tile.hasPointerCapture(e.pointerId)) return;
      if (Math.abs(e.clientY - startY) > 8) moved = true;
      if (moved) applyY(e.clientY, false);
    });
    tile.addEventListener('pointerup', (e) => {
      if (!tile.hasPointerCapture(e.pointerId)) return;
      tile.releasePointerCapture(e.pointerId);
      tile.dataset.dragging = '0';
      if (moved) {
        applyY(e.clientY, true);
      } else {
        vibrate(10);
        sendMute();
      }
    });
    tile.addEventListener('pointercancel', () => {
      tile.dataset.dragging = '0';
    });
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

    if ((type === 'OBS_SCENE_SWITCH' || type === 'OBS_CONTROL') && obs) {
      const rawVal = String(btn.action_value || '').trim();
      const streaming = Boolean(obs.streaming || obs.is_streaming);
      const recording = Boolean(obs.recording || obs.is_recording);
      if ((val === 'START_STREAM' || val === 'STOP_STREAM' || val === 'TOGGLE_STREAM') && streaming) {
        return { cls: 'tally-live', badge: 'LIVE' };
      }
      if ((val === 'START_RECORD' || val === 'STOP_RECORD' || val === 'TOGGLE_RECORD') && recording) {
        return { cls: 'tally-rec', badge: 'REC' };
      }
      if (val.startsWith('SELIVE_SCENE:')) {
        const rest = rawVal.slice('SELIVE_SCENE:'.length);
        const sep = rest.indexOf('|');
        if (sep > 0 && obs.canvas_scenes) {
          const canvasName = rest.slice(0, sep).trim();
          const sceneName = rest.slice(sep + 1).trim();
          const matchedEntry = Object.entries(obs.canvas_scenes).find(
            ([k]) => k.toLowerCase() === canvasName.toLowerCase()
          );
          if (matchedEntry && String(matchedEntry[1] || '').toLowerCase() === sceneName.toLowerCase()) {
            return { cls: 'tally-active', badge: 'ACTIVA' };
          }
        }
      } else if (val.startsWith('SELIVE_SOURCE_TOGGLE:')) {
        const key = rawVal.slice('SELIVE_SOURCE_TOGGLE:'.length).trim().toLowerCase();
        if (obs.source_visibility) {
          const found = Object.entries(obs.source_visibility).find(([k]) => k.toLowerCase() === key);
          if (found && found[1]) return { cls: 'tally-active', badge: 'ON' };
        }
      } else if (val.startsWith('SOURCE_TOGGLE:')) {
        const key = rawVal.slice('SOURCE_TOGGLE:'.length).trim().toLowerCase();
        if (obs.source_visibility) {
          const exact = Object.entries(obs.source_visibility).find(([k]) => k.toLowerCase() === key);
          if (exact && exact[1]) return { cls: 'tally-active', badge: 'ON' };
          const sep = key.indexOf('|');
          if (sep > 0) {
            const tail = '|' + key.slice(sep + 1).trim();
            const fallback = Object.entries(obs.source_visibility).find(([k]) => k.toLowerCase().endsWith(tail));
            if (fallback && fallback[1]) return { cls: 'tally-active', badge: 'ON' };
          }
        }
      } else if (val.startsWith('SELIVE_MULTISTREAM_TOGGLE:')) {
        const target = rawVal.slice('SELIVE_MULTISTREAM_TOGGLE:'.length).trim().toLowerCase();
        if (obs.multistream_targets) {
          const found = Object.entries(obs.multistream_targets).find(([k]) => k.toLowerCase() === target);
          if (found && found[1]) return { cls: 'tally-active', badge: 'ON' };
        }
      } else if (obs.current_scene && rawVal && !val.startsWith('SELIVE_')) {
        const targetScene = val.startsWith('SWITCH_SCENE:')
          ? rawVal.slice('SWITCH_SCENE:'.length).trim()
          : (val.startsWith('SCENE:') ? rawVal.slice('SCENE:'.length).trim() : rawVal);
        if (targetScene && obs.current_scene.toLowerCase() === targetScene.toLowerCase()) {
          return { cls: 'tally-active', badge: 'ACTIVA' };
        }
      }
    }

    if (val.includes('MIC_MUTE') && (liveState?.mic_muted || audioMixerState?.mic_muted)) {
      return { cls: 'tally-live', badge: 'MUTE' };
    }
    if (audioMixerState) {
      if (val.startsWith('DEVICE_MUTE:')) {
        const target = String(btn.action_value || '').slice('DEVICE_MUTE:'.length);
        const st = resolveAudioMixerTarget('output', target);
        if (st.muted) return { cls: 'tally-live', badge: 'MUTE' };
      } else if (val.startsWith('APP_MUTE:')) {
        const target = String(btn.action_value || '').slice('APP_MUTE:'.length);
        const st = resolveAudioMixerTarget('app', target);
        if (st.muted) return { cls: 'tally-live', badge: 'MUTE' };
      } else if (val.startsWith('SET_AUDIO_OUTPUT:')) {
        const id = String(btn.action_value || '').slice('SET_AUDIO_OUTPUT:'.length);
        if (audioMixerState.default_output_id && audioMixerState.default_output_id.toLowerCase() === id.toLowerCase()) {
          return { cls: 'tally-active', badge: 'ACTIVO' };
        }
      } else if (val.startsWith('SET_AUDIO_INPUT:')) {
        const id = String(btn.action_value || '').slice('SET_AUDIO_INPUT:'.length);
        if (audioMixerState.default_input_id && audioMixerState.default_input_id.toLowerCase() === id.toLowerCase()) {
          return { cls: 'tally-active', badge: 'ACTIVO' };
        }
      }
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

  function dispatchAction(btn, actionType, actionValue, eventKind = 'press', trigger = 'tap') {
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

    // El servidor resuelve y autoriza la acción/macro directamente desde su workspace Web.
    const payload = {
      profile_id: btn.profile_id,
      position: btn.position,
      trigger,
      action_type: type,
      action_value: val,
      event: eventKind
    };
    sendWs('action', payload, activeWorkspaceUuid);
  }

  function executeButtonAction(btn, key, actionType, actionValue, trigger = 'tap') {
    const run = () => {
      vibrate(14);
      let finalValue = actionValue;
      let finalTrigger = trigger;
      if (btn.toggle_state_enabled && trigger === 'tap' && actionType === btn.action_type) {
        const nextState = !toggleStates[key];
        toggleStates[key] = nextState;
        if (!nextState && btn.toggle_action_value) {
          finalValue = btn.toggle_action_value;
          finalTrigger = 'toggle_off';
        }
        renderDeck();
      }
      dispatchAction(btn, actionType, finalValue, 'press', finalTrigger);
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
        dispatchAction(btn, btn.action_type, btn.action_value, 'press', 'tap');
        return;
      }

      if (btn.long_press_action_type) {
        longPressTimer = setTimeout(() => {
          longPressed = true;
          tile.classList.remove('pressed');
          executeButtonAction(btn, key, btn.long_press_action_type, btn.long_press_action_value || '', 'long_press');
        }, 520);
      }
    });

    const release = () => {
      tile.classList.remove('pressed');
      clearTimeout(longPressTimer);
      if (pttActive) {
        pttActive = false;
        dispatchAction(btn, btn.action_type, btn.action_value, 'up', 'tap');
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
          executeButtonAction(btn, key, btn.double_tap_action_type, btn.double_tap_action_value || '', 'double_tap');
          return;
        }
        lastTapTimes[key] = now;
        clearTimeout(pendingTapTimers[key]);
        pendingTapTimers[key] = setTimeout(() => {
          executeButtonAction(btn, key, btn.action_type, btn.action_value, 'tap');
        }, 295);
      } else {
        executeButtonAction(btn, key, btn.action_type, btn.action_value, 'tap');
      }
    });
  }

  // ── Profile Vertical Volume Docks ─────────────────────────────────────────────
  function profileVolumeDocksFlags(wsObj, prof) {
    if (!prof) return { showPc: false, showSpotify: false, showVm: false, customBars: [] };
    const btns = Array.isArray(wsObj?.buttons) ? wsObj.buttons : [];
    const hasLegacyPc = btns.some(
      (b) => b.profile_id === prof.id && String(b.action_value || '').toUpperCase() === 'VOLUME_SLIDER_PC'
    );
    const hasLegacySpotify = btns.some(
      (b) => b.profile_id === prof.id && String(b.action_value || '').toUpperCase() === 'VOLUME_SLIDER_SPOTIFY'
    );
    const customBars = Array.isArray(prof.custom_volume_bars) ? prof.custom_volume_bars : [];
    return {
      showPc: Boolean(prof.show_pc_volume_dock) || hasLegacyPc,
      showSpotify: Boolean(prof.show_spotify_volume_dock) || hasLegacySpotify,
      showVm: Boolean(prof.show_voicemeeter_volume_dock),
      customBars
    };
  }

  function renderVolumeDocks() {
    const wsObj = getActiveWorkspace();
    const prof = getActiveProfile();
    if (!prof) {
      volumeDocks.classList.add('hidden');
      return;
    }

    const { showPc, showSpotify, showVm, customBars } = profileVolumeDocksFlags(wsObj, prof);

    if (!showPc && !showSpotify && !showVm && customBars.length === 0) {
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

    for (const bar of customBars) {
      const barKind = String(bar.kind || 'output').toLowerCase();
      const metrics = resolveAudioMixerTarget(barKind, bar.target || '');
      const label = String(bar.label || bar.target || 'Audio');
      const shortTitle = label.length > 8 ? label.slice(0, 7) + '…' : label;
      volumeDocks.appendChild(createFaderDock({
        kind: 'custom',
        title: shortTitle,
        accentColor: normalizeColor(bar.color || '#3B82F6'),
        percent: metrics.percent,
        muted: metrics.muted,
        onChange: (val) => {
          if (barKind === 'mic') {
            sendWs('set_mic_volume', { volume: val });
          } else if (barKind === 'app') {
            sendWs('set_app_volume', { process_name: bar.target, volume: val });
          } else {
            sendWs('set_device_volume', { device_id: bar.target, volume: val });
          }
        },
        onMute: () => {
          if (barKind === 'mic') {
            sendWs('toggle_mic_mute', {});
          } else if (barKind === 'app') {
            sendWs('toggle_app_mute', { process_name: bar.target });
          } else {
            sendWs('toggle_device_mute', { device_id: bar.target });
          }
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

  function createFaderDock({ kind, title, percent, muted, accentColor, onChange, onMute, onCycleTitle }) {
    const dock = document.createElement('div');
    dock.className = `fader-dock ${kind}${muted ? ' muted' : ''}`;

    const titleEl = document.createElement('div');
    titleEl.className = 'fader-title';
    titleEl.textContent = title;
    if (accentColor && !muted) {
      titleEl.style.color = accentColor;
    }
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
    if (accentColor && !muted) {
      fill.style.background = accentColor;
    }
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

  // ── Icon Mapper (Hybrid Option 2: Brand Logos + Clean Studio Vectors + Base64 + Emoji) ──
  const SVG_ICONS = {
    // Brand Logos (filled paths)
    spotify: '<path fill="currentColor" stroke="none" d="M12 2C6.477 2 2 6.477 2 12s4.477 10 10 10 10-4.477 10-10S17.523 2 12 2zm4.586 14.424c-.179.294-.564.386-.858.207-2.348-1.434-5.303-1.758-8.781-.963-.335.076-.669-.134-.745-.468-.077-.335.132-.669.467-.745 3.807-.87 7.074-.496 9.71 1.115.294.179.386.561.207.854zm1.224-2.724c-.226.367-.707.483-1.074.257-2.688-1.652-6.786-2.131-9.97-1.164-.413.125-.849-.108-.974-.52-.125-.413.108-.848.52-.973 3.637-1.104 8.152-.571 11.241 1.327.367.225.482.706.257 1.073zm.105-2.835C14.692 8.951 9.375 8.775 6.297 9.709c-.494.15-1.016-.129-1.166-.623-.15-.494.129-1.016.623-1.166 3.533-1.072 9.406-.865 13.116 1.337.444.264.59.838.326 1.282-.264.444-.838.59-1.281.326z"/>',
    obs: '<path fill="currentColor" stroke="none" d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 2.2c1.78 0 3.37.85 4.38 2.18-1.18-.5-2.58-.48-3.76.24-1.52.92-2.2 2.71-1.76 4.34-.84-.46-1.71-.51-2.48-.16-.24-.87-.23-1.84.1-2.78.64-1.84 1.97-3.47 3.52-3.82zm-5.85 12.35c-1.05-1.4-1.43-3.21-.91-5.01.21 1.28.96 2.44 2.18 3.12 1.54.86 3.42.54 4.6-.68.02.96.42 1.74 1.1 2.24-.66.64-1.52 1.12-2.5 1.34-1.84.42-3.57-.01-4.47-1.01zm12.6-1.13c-.87 1.6-2.5 2.76-4.4 3.13 1.05-.77 1.7-2 1.67-3.4-.02-1.77-1.24-3.25-2.88-3.69.82-.48 1.3-1.24 1.38-2.08.88.26 1.7.78 2.36 1.52 1.3 1.45 2.17 3.18 1.87 4.52z"/>',
    tiktok: '<path fill="currentColor" stroke="none" d="M19.59 6.69A4.83 4.83 0 0 1 15.82 4.8 4.85 4.85 0 0 1 15 2h-3.45v13.67a2.89 2.89 0 0 1-2.88 2.88 2.89 2.89 0 0 1-2.88-2.88 2.89 2.89 0 0 1 2.88-2.88c.32 0 .63.05.92.15V9.42a6.35 6.35 0 0 0-.92-.07 6.33 6.33 0 0 0-6.33 6.32A6.33 6.33 0 0 0 8.67 22 6.33 6.33 0 0 0 15 15.67V8.73a8.18 8.18 0 0 0 4.77 1.52V6.8c-.06-.03-.12-.07-.18-.11z"/>',
    voicemeeter: '<path fill="currentColor" stroke="none" d="M4 3a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V5a2 2 0 0 0-2-2H4zm3 3a1 1 0 0 1 1 1v3h1.2a.8.8 0 0 1 .8.8v1.4a.8.8 0 0 1-.8.8H8v4a1 1 0 1 1-2 0v-4H4.8a.8.8 0 0 1-.8-.8v-1.4a.8.8 0 0 1 .8-.8H6V7a1 1 0 0 1 1-1zm5 0a1 1 0 0 1 1 1v6h1.2a.8.8 0 0 1 .8.8v1.4a.8.8 0 0 1-.8.8H13v1a1 1 0 1 1-2 0v-1H9.8a.8.8 0 0 1-.8-.8v-1.4a.8.8 0 0 1 .8-.8H11V7a1 1 0 0 1 1-1zm5 0a1 1 0 0 1 1 1v1h1.2a.8.8 0 0 1 .8.8v1.4a.8.8 0 0 1-.8.8H18v6a1 1 0 1 1-2 0v-6h-1.2a.8.8 0 0 1-.8-.8V8.8a.8.8 0 0 1 .8-.8H16V7a1 1 0 0 1 1-1z"/>',
    youtube: '<path fill="currentColor" stroke="none" d="M21.58 7.19c-.23-.86-.91-1.54-1.77-1.77C18.25 5 12 5 12 5s-6.25 0-7.81.42c-.86.23-1.54.91-1.77 1.77C2 8.75 2 12 2 12s0 3.25.42 4.81c.23.86.91 1.54 1.77 1.77C5.75 19 12 19 12 19s6.25 0 7.81-.42c.86-.23 1.54-.91 1.77-1.77C22 15.25 22 12 22 12s0-3.25-.42-4.81zM10 15V9l5.2 3L10 15z"/>',
    twitch: '<path fill="currentColor" stroke="none" d="M4.265 3L3 6.236v13h4.636v2.537h2.537l2.536-2.537h3.809l5.073-5.072V3H4.265zm15.417 10.21l-2.855 2.854h-4.754l-2.537 2.536v-2.536H5.727V4.909h13.955v8.301zm-4.755-5.446h1.909v5.391h-1.909V7.764zm-5.072 0h1.909v5.391H9.855V7.764z"/>',
    whatsapp: '<path fill="currentColor" stroke="none" d="M12.04 2c-5.46 0-9.91 4.45-9.91 9.91 0 1.75.46 3.45 1.32 4.95L2.05 22l5.25-1.38c1.45.79 3.08 1.21 4.74 1.21 5.46 0 9.91-4.45 9.91-9.91 0-2.65-1.03-5.14-2.9-7.01A9.82 9.82 0 0 0 12.04 2zm.01 18.16c-1.48 0-2.94-.4-4.21-1.16l-.3-.18-3.12.82.83-3.04-.2-.31a8.25 8.25 0 0 1-1.26-4.38c0-4.54 3.7-8.24 8.26-8.24 2.2 0 4.27.86 5.82 2.42a8.21 8.21 0 0 1 2.41 5.83c0 4.54-3.7 8.24-8.23 8.24zm4.51-6.17c-.25-.12-1.46-.72-1.69-.8-.23-.08-.39-.13-.56.12-.16.25-.64.81-.79.97-.14.17-.29.19-.54.06-.25-.12-1.04-.38-1.98-1.22-.73-.65-1.23-1.46-1.37-1.71-.15-.25-.02-.38.11-.51.11-.11.25-.29.37-.43.12-.15.17-.25.25-.42.08-.16.04-.31-.02-.43-.06-.13-.56-1.34-.77-1.84-.2-.48-.4-.42-.55-.43h-.47c-.17 0-.44.06-.66.31-.23.25-.87.85-.87 2.07s.89 2.4 1.01 2.56c.13.17 1.75 2.67 4.24 3.75.59.26 1.05.41 1.41.52.6.19 1.14.16 1.57.1.48-.07 1.47-.6 1.68-1.18.21-.58.21-1.08.14-1.19-.06-.1-.26-.17-.51-.29z"/>',
    google: '<path fill="currentColor" stroke="none" d="M12.24 10.285V14.4h5.806c-.255 1.365-1.035 2.52-2.205 3.295l3.565 2.765c2.08-1.915 3.275-4.735 3.275-8.085 0-.775-.07-1.52-.2-2.235l-10.241.145zM12.24 22c2.94 0 5.405-.975 7.166-2.54l-3.565-2.765c-.975.655-2.19 1.045-3.601 1.045-2.785 0-5.145-1.88-5.99-4.41l-3.68 2.855C4.325 19.67 7.99 22 12.24 22zM6.25 13.33a6.56 6.56 0 0 1 0-4.1l-3.68-2.855A10.97 10.97 0 0 0 1.4 11.28c0 1.755.425 3.42 1.17 4.905L6.25 13.33zM12.24 4.82c1.6 0 3.035.55 4.165 1.63l3.085-3.085C17.64 1.64 15.175.56 12.24.56 7.99.56 4.325 2.89 2.57 6.375L6.25 9.23c.845-2.53 3.205-4.41 5.99-4.41z"/>',
    chatgpt: '<path fill="currentColor" stroke="none" d="M20.66 9.85a5.12 5.12 0 0 0-.44-4.2 5.17 5.17 0 0 0-5.56-2.48 5.17 5.17 0 0 0-3.89-1.73 5.17 5.17 0 0 0-4.94 3.57 5.14 5.14 0 0 0-3.44 2.49 5.17 5.17 0 0 0 .64 6.06 5.12 5.12 0 0 0 .44 4.2 5.17 5.17 0 0 0 5.56 2.48 5.17 5.17 0 0 0 3.89 1.73 5.17 5.17 0 0 0 4.94-3.57 5.14 5.14 0 0 0 3.44-2.49 5.17 5.17 0 0 0-.64-6.06zM12.92 20.61a3.82 3.82 0 0 1-2.46-.89l.12-.07 4.08-2.35a.66.66 0 0 0 .34-.58v-5.75l1.72.99a.06.06 0 0 1 .03.05v4.76a3.84 3.84 0 0 1-3.83 3.84zm-8.26-3.53a3.81 3.81 0 0 1-.46-2.57l.12.07 4.08 2.35a.67.67 0 0 0 .67 0l4.98-2.87v1.99a.06.06 0 0 1-.03.05L9.9 18.48a3.84 3.84 0 0 1-5.24-1.4zM3.59 8.17a3.81 3.81 0 0 1 1.99-1.68v4.85c0 .24.13.46.33.58l4.98 2.87-1.72 1a.06.06 0 0 1-.06 0L4.99 13.41a3.84 3.84 0 0 1-1.4-5.24zm14.16 3.3l-4.98-2.88 1.72-.99a.06.06 0 0 1 .06 0l4.12 2.38a3.84 3.84 0 0 1-.59 6.93v-4.86a.66.66 0 0 0-.33-.58zm1.72-2.59l-.12-.07-4.08-2.36a.67.67 0 0 0-.67 0L9.62 9.33V7.34a.06.06 0 0 1 .03-.05l4.12-2.38a3.84 3.84 0 0 1 5.7 3.97zm-10.78 3.54l-1.73-.99a.06.06 0 0 1-.03-.05V6.62a3.84 3.84 0 0 1 6.3-2.94l-.12.07-4.08 2.35a.66.66 0 0 0-.34.58v5.74zm.93-2.02l2.22-1.28 2.21 1.28v2.56l-2.21 1.28-2.22-1.28V10.4z"/>',
    discord: '<path fill="currentColor" stroke="none" d="M20.317 4.37a19.79 19.79 0 0 0-4.885-1.515.074.074 0 0 0-.079.037c-.211.375-.445.865-.608 1.25a18.27 18.27 0 0 0-5.487 0c-.164-.394-.406-.875-.618-1.25a.077.077 0 0 0-.079-.037A19.74 19.74 0 0 0 3.676 4.37a.07.07 0 0 0-.032.027C.533 9.046-.32 13.58.099 18.057a.082.082 0 0 0 .031.056 19.9 19.9 0 0 0 5.993 3.029.078.078 0 0 0 .084-.028c.262-.357.495-.734.695-1.131a.076.076 0 0 0-.042-.106 13.1 13.1 0 0 1-1.872-.892.077.077 0 0 1-.008-.128c.126-.094.252-.192.372-.291a.074.074 0 0 1 .077-.01c3.928 1.793 8.181 1.793 12.063 0a.074.074 0 0 1 .078.009c.12.099.246.198.373.292a.077.077 0 0 1-.007.128 12.3 12.3 0 0 1-1.873.891.077.077 0 0 0-.041.107c.204.396.437.773.694 1.13a.076.076 0 0 0 .084.029 19.84 19.84 0 0 0 6.002-3.029.077.077 0 0 0 .031-.055c.5-5.177-.838-9.674-2.484-13.66a.06.06 0 0 0-.032-.028zM8.02 15.331c-1.182 0-2.157-1.085-2.157-2.419s.956-2.419 2.157-2.419c1.21 0 2.176 1.095 2.157 2.419 0 1.334-.956 2.419-2.157 2.419zm7.975 0c-1.182 0-2.157-1.085-2.157-2.419s.956-2.419 2.157-2.419c1.21 0 2.176 1.095 2.157 2.419 0 1.334-.947 2.419-2.157 2.419z"/>',
    // Extended Web Brand Logos (50)
    kick: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M3 3 L9.5 3 L9.5 7.5 L12.5 7.5 L12.5 5.2 L15 5.2 L15 3 L21 3 L21 9.5 L18.5 9.5 L18.5 11 L16 11 L16 13 L18.5 13 L18.5 14.5 L21 14.5 L21 21 L15 21 L15 18.8 L12.5 18.8 L12.5 16.5 L9.5 16.5 L9.5 21 L3 21 Z"/>',
    netflix: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M5 2 L9.5 2 L14.5 15.2 L14.5 2 L19 2 L19 22 L14.5 22 L9.5 8.8 L9.5 22 L5 22 Z"/>',
    primevideo: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M9 4 L17 9 L9 14 Z M3.2 16.4 C7.8 19.6 15.6 19.6 20.2 16.2 L18.6 14.7 L21.8 15.1 L20.8 18.2 L19.8 17.3 C15.2 21.1 7.6 21.3 2.4 17.6 Z"/>',
    disneyplus: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M4 5 L10.2 5 C15 5 18.2 8 18.2 12.2 C18.2 16.4 15 19.4 10.2 19.4 L4 19.4 Z M7.4 8.2 L7.4 16.2 L10.2 16.2 C13 16.2 14.8 14.6 14.8 12.2 C14.8 9.8 13 8.2 10.2 8.2 Z M18.5 2.5 L20.5 2.5 L20.5 5 L23 5 L23 7 L20.5 7 L20.5 9.5 L18.5 9.5 L18.5 7 L16 7 L16 5 L18.5 5 Z"/>',
    ytmusic: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M12 2 C6.48 2 2 6.48 2 12 C2 17.52 6.48 22 12 22 C17.52 22 22 17.52 22 12 C22 6.48 17.52 2 12 2 Z M12 18.5 C8.41 18.5 5.5 15.59 5.5 12 C5.5 8.41 8.41 5.5 12 5.5 C15.59 5.5 18.5 8.41 18.5 12 C18.5 15.59 15.59 18.5 12 18.5 Z M12 7 C9.24 7 7 9.24 7 12 C7 14.76 9.24 17 12 17 C14.76 17 17 14.76 17 12 C17 9.24 14.76 7 12 7 Z M10.2 14.8 L10.2 9.2 L15.2 12 Z"/>',
    instagram: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M7.8 2 L16.2 2 C19.4 2 22 4.6 22 7.8 L22 16.2 C22 19.4 19.4 22 16.2 22 L7.8 22 C4.6 22 2 19.4 2 16.2 L2 7.8 C2 4.6 4.6 2 7.8 2 Z M7.8 4.2 C5.81 4.2 4.2 5.81 4.2 7.8 L4.2 16.2 C4.2 18.19 5.81 19.8 7.8 19.8 L16.2 19.8 C18.19 19.8 19.8 18.19 19.8 16.2 L19.8 7.8 C19.8 5.81 18.19 4.2 16.2 4.2 Z M12 7 C14.76 7 17 9.24 17 12 C17 14.76 14.76 17 12 17 C9.24 17 7 14.76 7 12 C7 9.24 9.24 7 12 7 Z M12 9.2 C10.45 9.2 9.2 10.45 9.2 12 C9.2 13.55 10.45 14.8 12 14.8 C13.55 14.8 14.8 13.55 14.8 12 C14.8 10.45 13.55 9.2 12 9.2 Z M17.5 5.2 C18.22 5.2 18.8 5.78 18.8 6.5 C18.8 7.22 18.22 7.8 17.5 7.8 C16.78 7.8 16.2 7.22 16.2 6.5 C16.2 5.78 16.78 5.2 17.5 5.2 Z"/>',
    facebook: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M22 12.06 C22 6.5 17.52 2 12 2 C6.48 2 2 6.5 2 12.06 C2 17.08 5.66 21.25 10.44 22 L10.44 14.97 L7.9 14.97 L7.9 12.06 L10.44 12.06 L10.44 9.84 C10.44 7.32 11.93 5.93 14.22 5.93 C15.31 5.93 16.45 6.13 16.45 6.13 L16.45 8.61 L15.19 8.61 C13.95 8.61 13.56 9.38 13.56 10.18 L13.56 12.06 L16.34 12.06 L15.89 14.97 L13.56 14.97 L13.56 22 C18.34 21.25 22 17.08 22 12.06 Z"/>',
    x_twitter: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M18.244 2.25 L21.552 2.25 L14.325 10.51 L22.827 21.75 L16.17 21.75 L10.956 14.933 L4.99 21.75 L1.68 21.75 L9.41 12.915 L1.254 2.25 L8.08 2.25 L12.793 8.481 Z M17.083 19.77 L18.916 19.77 L7.084 4.126 L5.117 4.126 Z"/>',
    twitter: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M18.244 2.25 L21.552 2.25 L14.325 10.51 L22.827 21.75 L16.17 21.75 L10.956 14.933 L4.99 21.75 L1.68 21.75 L9.41 12.915 L1.254 2.25 L8.08 2.25 L12.793 8.481 Z M17.083 19.77 L18.916 19.77 L7.084 4.126 L5.117 4.126 Z"/>',
    reddit: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M12 2 C6.48 2 2 6.48 2 12 C2 17.52 6.48 22 12 22 C17.52 22 22 17.52 22 12 C22 6.48 17.52 2 12 2 Z M17.8 13.2 C17.85 13.45 17.88 13.72 17.88 14 C17.88 16.76 15.25 19 12 19 C8.75 19 6.12 16.76 6.12 14 C6.12 13.72 6.15 13.45 6.2 13.2 C5.48 12.88 5 12.16 5 11.33 C5 10.22 5.9 9.33 7 9.33 C7.55 9.33 8.05 9.55 8.41 9.91 C9.42 9.26 10.67 8.88 12 8.84 L12.78 5.2 L15.55 5.8 C15.72 5.22 16.26 4.8 16.9 4.8 C17.67 4.8 18.3 5.43 18.3 6.2 C18.3 6.97 17.67 7.6 16.9 7.6 C16.16 7.6 15.56 7.03 15.51 6.3 L13.45 5.85 L12.84 8.85 C14.13 8.91 15.34 9.29 16.32 9.92 C16.68 9.56 17.18 9.33 17.73 9.33 C18.83 9.33 19.73 10.22 19.73 11.33 C19.73 12.16 19.25 12.88 18.53 13.2 Z M9.6 12.4 C8.94 12.4 8.4 12.94 8.4 13.6 C8.4 14.26 8.94 14.8 9.6 14.8 C10.26 14.8 10.8 14.26 10.8 13.6 C10.8 12.94 10.26 12.4 9.6 12.4 Z M14.4 12.4 C13.74 12.4 13.2 12.94 13.2 13.6 C13.2 14.26 13.74 14.8 14.4 14.8 C15.06 14.8 15.6 14.26 15.6 13.6 C15.6 12.94 15.06 12.4 14.4 12.4 Z M9.2 15.9 C10.05 16.75 11.15 17.05 12 17.05 C12.85 17.05 13.95 16.75 14.8 15.9 L14.08 15.18 C13.48 15.78 12.68 16.05 12 16.05 C11.32 16.05 10.52 15.78 9.92 15.18 Z"/>',
    telegram: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M21.4 3.4 C21.9 3.2 22.4 3.6 22.3 4.2 L19.1 19.3 C18.9 20.2 18.1 20.6 17.3 20.1 L12.4 16.5 L9.8 19 C9.5 19.3 9.1 19.4 8.8 19.4 L9.2 14.4 L18.3 6.2 C18.7 5.8 18.2 5.6 17.7 5.9 L6.5 13 L1.7 11.5 C0.8 11.2 0.8 10.4 1.8 10 Z"/>',
    linkedin: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M19 3 L5 3 C3.9 3 3 3.9 3 5 L3 19 C3 20.1 3.9 21 5 21 L19 21 C20.1 21 21 20.1 21 19 L21 5 C21 3.9 20.1 3 19 3 Z M8.3 18 L5.8 18 L5.8 10.2 L8.3 10.2 Z M7.05 9.1 C6.22 9.1 5.6 8.48 5.6 7.7 C5.6 6.92 6.22 6.3 7.05 6.3 C7.88 6.3 8.5 6.92 8.5 7.7 C8.5 8.48 7.88 9.1 7.05 9.1 Z M18.2 18 L15.7 18 L15.7 14 C15.7 12.95 15.32 12.25 14.38 12.25 C13.66 12.25 13.22 12.74 13.04 13.2 C12.96 13.38 12.95 13.62 12.95 13.86 L12.95 18 L10.45 18 L10.45 10.2 L12.95 10.2 L12.95 11.3 C13.3 10.75 13.98 9.98 15.4 9.98 C17.16 9.98 18.2 11.12 18.2 13.55 Z"/>',
    pinterest: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M12 2 C6.48 2 2 6.48 2 12 C2 16.24 4.64 19.86 8.36 21.32 C8.28 20.53 8.2 19.31 8.4 18.44 C8.58 17.66 9.54 13.56 9.54 13.56 C9.54 13.56 9.25 12.97 9.25 12.11 C9.25 10.75 10.04 9.74 11.02 9.74 C11.86 9.74 12.26 10.37 12.26 11.12 C12.26 11.96 11.72 13.22 11.45 14.39 C11.22 15.37 11.94 16.17 12.91 16.17 C14.66 16.17 16 14.32 16 11.66 C16 9.3 14.31 7.65 11.89 7.65 C9.09 7.65 7.45 9.75 7.45 11.92 C7.45 12.76 7.77 13.67 8.18 14.16 C8.26 14.26 8.27 14.35 8.25 14.45 C8.18 14.76 8.01 15.43 7.98 15.57 C7.94 15.75 7.83 15.79 7.64 15.7 C6.39 15.12 5.61 13.3 5.61 11.84 C5.61 8.69 7.9 5.8 12.21 5.8 C15.67 5.8 18.37 8.27 18.37 11.57 C18.37 15.01 16.2 17.78 13.19 17.78 C12.18 17.78 11.23 17.25 10.9 16.63 L10.28 19.01 C10.05 19.88 9.45 20.97 9.04 21.63 C9.97 21.92 10.97 22 12 22 C17.52 22 22 17.52 22 12 C22 6.48 17.52 2 12 2 Z"/>',
    gemini: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M12 2 C12.6 7.5 16.5 11.4 22 12 C16.5 12.6 12.6 16.5 12 22 C11.4 16.5 7.5 12.6 2 12 C7.5 11.4 11.4 7.5 12 2 Z"/>',
    claude: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M11 2 L13 2 L12.6 9.2 L17.9 4.5 L19.3 5.9 L14 10.8 L22 11 L22 13 L14 13.2 L19.3 18.1 L17.9 19.5 L12.6 14.8 L13 22 L11 22 L11.4 14.8 L6.1 19.5 L4.7 18.1 L10 13.2 L2 13 L2 11 L10 10.8 L4.7 5.9 L6.1 4.5 L11.4 9.2 Z"/>',
    perplexity: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M11.1 2 L12.9 2 L12.9 7.8 L18.2 3.4 L19.4 4.8 L14.5 9 L20.5 9 L20.5 15 L14.5 15 L19.4 19.2 L18.2 20.6 L12.9 16.2 L12.9 22 L11.1 22 L11.1 16.2 L5.8 20.6 L4.6 19.2 L9.5 15 L3.5 15 L3.5 9 L9.5 9 L4.6 4.8 L5.8 3.4 L11.1 7.8 Z M5.4 10.8 L5.4 13.2 L11.1 13.2 L11.1 10.8 Z M12.9 10.8 L12.9 13.2 L18.6 13.2 L18.6 10.8 Z"/>',
    deepseek: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M21.5 13.5 C21.5 17.5 17.8 20 12.2 20 C6.4 20 2.5 16.8 2.5 12.5 C2.5 9.2 4.8 6.4 8.2 5.4 C9.5 5 11.2 5 12.6 5.6 C14.6 6.5 16.1 8.4 16.9 10.4 C18.1 9.5 19.4 7.8 19.8 6.2 C20.8 7.6 21 9.6 20.1 11.2 C21.1 11.6 21.5 12.4 21.5 13.5 Z M7.8 11.2 C7.1 11.2 6.5 11.8 6.5 12.5 C6.5 13.2 7.1 13.8 7.8 13.8 C8.5 13.8 9.1 13.2 9.1 12.5 C9.1 11.8 8.5 11.2 7.8 11.2 Z"/>',
    copilot: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M9 4 C5.6 4 3 6.8 3 10.5 C3 14.5 5.4 18 9 18 L11 18 C11.8 18 12.4 17.4 12.5 16.6 L13.4 9.5 C13.6 7.5 12.2 4 9 4 Z M15 6 L13 6 C12.2 6 11.6 6.6 11.5 7.4 L10.6 14.5 C10.4 16.5 11.8 20 15 20 C18.4 20 21 17.2 21 13.5 C21 9.5 18.6 6 15 6 Z"/>',
    gmail: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M20 4 L4 4 C2.9 4 2 4.9 2 6 L2 18 C2 19.1 2.9 20 4 20 L20 20 C21.1 20 22 19.1 22 18 L22 6 C22 4.9 21.1 4 20 4 Z M20 18 L17.6 18 L17.6 10.6 L12 14.8 L6.4 10.6 L6.4 18 L4 18 L4 7.2 L12 12.8 L20 7.2 Z"/>',
    outlook: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M11 5 L20 5 C21.1 5 22 5.9 22 7 L22 17 C22 18.1 21.1 19 20 19 L11 19 L11 17 L20 17 L20 9.2 L15.5 12.6 L11 9.2 Z M3.5 6 L11.5 6 C12.3 6 13 6.7 13 7.5 L13 16.5 C13 17.3 12.3 18 11.5 18 L3.5 18 C2.7 18 2 17.3 2 16.5 L2 7.5 C2 6.7 2.7 6 3.5 6 Z M7.5 8.8 C5.8 8.8 4.6 10.2 4.6 12 C4.6 13.8 5.8 15.2 7.5 15.2 C9.2 15.2 10.4 13.8 10.4 12 C10.4 10.2 9.2 8.8 7.5 8.8 Z M7.5 10.5 C8.3 10.5 8.8 11.1 8.8 12 C8.8 12.9 8.3 13.5 7.5 13.5 C6.7 13.5 6.2 12.9 6.2 12 C6.2 11.1 6.7 10.5 7.5 10.5 Z"/>',
    gdrive: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M8.6 3.5 L15.4 3.5 L21.5 14.2 L18.1 20.1 L12 9.5 Z M2.5 14.2 L8.1 4.5 L11.5 10.4 L5.9 20.1 Z M7.2 20.5 L10.6 14.6 L21.5 14.6 L18.1 20.5 Z"/>',
    gcalendar: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M19 4 L18 4 L18 2 L16 2 L16 4 L8 4 L8 2 L6 2 L6 4 L5 4 C3.9 4 3 4.9 3 6 L3 20 C3 21.1 3.9 22 5 22 L19 22 C20.1 22 21 21.1 21 20 L21 6 C21 4.9 20.1 4 19 4 Z M19 20 L5 20 L5 9 L19 9 Z M7 11 L11 11 L11 15 L7 15 Z M13 11 L17 11 L17 15 L13 15 Z"/>',
    notion: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M4 4 C4 2.9 4.9 2 6 2 L18 2 C19.1 2 20 2.9 20 4 L20 20 C20 21.1 19.1 22 18 22 L6 22 C4.9 22 4 21.1 4 20 Z M6.2 4.2 L6.2 19.8 L17.8 19.8 L17.8 4.2 Z M8.2 7 L10.6 7 L14.1 13.4 L14.1 7 L16 7 L16 17 L13.8 17 L10.1 10.3 L10.1 17 L8.2 17 Z"/>',
    canva: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M12 2 C6.48 2 2 6.48 2 12 C2 17.52 6.48 22 12 22 C17.52 22 22 17.52 22 12 C22 6.48 17.52 2 12 2 Z M16.1 15.8 C15 17.1 13.4 17.8 11.6 17.8 C8.3 17.8 6.1 15.4 6.1 12 C6.1 8.6 8.3 6.2 11.6 6.2 C13.5 6.2 15.1 7 16.1 8.4 L14.2 9.7 C13.6 8.8 12.7 8.4 11.6 8.4 C9.6 8.4 8.5 9.9 8.5 12 C8.5 14.1 9.6 15.6 11.6 15.6 C12.8 15.6 13.7 15.1 14.3 14.2 Z"/>',
    figma: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M9.5 2 C7.84 2 6.5 3.34 6.5 5 C6.5 6.66 7.84 8 9.5 8 L12 8 L12 2 Z M12 2 L12 8 L14.5 8 C16.16 8 17.5 6.66 17.5 5 C17.5 3.34 16.16 2 14.5 2 Z M9.5 8.5 C7.84 8.5 6.5 9.84 6.5 11.5 C6.5 13.16 7.84 14.5 9.5 14.5 L12 14.5 L12 8.5 Z M14.75 8.5 C13.1 8.5 11.75 9.84 11.75 11.5 C11.75 13.16 13.1 14.5 14.75 14.5 C16.4 14.5 17.75 13.16 17.75 11.5 C17.75 9.84 16.4 8.5 14.75 8.5 Z M9.5 15 C7.84 15 6.5 16.34 6.5 18 C6.5 19.66 7.84 21 9.5 21 C11.16 21 12.5 19.66 12.5 18 L12.5 15 Z"/>',
    github: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M12 2 C6.48 2 2 6.58 2 12.24 C2 16.77 4.87 20.61 8.84 21.97 C9.34 22.06 9.52 21.75 9.52 21.48 C9.52 21.24 9.51 20.43 9.51 19.57 C6.73 20.19 6.14 18.2 6.14 18.2 C5.68 17.02 5.03 16.71 5.03 16.71 C4.12 16.07 5.1 16.09 5.1 16.09 C6.1 16.16 6.63 17.15 6.63 17.15 C7.52 18.71 8.97 18.26 9.54 18 C9.63 17.34 9.89 16.89 10.18 16.63 C7.96 16.37 5.62 15.49 5.62 11.56 C5.62 10.44 6.01 9.53 6.65 8.81 C6.55 8.55 6.2 7.51 6.75 6.1 C6.75 6.1 7.59 5.82 9.5 7.15 C10.3 6.92 11.15 6.81 12 6.81 C12.85 6.81 13.7 6.92 14.5 7.15 C16.41 5.82 17.25 6.1 17.25 6.1 C17.8 7.51 17.45 8.55 17.35 8.81 C17.99 9.53 18.38 10.44 18.38 11.56 C18.38 15.5 16.04 16.37 13.81 16.62 C14.17 16.94 14.49 17.56 14.49 18.51 C14.49 19.88 14.48 21.1 14.48 21.48 C14.48 21.75 14.66 22.07 15.17 21.97 C19.14 20.61 22 16.77 22 12.24 C22 6.58 17.52 2 12 2 Z"/>',
    bing: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M5.5 2 L9.5 3.4 L9.5 16.2 L15 13 L12.4 11.8 L10.8 7.8 L19.2 10.8 L19.2 15.1 L9.5 21 L5.5 18.7 Z"/>',
    duckduckgo: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M12 2 C6.48 2 2 6.48 2 12 C2 17.52 6.48 22 12 22 C17.52 22 22 17.52 22 12 C22 6.48 17.52 2 12 2 Z M14.8 18.2 C10.4 18.2 7.2 16.3 7.2 13.5 C7.2 11.7 8.4 10.5 9.3 9.7 C9 8.7 9 7.6 9.6 6.6 C10.5 5.2 12.4 4.8 13.9 5.5 C15.1 6.1 15.7 7.3 15.5 8.5 L18.3 9.1 C18.7 9.2 18.9 9.7 18.6 10.1 C18.1 10.8 16.9 11.1 15.5 11.1 C15.9 12.2 16.5 13.7 16.5 15.2 C16.5 16.7 15.9 17.7 14.8 18.2 Z M12.7 7.6 C12.1 7.6 11.7 8 11.7 8.6 C11.7 9.2 12.1 9.6 12.7 9.6 C13.3 9.6 13.7 9.2 13.7 8.6 C13.7 8 13.3 7.6 12.7 7.6 Z"/>',
    brave: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M12 2 L19.5 5.2 L20.5 10.5 L18.2 17.5 L12 22 L5.8 17.5 L3.5 10.5 L4.5 5.2 Z M8.2 9.4 L10.8 10.5 L10 12.5 L8.2 11.4 Z M15.8 9.4 L15.8 11.4 L14 12.5 L13.2 10.5 Z M9.6 14.8 L12 17.2 L14.4 14.8 L12 13.5 Z"/>',
    yahoo: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M3 5 L6.8 5 L9.6 11.2 L12.4 5 L16 5 L11.4 14.5 L11.4 20 L7.8 20 L7.8 14.5 Z M17.5 4 L21 4.6 L19.2 14.8 L16.2 14.3 Z M16.9 16.4 C18 16.4 18.9 17.3 18.9 18.4 C18.9 19.5 18 20.4 16.9 20.4 C15.8 20.4 14.9 19.5 14.9 18.4 C14.9 17.3 15.8 16.4 16.9 16.4 Z"/>',
    wikipedia: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M2 5.5 L5.2 5.5 L8.1 14.6 L10.7 7.2 L13.3 7.2 L15.9 14.6 L18.8 5.5 L22 5.5 L17.4 19 L14.6 19 L12 11.6 L9.4 19 L6.6 19 Z"/>',
    translate: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M12.87 15.07 L10.33 12.56 L10.36 12.53 C12.1 10.59 13.34 8.36 14.07 6 L17 6 L17 4 L10 4 L10 2 L8 2 L8 4 L1 4 L1 5.99 L12.17 5.99 C11.5 7.92 10.44 9.75 9 11.35 C8.07 10.32 7.3 9.19 6.69 8 L4.69 8 C5.42 9.63 6.42 11.17 7.67 12.56 L2.58 17.58 L4 19 L9 14 L12.11 17.11 Z M18.5 10 L16.5 10 L12 22 L14 22 L15.12 19 L19.87 19 L21 22 L23 22 Z M15.88 17 L17.5 12.67 L19.12 17 Z"/>',
    deepl: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M12 2 L20.5 6.8 L20.5 17.2 L12 22 L3.5 17.2 L3.5 6.8 Z M12 4.6 L5.8 8.1 L5.8 15.9 L12 19.4 L18.2 15.9 L18.2 8.1 Z M9.5 8.8 C10.6 8.8 11.5 9.7 11.5 10.8 C11.5 11.1 11.4 11.4 11.3 11.6 L13.8 13 C14.1 12.8 14.5 12.6 14.9 12.6 C16 12.6 16.9 13.5 16.9 14.6 C16.9 15.7 16 16.6 14.9 16.6 C13.8 16.6 12.9 15.7 12.9 14.6 C12.9 14.3 13 14.1 13.1 13.8 L10.6 12.4 C10.3 12.7 9.9 12.8 9.5 12.8 C8.4 12.8 7.5 11.9 7.5 10.8 C7.5 9.7 8.4 8.8 9.5 8.8 Z"/>',
    gmaps: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M12 2 C8.13 2 5 5.13 5 9 C5 14.25 12 22 12 22 C12 22 19 14.25 19 9 C19 5.13 15.87 2 12 2 Z M12 11.8 C10.45 11.8 9.2 10.55 9.2 9 C9.2 7.45 10.45 6.2 12 6.2 C13.55 6.2 14.8 7.45 14.8 9 C14.8 10.55 13.55 11.8 12 11.8 Z"/>',
    speedtest: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M12 4 C6.48 4 2 8.48 2 14 C2 16.5 2.9 18.8 4.4 20.5 L6.2 18.7 C5.1 17.4 4.5 15.8 4.5 14 C4.5 9.86 7.86 6.5 12 6.5 C16.14 6.5 19.5 9.86 19.5 14 C19.5 15.8 18.9 17.4 17.8 18.7 L19.6 20.5 C21.1 18.8 22 16.5 22 14 C22 8.48 17.52 4 12 4 Z M15.8 9.2 L10.8 13.2 C10.3 13.6 10.2 14.4 10.7 15 C11.1 15.5 11.9 15.6 12.5 15.1 L17 10.4 Z"/>',
    steam: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M12 2 C6.7 2 2.36 6.12 2.02 11.34 L7.42 13.58 C7.92 13.24 8.53 13.05 9.18 13.05 L11.54 9.64 C11.54 7.5 13.28 5.76 15.42 5.76 C17.56 5.76 19.3 7.5 19.3 9.64 C19.3 11.78 17.56 13.52 15.42 13.52 L12.06 15.92 C12.06 17.57 10.72 18.92 9.07 18.92 C7.64 18.92 6.44 17.91 6.15 16.56 L2.48 15.04 C3.79 19.08 7.56 22 12 22 C17.52 22 22 17.52 22 12 C22 6.48 17.52 2 12 2 Z M15.42 7.35 C14.15 7.35 13.13 8.37 13.13 9.64 C13.13 10.91 14.15 11.93 15.42 11.93 C16.69 11.93 17.71 10.91 17.71 9.64 C17.71 8.37 16.69 7.35 15.42 7.35 Z M9.07 14.35 C8.22 14.35 7.53 15.04 7.53 15.89 C7.53 16.74 8.22 17.43 9.07 17.43 C9.92 17.43 10.61 16.74 10.61 15.89 C10.61 15.04 9.92 14.35 9.07 14.35 Z"/>',
    epicgames: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M4.5 2 L19.5 2 L19.5 17.2 L12 22 L4.5 17.2 Z M6.7 4.2 L6.7 16 L12 19.4 L17.3 16 L17.3 4.2 Z M8.8 6.4 L15.2 6.4 L15.2 8.4 L11 8.4 L11 10.3 L14.5 10.3 L14.5 12.2 L11 12.2 L11 14.1 L15.2 14.1 L15.2 16.1 L8.8 16.1 Z"/>',
    xbox: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M12 2 C9.6 2 7.4 2.85 5.68 4.26 C7.65 4.82 9.85 6.08 12 7.82 C14.15 6.08 16.35 4.82 18.32 4.26 C16.6 2.85 14.4 2 12 2 Z M4.25 5.72 C2.84 7.44 2 9.62 2 12 C2 14.66 3.04 17.08 4.74 18.87 C4.96 15.45 6.72 11.75 9.35 9.15 C7.52 7.4 5.74 6.26 4.25 5.72 Z M19.75 5.72 C18.26 6.26 16.48 7.4 14.65 9.15 C17.28 11.75 19.04 15.45 19.26 18.87 C20.96 17.08 22 14.66 22 12 C22 9.62 21.16 7.44 19.75 5.72 Z M12 10.95 C9.12 13.45 6.95 16.82 6.38 20.24 C7.98 21.35 9.91 22 12 22 C14.09 22 16.02 21.35 17.62 20.24 C17.05 16.82 14.88 13.45 12 10.95 Z"/>',
    playstation: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M7 3 L10.8 10 L3.2 10 Z M7 6.3 L5.6 8.6 L8.4 8.6 Z M17 3.2 C15.1 3.2 13.6 4.7 13.6 6.6 C13.6 8.5 15.1 10 17 10 C18.9 10 20.4 8.5 20.4 6.6 C20.4 4.7 18.9 3.2 17 3.2 Z M17 5 C17.9 5 18.6 5.7 18.6 6.6 C18.6 7.5 17.9 8.2 17 8.2 C16.1 8.2 15.4 7.5 15.4 6.6 C15.4 5.7 16.1 5 17 5 Z M3.6 13.6 L10.4 13.6 L10.4 20.4 L3.6 20.4 Z M5.3 15.3 L5.3 18.7 L8.7 18.7 L8.7 15.3 Z M14.8 13.6 L17 15.8 L19.2 13.6 L20.5 14.9 L18.3 17.1 L20.5 19.3 L19.2 20.6 L17 18.4 L14.8 20.6 L13.5 19.3 L15.7 17.1 L13.5 14.9 Z"/>',
    nintendo: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M7.5 3 C4.46 3 2 5.46 2 8.5 L2 15.5 C2 18.54 4.46 21 7.5 21 L10.8 21 L10.8 3 Z M6.4 7.2 C7.39 7.2 8.2 8.01 8.2 9 C8.2 9.99 7.39 10.8 6.4 10.8 C5.41 10.8 4.6 9.99 4.6 9 C4.6 8.01 5.41 7.2 6.4 7.2 Z M13.2 3 L13.2 21 L16.5 21 C19.54 21 22 18.54 22 15.5 L22 8.5 C22 5.46 19.54 3 16.5 3 Z M17.6 13.2 C18.59 13.2 19.4 14.01 19.4 15 C19.4 15.99 18.59 16.8 17.6 16.8 C16.61 16.8 15.8 15.99 15.8 15 C15.8 14.01 16.61 13.2 17.6 13.2 Z"/>',
    roblox: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M6.6 2.2 L21.8 6.4 L17.4 21.8 L2.2 17.6 Z M10.6 9.9 L9.8 13.2 L13.4 14.2 L14.2 10.9 Z"/>',
    gog: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M12 2 L21 7 L21 17 L12 22 L3 17 L3 7 Z M12 6.5 C8.96 6.5 6.5 8.96 6.5 12 C6.5 15.04 8.96 17.5 12 17.5 C15.04 17.5 17.5 15.04 17.5 12 L17.5 10.8 L12 10.8 L12 13 L15 13 C14.6 14.3 13.4 15.2 12 15.2 C10.2 15.2 8.8 13.8 8.8 12 C8.8 10.2 10.2 8.8 12 8.8 C13 8.8 13.8 9.2 14.4 9.8 L16.1 8.2 C15 7.1 13.6 6.5 12 6.5 Z"/>',
    geforcenow: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M18.5 19 L6.5 19 C3.96 19 2 16.95 2 14.4 C2 12.15 3.65 10.28 5.8 9.9 C6.55 6.82 9.32 4.5 12.6 4.5 C16.38 4.5 19.45 7.45 19.58 11.18 C21.05 11.72 22 13.1 22 14.7 C22 17.08 20.43 19 18.5 19 Z M10.3 9.8 L10.3 16.2 L15.6 13 Z"/>',
    amazon: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M10.4 4 L13.6 4 L17.4 14.2 L14.6 14.2 L13.8 11.9 L10.1 11.9 L9.3 14.2 L6.6 14.2 Z M12 6.8 L10.8 10.1 L13.2 10.1 Z M3.2 16.4 C7.8 19.6 15.4 19.6 20 16.2 L18.4 14.8 L21.7 15.1 L20.7 18.3 L19.7 17.4 C15.1 21.2 7.6 21.3 2.4 17.7 Z"/>',
    mercadolibre: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M7 7 L7 6 C7 3.24 9.24 1 12 1 C14.76 1 17 3.24 17 6 L17 7 L20 7 C20.83 7 21.5 7.67 21.5 8.5 L20.5 20.5 C20.43 21.34 19.73 22 18.88 22 L5.12 22 C4.27 22 3.57 21.34 3.5 20.5 L2.5 8.5 C2.5 7.67 3.17 7 4 7 Z M9 7 L15 7 L15 6 C15 4.34 13.66 3 12 3 C10.34 3 9 4.34 9 6 Z M12 10.5 L13.2 13.1 L16 13.5 L13.9 15.4 L14.4 18.2 L12 16.9 L9.6 18.2 L10.1 15.4 L8 13.5 L10.8 13.1 Z"/>',
    aliexpress: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M7 7 L7 6 C7 3.24 9.24 1 12 1 C14.76 1 17 3.24 17 6 L17 7 L20 7 C20.83 7 21.5 7.67 21.5 8.5 L20.5 20.5 C20.43 21.34 19.73 22 18.88 22 L5.12 22 C4.27 22 3.57 21.34 3.5 20.5 L2.5 8.5 C2.5 7.67 3.17 7 4 7 Z M9 7 L15 7 L15 6 C15 4.34 13.66 3 12 3 C10.34 3 9 4.34 9 6 Z M7.8 13.5 C8.8 15.4 10.3 16.3 12 16.3 C13.7 16.3 15.2 15.4 16.2 13.5 L17.6 14.3 C16.3 16.7 14.3 18 12 18 C9.7 18 7.7 16.7 6.4 14.3 Z"/>',
    temu: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M4 7 L20 7 C21.1 7 22 7.9 22 9 L22 19 C22 20.1 21.1 21 20 21 L4 21 C2.9 21 2 20.1 2 19 L2 9 C2 7.9 2.9 7 4 7 Z M6.5 4 L17.5 4 L19.5 7 L4.5 7 Z M8 11 L16 11 L16 13.2 L13.1 13.2 L13.1 18.5 L10.9 18.5 L10.9 13.2 L8 13.2 Z"/>',
    ebay: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M21.41 11.58 L12.41 2.58 C12.05 2.22 11.55 2 11 2 L4 2 C2.9 2 2 2.9 2 4 L2 11 C2 11.55 2.22 12.05 2.59 12.42 L11.59 21.42 C11.95 21.78 12.45 22 13 22 C13.55 22 14.05 21.78 14.41 21.41 L21.41 14.41 C21.78 14.05 22 13.55 22 13 C22 12.45 21.77 11.94 21.41 11.58 Z M6.5 8 C5.67 8 5 7.33 5 6.5 C5 5.67 5.67 5 6.5 5 C7.33 5 8 5.67 8 6.5 C8 7.33 7.33 8 6.5 8 Z"/>',
    shein: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M16.8 6.8 C15.8 5.6 14.2 5 12.2 5 C9.9 5 8.5 6.1 8.5 7.7 C8.5 9.2 9.7 9.9 12.5 10.6 C16.3 11.5 18.6 12.8 18.6 16 C18.6 19.3 15.8 21.5 11.8 21.5 C8.8 21.5 6.5 20.4 5 18.5 L7.2 16.3 C8.4 17.7 10 18.5 12 18.5 C14.2 18.5 15.5 17.5 15.5 16.1 C15.5 14.6 14.4 13.9 11.4 13.2 C7.8 12.3 5.5 11 5.5 7.8 C5.5 4.7 8.2 2.5 12.1 2.5 C14.9 2.5 17 3.4 18.6 5 Z"/>',
    walmart: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M10.8 2 L13.2 2 L13.2 8.2 L10.8 8.2 Z M10.8 15.8 L13.2 15.8 L13.2 22 L10.8 22 Z M4.1 5.9 L5.3 3.9 L10.6 7 L9.4 9 Z M14.6 15 L19.9 18.1 L18.7 20.1 L13.4 17 Z M18.7 3.9 L19.9 5.9 L14.6 9 L13.4 7 Z M9.4 15 L10.6 17 L5.3 20.1 L4.1 18.1 Z"/>',
    etsy: '<path fill="currentColor" fill-rule="evenodd" stroke="none" d="M5 3 L18.5 3 L18.5 7.2 L16.5 7.2 C16.2 5.7 15.4 5.2 13.6 5.2 L9.5 5.2 L9.5 10.8 L13.2 10.8 C14.4 10.8 14.9 10.3 15.2 9.1 L17 9.1 L17 14.7 L15.2 14.7 C14.9 13.5 14.4 13 13.2 13 L9.5 13 L9.5 18.8 L13.8 18.8 C15.7 18.8 16.6 18.2 17 16.4 L19 16.4 L18.8 21 L5 21 L5 19.3 L6.8 19.1 L6.8 4.9 L5 4.7 Z"/>',

    // Clean Studio Action Vectors
    home: '<path d="M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z"/>',
    play: '<polygon points="6 4 20 12 6 20 6 4"/>',
    pause: '<rect x="6" y="4" width="4" height="16" rx="1"/><rect x="14" y="4" width="4" height="16" rx="1"/>',
    play_pause: '<polygon points="4 5 13 12 4 19 4 5"/><line x1="16" y1="5" x2="16" y2="19"/><line x1="20" y1="5" x2="20" y2="19"/>',
    stop: '<rect x="5" y="5" width="14" height="14" rx="2"/>',
    stop_all: '<circle cx="12" cy="12" r="9"/><rect x="9" y="9" width="6" height="6" fill="currentColor" stroke="none"/>',
    next: '<polygon points="5 4 15 12 5 20 5 4"/><line x1="19" y1="5" x2="19" y2="19"/>',
    prev: '<polygon points="19 20 9 12 19 4 19 20"/><line x1="5" y1="19" x2="5" y2="5"/>',
    audio_pc: '<path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/>',
    sliders: '<line x1="4" y1="21" x2="4" y2="14"/><line x1="4" y1="10" x2="4" y2="3"/><line x1="12" y1="21" x2="12" y2="12"/><line x1="12" y1="8" x2="12" y2="3"/><line x1="20" y1="21" x2="20" y2="16"/><line x1="20" y1="12" x2="20" y2="3"/><line x1="1" y1="14" x2="7" y2="14"/><line x1="9" y1="8" x2="15" y2="8"/><line x1="17" y1="16" x2="23" y2="16"/>',
    mixer: '<rect x="4" y="9" width="3" height="11" rx="1"/><rect x="10.5" y="4" width="3" height="16" rx="1"/><rect x="17" y="12" width="3" height="8" rx="1"/>',
    cable: '<path d="M17 21v-2a1 1 0 0 1-1-1v-1a2 2 0 0 1 2-2h2a2 2 0 0 1 2 2v1a1 1 0 0 1-1 1"/><path d="M19 15V6.5a1 1 0 0 0-7 0v11a1 1 0 0 1-7 0V9"/><path d="M21 21v-2h-4"/><path d="M3 5h4V3"/><path d="M7 5a1 1 0 0 1 1 1v1a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V6a1 1 0 0 1 1-1V3"/>',
    headphones: '<path d="M3 18v-6a9 9 0 0 1 18 0v6"/><path d="M21 19a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3zM3 19a2 2 0 0 0 2 2h1a2 2 0 0 0 2-2v-3a2 2 0 0 0-2-2H3z"/>',
    soundboard: '<line x1="4" y1="10" x2="4" y2="14"/><line x1="8" y1="6" x2="8" y2="18"/><line x1="12" y1="3" x2="12" y2="21"/><line x1="16" y1="6" x2="16" y2="18"/><line x1="20" y1="10" x2="20" y2="14"/>',
    dice: '<rect x="3" y="3" width="18" height="18" rx="3"/><circle cx="8" cy="8" r="1.2" fill="currentColor"/><circle cx="16" cy="8" r="1.2" fill="currentColor"/><circle cx="12" cy="12" r="1.2" fill="currentColor"/><circle cx="8" cy="16" r="1.2" fill="currentColor"/><circle cx="16" cy="16" r="1.2" fill="currentColor"/>',
    cycle: '<polyline points="17 1 21 5 17 9"/><path d="M3 11V9a4 4 0 0 1 4-4h14"/><polyline points="7 23 3 19 7 15"/><path d="M21 13v2a4 4 0 0 1-4 4H3"/>',
    vol_up: '<polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M15.54 8.46a5 5 0 0 1 0 7.07"/><path d="M19.07 4.93a10 10 0 0 1 0 14.14"/>',
    vol_down: '<polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M15.54 8.46a5 5 0 0 1 0 7.07"/>',
    mute: '<polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><line x1="23" y1="9" x2="17" y2="15"/><line x1="17" y1="9" x2="23" y2="15"/>',
    mic: '<path d="M12 1a3 3 0 0 0-3 3v8a3 3 0 0 0 6 0V4a3 3 0 0 0-3-3z"/><path d="M19 10v2a7 7 0 0 1-14 0v-2"/><line x1="12" y1="19" x2="12" y2="23"/><line x1="8" y1="23" x2="16" y2="23"/>',
    mic_off: '<line x1="1" y1="1" x2="23" y2="23"/><path d="M9 9v3a3 3 0 0 0 5.12 2.12M15 9.34V4a3 3 0 0 0-5.94-.6"/><path d="M17 16.95A7 7 0 0 1 5 12v-2m14 0v2"/><line x1="12" y1="19" x2="12" y2="23"/><line x1="8" y1="23" x2="16" y2="23"/>',
    record: '<circle cx="12" cy="12" r="7" fill="currentColor"/>',
    layers: '<polygon points="12 2 2 7 12 12 22 7 12 2"/><polyline points="2 17 12 22 22 17"/><polyline points="2 12 12 17 22 12"/>',
    replay: '<polyline points="1 4 1 10 7 10"/><path d="M3.51 15a9 9 0 1 0 2.13-9.36L1 10"/>',
    camera: '<polygon points="23 7 16 12 23 17 23 7"/><rect x="1" y="5" width="15" height="14" rx="2"/>',
    star: '<polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2"/>',
    sparkles: '<path d="M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9L12 3z"/><path d="M19 16l.8 2.2L22 19l-2.2.8L19 22l-.8-2.2L16 19l2.2-.8L19 16z"/>',
    users: '<path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M23 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/>',
    gift: '<polyline points="20 12 20 22 4 22 4 12"/><rect x="2" y="7" width="20" height="5"/><line x1="12" y1="22" x2="12" y2="7"/><path d="M12 7H7.5a2.5 2.5 0 0 1 0-5C11 2 12 7 12 7z"/><path d="M12 7h4.5a2.5 2.5 0 0 0 0-5C13 2 12 7 12 7z"/>',
    chart: '<line x1="18" y1="20" x2="18" y2="10"/><line x1="12" y1="20" x2="12" y2="4"/><line x1="6" y1="20" x2="6" y2="14"/>',
    target: '<circle cx="12" cy="12" r="10"/><circle cx="12" cy="12" r="6"/><circle cx="12" cy="12" r="2"/>',
    eye: '<path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/>',
    computer: '<rect x="2" y="3" width="20" height="14" rx="2"/><line x1="8" y1="21" x2="16" y2="21"/><line x1="12" y1="17" x2="12" y2="21"/>',
    desktop: '<rect x="2" y="3" width="20" height="14" rx="2"/><line x1="8" y1="21" x2="16" y2="21"/><line x1="12" y1="17" x2="12" y2="21"/>',
    window: '<rect x="3" y="4" width="18" height="16" rx="2"/><line x1="3" y1="9" x2="21" y2="9"/>',
    win_min: '<line x1="5" y1="18" x2="19" y2="18"/>',
    win_max: '<rect x="4" y="4" width="16" height="16" rx="2"/><line x1="4" y1="9" x2="20" y2="9"/>',
    win_close: '<line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/>',
    keyboard: '<rect x="2" y="5" width="20" height="14" rx="2"/><path d="M6 9h.01M10 9h.01M14 9h.01M18 9h.01M6 13h.01M10 13h.01M14 13h.01M18 13h.01M8 16h8"/>',
    settings: '<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06A1.65 1.65 0 0 0 4.68 15a1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9"/>',
    power: '<path d="M18.36 6.64a9 9 0 1 1-12.73 0"/><line x1="12" y1="2" x2="12" y2="12"/>',
    sleep: '<path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/>',
    reboot: '<polyline points="23 4 23 10 17 10"/><path d="M20.49 15a9 9 0 1 1-2.12-9.36L23 10"/>',
    lock: '<rect x="3" y="11" width="18" height="11" rx="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/>',
    bolt: '<polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/>',
    macro: '<polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/>',
    apps: '<rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/>',
    folder: '<path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"/>',
    page: '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/>',
    launch: '<path d="M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6"/><polyline points="15 3 21 3 21 9"/><line x1="10" y1="14" x2="21" y2="3"/>',
    rocket: '<path d="M4.5 16.5c-1.5 1.26-2 5-2 5s3.74-.5 5-2c.71-.84.7-2.13-.09-2.91a2.18 2.18 0 0 0-2.91-.09z"/><path d="M12 15l-3-3a22 22 0 0 1 2-3.95A12.88 12.88 0 0 1 22 2c0 2.72-.78 7.5-6 11a22.35 22.35 0 0 1-4 2z"/>',
    web: '<circle cx="12" cy="12" r="10"/><line x1="2" y1="12" x2="22" y2="12"/><path d="M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z"/>',
    globe: '<circle cx="12" cy="12" r="10"/><line x1="2" y1="12" x2="22" y2="12"/><path d="M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z"/>',
    public: '<circle cx="12" cy="12" r="10"/><line x1="2" y1="12" x2="22" y2="12"/><path d="M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z"/>',
    terminal: '<polyline points="4 17 10 11 4 5"/><line x1="12" y1="19" x2="20" y2="19"/>',
    copy: '<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>',
    screenshot: '<path d="M6.13 1L6 16a2 2 0 0 0 2 2h15"/><path d="M1 6.13L16 6a2 2 0 0 1 2 2v15"/>',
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
    if (t === 'OPEN_URL') {
      // Sub-servicios de YouTube / Google primero antes de los catch-all
      if (v.includes('MUSIC.YOUTUBE')) return 'ytmusic';
      if (v.includes('GEMINI.GOOGLE')) return 'gemini';
      if (v.includes('MAIL.GOOGLE') || v.includes('GMAIL')) return 'gmail';
      if (v.includes('DRIVE.GOOGLE')) return 'gdrive';
      if (v.includes('CALENDAR.GOOGLE')) return 'gcalendar';
      if (v.includes('TRANSLATE.GOOGLE')) return 'translate';
      if (v.includes('MAPS.GOOGLE')) return 'gmaps';
      // Streaming, video y música
      if (v.includes('YOUTUBE') || v.includes('YOUTU.BE')) return 'youtube';
      if (v.includes('TWITCH')) return 'twitch';
      if (v.includes('KICK.COM')) return 'kick';
      if (v.includes('NETFLIX')) return 'netflix';
      if (v.includes('PRIMEVIDEO')) return 'primevideo';
      if (v.includes('DISNEYPLUS')) return 'disneyplus';
      if (v.includes('SPOTIFY')) return 'spotify';
      // Redes sociales y mensajería
      if (v.includes('TIKTOK')) return 'tiktok';
      if (v.includes('WHATSAPP')) return 'whatsapp';
      if (v.includes('INSTAGRAM')) return 'instagram';
      if (v.includes('FACEBOOK') || v.includes('FB.COM')) return 'facebook';
      if (v.includes('TWITTER.COM') || v.includes('://X.COM') || v.includes('.X.COM')) return 'x_twitter';
      if (v.includes('REDDIT')) return 'reddit';
      if (v.includes('DISCORD')) return 'discord';
      if (v.includes('TELEGRAM') || v.includes('T.ME')) return 'telegram';
      if (v.includes('LINKEDIN')) return 'linkedin';
      if (v.includes('PINTEREST')) return 'pinterest';
      // Inteligencia Artificial
      if (v.includes('CHATGPT') || v.includes('OPENAI')) return 'chatgpt';
      if (v.includes('CLAUDE.AI')) return 'claude';
      if (v.includes('PERPLEXITY')) return 'perplexity';
      if (v.includes('DEEPSEEK')) return 'deepseek';
      if (v.includes('COPILOT')) return 'copilot';
      // Productividad y creatividad
      if (v.includes('OUTLOOK') || v.includes('HOTMAIL')) return 'outlook';
      if (v.includes('NOTION.SO') || v.includes('NOTION.SITE')) return 'notion';
      if (v.includes('CANVA')) return 'canva';
      if (v.includes('FIGMA')) return 'figma';
      if (v.includes('GITHUB')) return 'github';
      // Buscadores y utilidades
      if (v.includes('BING.COM')) return 'bing';
      if (v.includes('DUCKDUCKGO')) return 'duckduckgo';
      if (v.includes('BRAVE.COM')) return 'brave';
      if (v.includes('YAHOO')) return 'yahoo';
      if (v.includes('WIKIPEDIA')) return 'wikipedia';
      if (v.includes('DEEPL')) return 'deepl';
      if (v.includes('SPEEDTEST')) return 'speedtest';
      if (v.includes('GOOGLE')) return 'google';
      // Gaming
      if (v.includes('STEAM')) return 'steam';
      if (v.includes('EPICGAMES')) return 'epicgames';
      if (v.includes('XBOX')) return 'xbox';
      if (v.includes('PLAYSTATION')) return 'playstation';
      if (v.includes('NINTENDO')) return 'nintendo';
      if (v.includes('ROBLOX')) return 'roblox';
      if (v.includes('GOG.COM')) return 'gog';
      if (v.includes('GEFORCENOW')) return 'geforcenow';
      // Compras
      if (v.includes('AMAZON')) return 'amazon';
      if (v.includes('MERCADOLIBRE') || v.includes('MERCADOLIVRE')) return 'mercadolibre';
      if (v.includes('ALIEXPRESS')) return 'aliexpress';
      if (v.includes('TEMU.COM')) return 'temu';
      if (v.includes('EBAY')) return 'ebay';
      if (v.includes('SHEIN')) return 'shein';
      if (v.includes('WALMART')) return 'walmart';
      if (v.includes('ETSY')) return 'etsy';
      return 'globe';
    }
    if (t === 'AUDIO_MIXER') {
      if (v === 'CYCLE_AUDIO_OUTPUT' || v === 'CYCLE_AUDIO_INPUT') return 'cycle';
      if (v === 'MIC_MUTE_TOGGLE') return 'mic_off';
      if (v.startsWith('VOLUME_SLIDER_')) return 'sliders';
      if (v.startsWith('DEVICE_MUTE:') || v.startsWith('APP_MUTE:')) return 'mute';
      if (v.startsWith('SET_AUDIO_INPUT:')) return 'mic';
      return 'mixer';
    }
    if (t === 'SOUNDBOARD') {
      if (v === 'STOP_ALL') return 'stop_all';
      if (v.startsWith('RANDOM:')) return 'dice';
      return 'soundboard';
    }
    if (t === 'OBS_SCENE_SWITCH') {
      if (v.startsWith('SELIVE_SCENE:')) return 'layers';
      if (v.startsWith('SOURCE_TOGGLE:') || v.startsWith('SELIVE_SOURCE_TOGGLE:')) return 'eye';
      if (v.startsWith('SELIVE_SOURCE_LOCK:')) return 'lock';
      if (v.startsWith('SELIVE_RECORD:') || v.includes('RECORD')) return v.includes('PAUSE') ? 'pause' : 'record';
      if (v.startsWith('SELIVE_REPLAY:') || v.includes('REPLAY')) return 'replay';
      if (v.startsWith('SELIVE_MULTISTREAM_TOGGLE:') || v.includes('STREAM')) return 'stream';
      if (v === 'SELIVE_SKIP_ALERT') return 'next';
      if (v === 'SELIVE_RELOAD_OVERLAYS') return 'refresh';
      if (v.includes('MUTE')) return 'mic_off';
      return 'obs';
    }
    if (t === 'TIKTOK_LIVE_STUDIO') {
      if (v.includes('RECORD')) return 'record';
      if (v.includes('MIC')) return 'mic_off';
      if (v.includes('AUDIO')) return 'mute';
      if (v.startsWith('SCENE:')) return 'layers';
      if (v.startsWith('SOURCE_TOGGLE:')) return 'eye';
      return 'tiktok';
    }
    if (t === 'KEYBOARD_HOTKEY') return 'keyboard';
    if (t === 'LAUNCH_APP') {
      if (v === 'WIN_MINIMIZE') return 'win_min';
      if (v === 'WIN_MAXIMIZE') return 'win_max';
      if (v === 'WIN_CLOSE') return 'win_close';
      return 'rocket';
    }
    if (t === 'NAVIGATE') {
      if (v === 'PANEL:QUICK_DECK') return 'bolt';
      if (v === 'PANEL:PC_MONITOR') return 'chart';
      if (v === 'PANEL:OBS_STUDIO' || v === 'PANEL:OBS_LIVE') return 'obs';
      if (v === 'PANEL:TIKTOK_LIVE') return 'tiktok';
      return 'page';
    }
    if (t === 'MULTI_ACTION') return 'bolt';
    if (t === 'SYSTEM_COMMAND') {
      if (v === 'LOCK_PC' || v === 'LOCK_WORKSTATION') return 'lock';
      if (v === 'SLEEP') return 'sleep';
      if (v === 'REBOOT') return 'reboot';
      if (v === 'SHOW_DESKTOP') return 'desktop';
      return 'power';
    }
    if (t === 'VOICEMEETER') {
      if (v.startsWith('VOLUME_SLIDER_')) return 'sliders';
      if (v.includes('MUTE')) return v.includes('STRIP[0]') ? 'mic_off' : 'mute';
      return 'voicemeeter';
    }
    if (t === 'MEDIA_CONTROL') {
      if (v.startsWith('VOLUME_SLIDER_')) return 'sliders';
      if (v === 'SPOTIFY_OPEN' || v === 'SPOTIFY_PLAY_PAUSE') return 'spotify';
      if (v.includes('MUTE')) return 'mute';
      if (v.includes('UP')) return 'vol_up';
      if (v.includes('DOWN')) return 'vol_down';
      if (v.includes('NEXT')) return 'next';
      if (v.includes('PREV')) return 'prev';
      return 'play_pause';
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
