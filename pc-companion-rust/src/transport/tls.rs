use axum::{body::Body, extract::ConnectInfo, http::Request, Router};
use hyper::body::Incoming;
use hyper::service::service_fn;
use hyper_util::rt::TokioIo;
use rcgen::{
    CertificateParams, DistinguishedName, DnType, ExtendedKeyUsagePurpose, IsCa, KeyPair,
    KeyUsagePurpose, SanType,
};
use rustls::pki_types::{CertificateDer, PrivateKeyDer};
use rustls::ServerConfig;
use sha2::{Digest, Sha256};
use std::fs;
use std::io::Cursor;
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::time::Duration;
use tokio::net::TcpListener;
use tokio::sync::Notify;
use tokio_rustls::TlsAcceptor;
use tower::ServiceExt;
use tracing::{debug, info, warn};

use crate::engines::storage_engine::JsonFileStorageAdapter;
use crate::utils::secure_storage::{protect_opt_secret, unprotect_opt_secret, write_atomic};

pub const DEFAULT_TLS_PORT: u16 = 8443;

#[derive(Clone)]
pub struct TlsRuntime {
    pub acceptor: TlsAcceptor,
    pub port: u16,
    /// Huella SHA-256 del certificado hoja en 64 caracteres hex minúscula (para pinning).
    pub fingerprint_sha256: String,
    /// Huella SHA-256 formateada `AA:BB:...` para verificación visual humana.
    pub fingerprint_colon: String,
}

#[derive(Debug, Clone)]
pub struct TlsIdentity {
    pub cert_pem: String,
    pub key_pem: String,
    pub fingerprint_sha256: String,
    pub fingerprint_colon: String,
}

pub fn default_tls_dir() -> PathBuf {
    JsonFileStorageAdapter::default_base_dir().join("tls")
}

pub fn format_fingerprint_colon(hex64: &str) -> String {
    let upper = hex64.trim().to_ascii_uppercase();
    upper
        .as_bytes()
        .chunks(2)
        .filter_map(|chunk| std::str::from_utf8(chunk).ok())
        .collect::<Vec<_>>()
        .join(":")
}

pub fn compute_cert_sha256_hex(cert_der: &[u8]) -> String {
    let digest = Sha256::digest(cert_der);
    let mut out = String::with_capacity(64);
    for b in digest {
        use std::fmt::Write;
        let _ = write!(&mut out, "{b:02x}");
    }
    out
}

fn generate_self_signed_identity(
    hostname: &str,
    local_ip: Option<&str>,
) -> Result<TlsIdentity, String> {
    let mut params = CertificateParams::default();
    let mut dn = DistinguishedName::new();
    dn.push(DnType::CommonName, "Stream Dock Pro Local TLS");
    dn.push(DnType::OrganizationName, "Stream Dock Pro");
    params.distinguished_name = dn;
    params.is_ca = IsCa::NoCa;
    params.key_usages = vec![
        KeyUsagePurpose::DigitalSignature,
        KeyUsagePurpose::KeyEncipherment,
    ];
    params.extended_key_usages = vec![ExtendedKeyUsagePurpose::ServerAuth];

    let now = rcgen::date_time_ymd(2025, 1, 1);
    let far_future = rcgen::date_time_ymd(2036, 12, 31);
    params.not_before = now;
    params.not_after = far_future;

    let mut sans: Vec<SanType> = vec![
        SanType::IpAddress(IpAddr::V4(Ipv4Addr::LOCALHOST)),
        SanType::IpAddress(IpAddr::V6(Ipv6Addr::LOCALHOST)),
    ];
    if let Ok(name) = "localhost".try_into() {
        sans.push(SanType::DnsName(name));
    }
    let clean_host = hostname.trim();
    if !clean_host.is_empty() {
        if let Ok(name) = clean_host.try_into() {
            sans.push(SanType::DnsName(name));
        }
        let mdns_host = format!("{clean_host}.local");
        if let Ok(name) = mdns_host.try_into() {
            sans.push(SanType::DnsName(name));
        }
    }
    if let Some(ip_str) = local_ip.map(str::trim).filter(|s| !s.is_empty()) {
        if let Ok(ip) = ip_str.parse::<IpAddr>() {
            if !sans.iter().any(|s| matches!(s, SanType::IpAddress(existing) if *existing == ip)) {
                sans.push(SanType::IpAddress(ip));
            }
        }
    }
    params.subject_alt_names = sans;

    // ECDSA P-256 (rápido, compacto y soportado por Android/OkHttp + todos los navegadores)
    let key_pair =
        KeyPair::generate().map_err(|e| format!("Failed generating ECDSA key pair: {e}"))?;
    let cert = params
        .self_signed(&key_pair)
        .map_err(|e| format!("Failed generating self-signed TLS cert: {e}"))?;

    let cert_der = cert.der().as_ref();
    let fingerprint_sha256 = compute_cert_sha256_hex(cert_der);
    let fingerprint_colon = format_fingerprint_colon(&fingerprint_sha256);

    Ok(TlsIdentity {
        cert_pem: cert.pem(),
        key_pem: key_pair.serialize_pem(),
        fingerprint_sha256,
        fingerprint_colon,
    })
}

