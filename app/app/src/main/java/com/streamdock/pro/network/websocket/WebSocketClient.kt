package com.streamdock.pro.network.websocket

import android.os.Build
import android.util.Log
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.streamdock.pro.core.AppConfig
import com.streamdock.pro.core.GsonProvider
import com.streamdock.pro.network.dto.ActionTriggerPayload
import com.streamdock.pro.network.dto.MessageTypes
import com.streamdock.pro.network.dto.WsEnvelope
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Cliente WebSocket de una sola conexión. Para reconectar se crea una nueva instancia
 * (ver [com.streamdock.pro.data.repository.StreamDockRepository]).
 */
class WebSocketClient(
    private val clientUuid: String,
    private val pairingPin: String = "",
    private val deviceToken: String = "",
    private val tlsPinnedFingerprint: String? = null,
    private val onTlsFingerprintPinned: ((String) -> Unit)? = null,
    private val onTlsFailure: ((Throwable) -> Unit)? = null,
    private val onConnectionStateChanged: (ConnectionState) -> Unit,
    private val onMessageReceived: (WsEnvelope) -> Unit,
) {
    enum class ConnectionState {
        DISCONNECTED, CONNECTING, REGISTERING, CONNECTED, AUTH_REQUIRED, ERROR
    }

    @Volatile
    private var webSocket: WebSocket? = null
    @Volatile
    private var authNonce: String? = null
    @Volatile
    private var legacyFallbackTask: ScheduledFuture<*>? = null
    private val registrationSent = AtomicBoolean(false)
    private val gson = GsonProvider.gson

    fun connect(serverUrl: String = AppConfig.SERVER_URL) {
        onConnectionStateChanged(ConnectionState.CONNECTING)
        authNonce = null
        registrationSent.set(false)
        cancelFallbackTask()

        val request = Request.Builder()
            .url(serverUrl)
            .build()

        val httpClient = if (serverUrl.startsWith("wss://", ignoreCase = true)) {
            LanTlsPinning.createPinnedOkHttpClient(
                baseClient = sharedHttpClient,
                pinnedOrExpectedFingerprint = tlsPinnedFingerprint,
                onTrustFirstUse = onTlsFingerprintPinned,
            )
        } else {
            sharedHttpClient
        }

        webSocket = httpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    onConnectionStateChanged(ConnectionState.REGISTERING)
                    val needsChallenge = pairingPin.trim().isNotEmpty() || deviceToken.trim().isNotEmpty()
                    if (!needsChallenge) {
                        // Sin PIN ni token de dispositivo todavía: registrar de inmediato
                        // (el servidor iniciará el flujo de aprobación manual si corresponde).
                        if (registrationSent.compareAndSet(false, true)) {
                            registerClient(webSocket, null)
                        }
                    } else {
                        // Esperar `auth_challenge` del servidor para calcular `pin_proof` y/o
                        // `device_proof` (HMAC-SHA256) sin enviar nunca los secretos en texto plano.
                        legacyFallbackTask = challengeScheduler.schedule({
                            if (registrationSent.compareAndSet(false, true)) {
                                registerClient(webSocket, authNonce)
                            }
                        }, 900, TimeUnit.MILLISECONDS)
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    try {
                        val envelope = parseEnvelopeJson(text) ?: return
                        when (envelope.type) {
                            MessageTypes.AUTH_CHALLENGE -> {
                                val nonce = envelope.payload
                                    ?.get("nonce")
                                    ?.takeIf { it.isJsonPrimitive }
                                    ?.asString
                                    ?.trim()
                                    ?.takeIf { it.isNotEmpty() }
                                if (nonce != null) {
                                    authNonce = nonce
                                }
                                cancelFallbackTask()
                                if (registrationSent.compareAndSet(false, true)) {
                                    registerClient(webSocket, authNonce)
                                }
                                return
                            }
                            MessageTypes.REGISTER_ACK -> onConnectionStateChanged(ConnectionState.CONNECTED)
                            MessageTypes.AUTH_REQUIRED -> {
                                val nonce = envelope.payload
                                    ?.get("nonce")
                                    ?.takeIf { it.isJsonPrimitive }
                                    ?.asString
                                    ?.trim()
                                    ?.takeIf { it.isNotEmpty() }
                                if (nonce != null) {
                                    authNonce = nonce
                                }
                                onConnectionStateChanged(ConnectionState.AUTH_REQUIRED)
                            }
                        }
                        onMessageReceived(envelope)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error parsing message: $text", e)
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    cancelFallbackTask()
                    // El servidor inició el cierre: hay que responder para que se invoque onClosed.
                    webSocket.close(NORMAL_CLOSURE, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    cancelFallbackTask()
                    onConnectionStateChanged(ConnectionState.DISCONNECTED)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    cancelFallbackTask()
                    Log.e(TAG, "WebSocket failure ($serverUrl): ${t.message}")
                    if (serverUrl.startsWith("wss://", ignoreCase = true)) {
                        onTlsFailure?.invoke(t)
                    }
                    onConnectionStateChanged(ConnectionState.ERROR)
                }
            },
        )
    }

    private fun cancelFallbackTask() {
        legacyFallbackTask?.cancel(false)
        legacyFallbackTask = null
    }

    private fun registerClient(socket: WebSocket, nonce: String?) {
        val manufacturer = Build.MANUFACTURER.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
        }
        val payload = JsonObject().apply {
            addProperty("display_name", "$manufacturer ${Build.MODEL}")
            addProperty("lang", Locale.getDefault().language.lowercase(Locale.ROOT))
            val trimmedPin = pairingPin.trim()
            if (trimmedPin.isNotEmpty()) {
                if (!nonce.isNullOrBlank()) {
                    addProperty("pin_proof", computePinProof(trimmedPin, nonce, clientUuid))
                } else {
                    addProperty("pin", trimmedPin)
                }
            }
            val trimmedDeviceToken = deviceToken.trim()
            if (trimmedDeviceToken.isNotEmpty() && !nonce.isNullOrBlank()) {
                // El secreto de dispositivo de 256 bits NUNCA viaja en texto plano:
                // solo enviamos su prueba HMAC-SHA256 ligada al nonce de esta conexión.
                addProperty("device_proof", computeDeviceProof(trimmedDeviceToken, nonce, clientUuid))
            }
        }
        val registerEnvelope = WsEnvelope(
            type = MessageTypes.REGISTER_CLIENT,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = payload,
        )
        socket.send(gson.toJson(registerEnvelope))
    }

    fun sendAction(payload: ActionTriggerPayload): Boolean {
        val envelope = WsEnvelope(
            type = MessageTypes.ACTION,
            uuid = clientUuid,
            timestamp = System.currentTimeMillis(),
            payload = gson.toJsonTree(payload).asJsonObject,
        )
        return sendEnvelope(envelope)
    }

    fun sendEnvelope(envelope: WsEnvelope): Boolean {
        return webSocket?.send(gson.toJson(envelope)) ?: false
    }

    fun disconnect() {
        cancelFallbackTask()
        webSocket?.close(NORMAL_CLOSURE, "Client disconnect")
    }

    companion object {
        private const val TAG = "WebSocketClient"
        private const val NORMAL_CLOSURE = 1000

        /**
         * Calcula `HMAC-SHA256(key = pin, msg = "<nonce>:<clientUuid>")` en hexadecimal minúscula
         * para autenticar el PIN sin enviarlo en texto plano por la red LAN.
         */
        fun computePinProof(pin: String, nonce: String, clientUuid: String): String {
            return computeHmacSha256Hex(pin.trim(), "${nonce.trim()}:${clientUuid.trim()}")
        }

        /**
         * Calcula `HMAC-SHA256(key = deviceToken, msg = "device:<nonce>:<clientUuid>")` en hex minúscula
         * para demostrar posesión del secreto de 256 bits sin enviarlo jamás en texto plano.
         */
        fun computeDeviceProof(deviceToken: String, nonce: String, clientUuid: String): String {
            return computeHmacSha256Hex(deviceToken.trim(), "device:${nonce.trim()}:${clientUuid.trim()}")
        }

        private fun computeHmacSha256Hex(key: String, message: String): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            val digest = mac.doFinal(message.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                sb.append(String.format(Locale.ROOT, "%02x", b))
            }
            return sb.toString()
        }

        /**
         * Parsea un sobre WebSocket tolerando mensajes donde `payload` es un array JSON
         * (por ejemplo `client_list` retransmitido por Rust) sin lanzar `JsonSyntaxException`.
         */
        fun parseEnvelopeJson(text: String): WsEnvelope? {
            val root = JsonParser.parseString(text)
            if (!root.isJsonObject) return null
            val obj = root.asJsonObject
            val type = obj.get("type")?.takeIf { it.isJsonPrimitive }?.asString ?: return null
            val uuid = obj.get("uuid")?.takeIf { it.isJsonPrimitive }?.asString
            val timestamp = obj.get("timestamp")?.takeIf { it.isJsonPrimitive }?.asLong
            val payload = obj.get("payload")?.takeIf { it.isJsonObject }?.asJsonObject
            return WsEnvelope(type = type, uuid = uuid, timestamp = timestamp, payload = payload)
        }

        private val challengeScheduler = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "StreamDock-AuthChallenge").apply { isDaemon = true }
        }

        /** Un único OkHttpClient compartido (pools de hilos y conexiones) para todas las conexiones. */
        private val sharedHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(15, TimeUnit.SECONDS) // Detecta conexiones muertas (WiFi caído, PC suspendido)
                .build()
        }
    }
}
