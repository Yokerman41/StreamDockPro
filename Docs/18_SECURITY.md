# 18. Security Architecture (`SecurityEngine`) - Seguridad y Autenticación

## 1. Visión General del Modelo de Seguridad

Debido a que el Servidor Rust posee permisos para simular pulsaciones de teclas, ejecutar programas y controlar componentes del sistema en la máquina host, la arquitectura implementa un modelo de defensa en profundidad para impedir accesos no autorizados desde la red local o desde el navegador del propio PC.

---

## 2. Capas de Seguridad Implementadas

```
+-----------------------------------------------------------------------------------+
|                            CAPAS DE SEGURIDAD DEL SISTEMA                         |
+-----------------------------------------------------------------------------------+
|  1. Validación estricta de `Origin` WebSocket (anti-CSWSH): 403 ante orígenes     |
|     externos o `null`.                                                            |
|  2. Token local de sesión (`local_session.token`, 256 bits por arranque):         |
|     solo Desktop Studio (WPF) recibe privilegios de administrador en loopback     |
|     (`X-StreamDock-Token` en `/ws` y `/internal/shutdown`).                       |
|  3. Aprobación LAN activada por defecto (`require_approval = true`):              |
|     ningún dispositivo desconocido en Wi-Fi puede registrarse sin confirmación    |
|     en Desktop Studio (código de 6 dígitos) o PIN de emparejamiento.              |
|  4. Challenge-Response HMAC-SHA256 (`auth_challenge` + `pin_proof`):              |
|     el PIN nunca viaja en texto plano por la red LAN (`ws://`); comparación       |
|     en tiempo constante y rate-limiting (5 intentos -> bloqueo 45s).              |
|  5. Modo Web Deck estrictamente de solo lectura en servidor:                      |
|     el servidor ignora acciones/macros arbitrarias del navegador y resuelve       |
|     cada pulsación o dial únicamente desde el workspace `WEB-DEVICE-MAIN`.        |
|  6. Almacenamiento seguro: Windows DPAPI + escrituras atómicas en PC y            |
|     AES-256-GCM en Android Keystore (con exclusión de backups/transferencias).    |
+-----------------------------------------------------------------------------------+
```

---

## 3. Protocolo de Autenticación Challenge-Response (PIN sin texto plano)

```
[ Cliente Android / Web Deck ]                              [ Servidor Rust (PC) ]
         |                                                              |
         |----- (1) Upgrade WebSocket `/ws` (con validación Origin) --->|
         |                                                              | Genera `nonce` aleatorio (128 bits)
         |<---- (2) `auth_challenge` { nonce, algorithm: HMAC-SHA256 } -|
         |                                                              |
    Calcula `pin_proof = HMAC-SHA256(key=PIN, msg="<nonce>:<clientId>")`|
         |                                                              |
         |----- (3) `register_client` / `register_web_viewer` --------->|
         |          { pin_proof, display_name }                         | Verifica HMAC en tiempo constante
         |                                                              | + aprobación del anfitrión en PC
         |<---- (4) `register_ack` / `web_viewer_ack` ------------------|
```

---

## 4. Limitaciones Conocidas y Hoja de Ruta

- **Transporte en LAN (`ws://`)**: Actualmente el transporte local utiliza WebSocket sobre LAN (`ws://`) sin TLS. La autenticación de PIN está protegida contra captura pasiva y replay mediante `HMAC-SHA256` sobre un `nonce` único por conexión (`auth_challenge`), pero el tráfico de payloads JSON no va cifrado por TLS.
- **Próximo paso planificado**: Soporte opcional de `wss://` en LAN con certificado autofirmado y verificación de huella SHA-256 (*certificate pinning*) embebida en el código QR de emparejamiento Android.