fn parse_tls_config_from_pem(
    cert_pem: &str,
    key_pem: &str,
) -> Result<(Arc<ServerConfig>, String), String> {
    let mut cert_reader = Cursor::new(cert_pem.as_bytes());
    let certs: Vec<CertificateDer<'static>> = rustls_pemfile::certs(&mut cert_reader)
        .collect::<Result<Vec<_>, _>>()
        .map_err(|e| format!("Invalid PEM certificate: {e}"))?;
    let leaf = certs
        .first()
        .ok_or_else(|| "No certificate found in PEM".to_string())?;
    let fingerprint_sha256 = compute_cert_sha256_hex(leaf.as_ref());

    let mut key_reader = Cursor::new(key_pem.as_bytes());
    let private_key: PrivateKeyDer<'static> = rustls_pemfile::private_key(&mut key_reader)
        .map_err(|e| format!("Invalid PEM private key: {e}"))?
        .ok_or_else(|| "No private key found in PEM".to_string())?;

    #[allow(deprecated)]
    let provider = Arc::new(rustls::crypto::ring::default_provider());
    let mut config = ServerConfig::builder_with_provider(provider)
        .with_safe_default_protocol_versions()
        .map_err(|e| format!("Failed configuring TLS protocol versions: {e}"))?
        .with_no_client_auth()
        .with_single_cert(certs, private_key)
        .map_err(|e| format!("Failed loading TLS cert/key into rustls: {e}"))?;

    // HTTP/1.1 ALPN asegura compatibilidad total con WebSocket Upgrade (RFC 6455) en navegadores y OkHttp.
    config.alpn_protocols = vec![b"http/1.1".to_vec()];
    Ok((Arc::new(config), fingerprint_sha256))
}

/// Carga el certificado TLS autofirmado persistente desde `tls_dir` o genera uno nuevo
/// (clave privada protegida con Windows DPAPI y escrituras atómicas).
pub fn load_or_create_tls_runtime_in_dir(
    tls_dir: &Path,
    port: u16,
    hostname: &str,
    local_ip: Option<&str>,
) -> Result<TlsRuntime, String> {
    let cert_path = tls_dir.join("server.crt");
    let key_path = tls_dir.join("server.key.dat");

    if cert_path.exists() && key_path.exists() {
        if let (Ok(cert_pem), Ok(raw_key)) = (
            fs::read_to_string(&cert_path),
            fs::read_to_string(&key_path),
        ) {
            if let Some(key_pem) = unprotect_opt_secret(Some(raw_key)) {
                match parse_tls_config_from_pem(&cert_pem, &key_pem) {
                    Ok((server_config, fingerprint_sha256)) => {
                        let fingerprint_colon = format_fingerprint_colon(&fingerprint_sha256);
                        return Ok(TlsRuntime {
                            acceptor: TlsAcceptor::from(server_config),
                            port,
                            fingerprint_sha256,
                            fingerprint_colon,
                        });
                    }
                    Err(e) => {
                        warn!("Stored TLS certificate could not be loaded ({e}); regenerating");
                    }
                }
            }
        }
    }

    let identity = generate_self_signed_identity(hostname, local_ip)?;
    let (server_config, fingerprint_sha256) =
        parse_tls_config_from_pem(&identity.cert_pem, &identity.key_pem)?;

    let protected_key = protect_opt_secret(Some(&identity.key_pem))
        .ok_or_else(|| "Failed to protect TLS private key".to_string())?;
    write_atomic(&cert_path, &identity.cert_pem)
        .map_err(|e| format!("Failed saving TLS certificate: {e}"))?;
    write_atomic(&key_path, &protected_key)
        .map_err(|e| format!("Failed saving TLS private key: {e}"))?;

    let fingerprint_colon = format_fingerprint_colon(&fingerprint_sha256);
    info!(
        "Generated persistent local TLS certificate (SHA-256: {})",
        fingerprint_colon
    );

    Ok(TlsRuntime {
        acceptor: TlsAcceptor::from(server_config),
        port,
        fingerprint_sha256,
        fingerprint_colon,
    })
}

