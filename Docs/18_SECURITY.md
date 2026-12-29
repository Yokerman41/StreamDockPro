# 18. Security Architecture (`SecurityEngine`) - Seguridad y Autenticación

## 1. Visión General del Modelo de Seguridad

Debido a que el Servidor Rust posee permisos para simular pulsaciones de teclas, ejecutar programas y controlar componentes del sistema en la máquina host, la arquitectura implementa un modelo de defensa en profundidad para impedir accesos no autorizados desde la red local o desde el navegador del propio PC.

---

## 2. Capas de Seguridad Implementadas

```
+-----------------------------------------------------------------------------------+
|                            CAPAS DE SEGURIDAD DEL SISTEMA                         |
+-----------------------------------------------------------------------------------+
|  1. Transporte TLS 1.2/1.3 nativo en LAN (`https://` y `wss://` en puerto 8443):  |
|     certificado autofirmado ECDSA P-256 persistente (clave privada cifrada con    |
|     Windows DPAPI) y pinning de huella SHA-256 (TOFU + anti-downgrade) en Android.|
|     Modo estricto opcional `STREAMDOCK_LAN_TLS_ONLY=1` restringe :8081 a loopback.|
|  2. Anti-CSWSH y Anti-DNS-Rebinding (`Origin` + `Host` allowlist):                |
|     `/ws`, `/mcp` y `/internal/shutdown` rechazan cabeceras `Host` externas       |
|     (p. ej. dominios atacantes resolviendo a `127.0.0.1`) y orígenes cruzados.    |
|  3. Token local de sesión (`local_session.token`, 256 bits por arranque):         |
|     exigido vía `X-StreamDock-Token` o `Authorization: Bearer` en loopback para   |
|     privilegios admin de Desktop Studio (`/ws`), `/internal/shutdown` y `/mcp`    |
|     (donde además se rechaza cualquier cabecera `Origin` de navegador).           |
|  4. Aprobación LAN por defecto (`require_approval = true`) + secreto por          |
|     dispositivo (`device_token` de 256 bits):                                     |
|     el UUID nunca autentica por sí solo; tras aprobar el teléfono en PC, el       |
|     servidor emite un secreto aleatorio de 256 bits que Android guarda en         |
|     Android Keystore y demuestra con `device_proof = HMAC-SHA256(...)`.           |
|  5. Challenge-Response HMAC-SHA256 para PIN (`auth_challenge` + `pin_proof`):     |
|     evita texto plano y ataques de replay, con comparación en tiempo constante    |
|     y rate-limiting (5 intentos -> bloqueo 45s). Sobre LAN, la confidencialidad   |
|     contra captura pasiva y fuerza bruta offline la aporta TLS (`wss://:8443`).   |
|  6. Modo Web Deck estrictamente de solo lectura en servidor:                      |
|     el servidor bloquea `register_client` y comandos admin desde navegadores, y   |
|     resuelve cada botón, macro, fader o dial solo desde `WEB-DEVICE-MAIN`.        |
|  7. Almacenamiento seguro en reposo:                                              |
|     Windows DPAPI + escrituras atómicas (`MoveFileExW`) en PC;                    |
|     AES-256-GCM en Android Keystore (excluido de backups en la nube).             |
+-----------------------------------------------------------------------------------+
```

---

## 3. Protocolo de Autenticación (TLS + Challenge-Response + Token por Dispositivo)

```
[ Cliente Android / Web Deck ]                              [ Servidor Rust (PC) ]
         |                                                              |
         |== (1) TLS 1.2/1.3 Handshake `:8443` (SHA-256 Pin / TOFU) ===>|
         |----- (2) Upgrade WebSocket `/ws` (Host + Origin check) ----->|
         |                                                              | Genera `nonce` aleatorio (128 bits)
         |<---- (3) `auth_challenge` { nonce, algorithm: HMAC-SHA256 } -|
         |                                                              |
   Si hay PIN:    `pin_proof    = HMAC-SHA256(PIN,          "<nonce>:<uuid>")`
   Si ya aprobado:`device_proof = HMAC-SHA256(device_token, "device:<nonce>:<uuid>")`
         |                                                              |
         |----- (4) `register_client` / `register_web_viewer` --------->|
         |          { pin_proof, device_proof, display_name }           | Verifica HMACs en tiempo constante
         |                                                              | Si nuevo -> pide aprobación en PC
         |<---- (5) `register_ack` (+ `device_token` 256-bit al aprobar)|
```

---

## 4. Protección de `/mcp` (Agentes Locales)

El endpoint JSON-RPC 2.0 `GET/POST /mcp` impone cuatro controles simultáneos:
1. **Solo loopback por defecto** (`127.0.0.1` / `::1`, salvo `STREAMDOCK_MCP_ALLOW_LAN=1` explícito).
2. **Prohibición de `Origin`**: cualquier petición enviada desde un navegador recibe `403 Forbidden`.
3. **Validación estricta de `Host`**: bloquea ataques de *DNS rebinding* rechazando cualquier dominio externo.
4. **Autenticación obligatoria por token**: requiere `X-StreamDock-Token: <token>` o `Authorization: Bearer <token>`, leído desde `%LOCALAPPDATA%\StreamDockPro\local_session.token`.

---

## 5. Modelo de Amenazas y Notas Operativas

- **Por qué TLS es necesario incluso con `HMAC-SHA256` en el PIN**: un PIN numérico de 6 dígitos tiene únicamente `1.000.000` combinaciones posibles. Aunque `HMAC-SHA256` impide transmitir el PIN en texto claro y bloquea ataques de *replay*, un atacante pasivo que capture `(nonce, client_id, pin_proof)` sobre una conexión **sin cifrar (`ws://`)** podría deducir un PIN de 6 dígitos mediante fuerza bruta *offline* en segundos. Por ello:
  - En redes Wi-Fi LAN, los clientes v3.4+ se conectan prioritariamente por **TLS (`wss://<ip>:8443/ws` y `https://<ip>:8443/`)** para cifrar el intercambio completo.
  - Los dispositivos aprobados usan además un **`device_token` aleatorio de 256 bits** (`device_proof`), cuyo espacio de búsqueda ($2^{256}$) es inviable para fuerza bruta *offline*.
- **Compatibilidad del puerto `8081`**: el listener `http://` / `ws://` en `:8081` permanece activo para Desktop Studio en `127.0.0.1`, túneles USB ADB (`adb reverse tcp:8081`) y clientes anteriores. Para entornos de red compartida donde se desee prohibir totalmente tráfico LAN sin cifrar, configure la variable de entorno `STREAMDOCK_LAN_TLS_ONLY=1` (limita `:8081` exclusivamente a `127.0.0.1` y exige `:8443` en LAN).
- **Anti-downgrade en Android**: una vez que Android fija (*pin*) la huella SHA-256 TLS de un servidor PC, rechaza cualquier cambio inesperado de certificado y nunca degrada silenciosamente a `ws://` sin cifrar.