pub fn load_or_create_default_tls_runtime(
    port: u16,
    hostname: &str,
    local_ip: Option<&str>,
) -> Result<TlsRuntime, String> {
    load_or_create_tls_runtime_in_dir(&default_tls_dir(), port, hostname, local_ip)
}

/// Sirve el mismo `Router` de Axum sobre TLS 1.2/1.3 (HTTP/1.1 + WebSocket Upgrade + `ConnectInfo`).
pub async fn serve_tls(
    listener: TcpListener,
    app: Router,
    acceptor: TlsAcceptor,
    shutdown_notify: Arc<Notify>,
) {
    loop {
        let accepted = tokio::select! {
            _ = shutdown_notify.notified() => {
                info!("TLS listener shutting down gracefully");
                break;
            }
            res = listener.accept() => res,
        };

        let (tcp_stream, peer_addr) = match accepted {
            Ok(pair) => pair,
            Err(e) => {
                warn!("TLS TCP accept error: {e}");
                continue;
            }
        };

        let _ = tcp_stream.set_nodelay(true);
        let acceptor_clone = acceptor.clone();
        let app_clone = app.clone();

        tokio::spawn(async move {
            let tls_stream = match tokio::time::timeout(
                Duration::from_secs(10),
                acceptor_clone.accept(tcp_stream),
            )
            .await
            {
                Ok(Ok(stream)) => stream,
                Ok(Err(e)) => {
                    debug!("TLS handshake failed from {peer_addr}: {e}");
                    return;
                }
                Err(_) => {
                    debug!("TLS handshake timed out from {peer_addr}");
                    return;
                }
            };

            let io = TokioIo::new(tls_stream);
            let service = service_fn(move |req: Request<Incoming>| {
                let router = app_clone.clone();
                async move {
                    let mut req = req.map(Body::new);
                    req.extensions_mut().insert(ConnectInfo(peer_addr));
                    router.oneshot(req).await
                }
            });

            if let Err(e) = hyper::server::conn::http1::Builder::new()
                .serve_connection(io, service)
                .with_upgrades()
                .await
            {
                debug!("TLS HTTP/WS connection closed for {peer_addr}: {e}");
            }
        });
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use axum::routing::get;
    use rustls::client::danger::{HandshakeSignatureValid, ServerCertVerified, ServerCertVerifier};
    use rustls::pki_types::{ServerName, UnixTime};
    use rustls::{ClientConfig, DigitallySignedStruct, SignatureScheme};
    use std::sync::Mutex;
    use tokio::io::{AsyncReadExt, AsyncWriteExt};
    use tokio::net::TcpStream;
    use tokio_rustls::TlsConnector;

    #[derive(Debug)]
    struct FingerprintPinVerifier {
        expected_sha256: String,
        observed_sha256: Arc<Mutex<Option<String>>>,
    }

    impl ServerCertVerifier for FingerprintPinVerifier {
        fn verify_server_cert(
            &self,
            end_entity: &CertificateDer<'_>,
            _intermediates: &[CertificateDer<'_>],
            _server_name: &ServerName<'_>,
            _ocsp_response: &[u8],
            _now: UnixTime,
        ) -> Result<ServerCertVerified, rustls::Error> {
            let actual = compute_cert_sha256_hex(end_entity.as_ref());
            *self.observed_sha256.lock().unwrap() = Some(actual.clone());
            if actual == self.expected_sha256 {
                Ok(ServerCertVerified::assertion())
            } else {
                Err(rustls::Error::General("Pinned SHA-256 mismatch".into()))
            }
        }

        fn verify_tls12_signature(
            &self,
            message: &[u8],
            cert: &CertificateDer<'_>,
            dss: &DigitallySignedStruct,
        ) -> Result<HandshakeSignatureValid, rustls::Error> {
            #[allow(deprecated)]
            let algs = &rustls::crypto::ring::default_provider().signature_verification_algorithms;
            rustls::crypto::verify_tls12_signature(message, cert, dss, algs)
        }

        fn verify_tls13_signature(
            &self,
            message: &[u8],
            cert: &CertificateDer<'_>,
            dss: &DigitallySignedStruct,
        ) -> Result<HandshakeSignatureValid, rustls::Error> {
            #[allow(deprecated)]
            let algs = &rustls::crypto::ring::default_provider().signature_verification_algorithms;
            rustls::crypto::verify_tls13_signature(message, cert, dss, algs)
        }

        fn supported_verify_schemes(&self) -> Vec<SignatureScheme> {
            #[allow(deprecated)]
            let provider = rustls::crypto::ring::default_provider();
            provider
                .signature_verification_algorithms
                .supported_schemes()
        }
    }

    #[test]
    fn generates_persists_and_reloads_same_tls_fingerprint() {
        let dir = std::env::temp_dir().join(format!("streamdock_tls_{}", uuid::Uuid::new_v4()));
        let first =
            load_or_create_tls_runtime_in_dir(&dir, DEFAULT_TLS_PORT, "TestPC", Some("192.168.1.50"))
                .expect("initial TLS cert generation should succeed");
        assert_eq!(first.fingerprint_sha256.len(), 64);
        assert!(first.fingerprint_colon.contains(':'));

        let second =
            load_or_create_tls_runtime_in_dir(&dir, DEFAULT_TLS_PORT, "TestPC", Some("192.168.1.50"))
                .expect("reload should reuse persisted cert");
        assert_eq!(
            first.fingerprint_sha256, second.fingerprint_sha256,
            "Fingerprint must remain stable across server restarts for Android TOFU pinning"
        );

        let _ = fs::remove_dir_all(&dir);
    }

    #[tokio::test]
    async fn serves_real_tls_http_request_with_matching_pinned_fingerprint() {
        let dir = std::env::temp_dir().join(format!("streamdock_tls_e2e_{}", uuid::Uuid::new_v4()));
        let runtime =
            load_or_create_tls_runtime_in_dir(&dir, 0, "TestPC", Some("127.0.0.1")).unwrap();

        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let shutdown = Arc::new(Notify::new());

        let app = Router::new().route("/ping", get(|| async { "pong-tls" }));
        let shutdown_task = shutdown.clone();
        let server_handle = tokio::spawn(serve_tls(
            listener,
            app,
            runtime.acceptor.clone(),
            shutdown_task,
        ));

        let observed = Arc::new(Mutex::new(None));
        let verifier = Arc::new(FingerprintPinVerifier {
            expected_sha256: runtime.fingerprint_sha256.clone(),
            observed_sha256: observed.clone(),
        });
        #[allow(deprecated)]
        let client_provider = Arc::new(rustls::crypto::ring::default_provider());
        let client_cfg = ClientConfig::builder_with_provider(client_provider)
        .with_safe_default_protocol_versions()
        .unwrap()
        .dangerous()
        .with_custom_certificate_verifier(verifier)
        .with_no_client_auth();

        let connector = TlsConnector::from(Arc::new(client_cfg));
        let tcp = TcpStream::connect(addr).await.unwrap();
        let server_name = ServerName::try_from("localhost").unwrap();
        let mut tls = connector.connect(server_name, tcp).await.unwrap();

        tls.write_all(b"GET /ping HTTP/1.1\r\nHost: localhost:8443\r\nConnection: close\r\n\r\n")
            .await
            .unwrap();
        let mut resp = String::new();
        tls.read_to_string(&mut resp).await.unwrap();

        assert!(resp.contains("200 OK"), "Expected 200 OK over TLS, got: {resp}");
        assert!(resp.contains("pong-tls"));
        assert_eq!(
            observed.lock().unwrap().as_deref(),
            Some(runtime.fingerprint_sha256.as_str())
        );

        shutdown.notify_waiters();
        let _ = tokio::time::timeout(Duration::from_secs(2), server_handle).await;
        let _ = fs::remove_dir_all(&dir);
    }
}
