use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::time::Duration;

use base64::{Engine as _, engine::general_purpose::STANDARD as BASE64};
use http::Uri;
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpListener;
use ts_rs::TS;

use super::{Net, NetConfig};
use crate::edge::{Hop, Tier};
use crate::events::NetEvent;
use crate::fetch::{FetchRequest, Head, NetKind};
use crate::system_proxy::SystemProxy;

struct DirectOnly;

impl SystemProxy for DirectOnly {
    fn proxy_for(&self, _uri: &Uri) -> Option<wreq::Proxy> {
        None
    }
}

struct TempNet {
    net: Net,
    root: PathBuf,
}

impl TempNet {
    fn new() -> Self {
        Self::with(|_| {})
    }

    fn with(tweak: impl FnOnce(&mut NetConfig)) -> Self {
        let root = std::env::temp_dir().join(format!("sc-net-test-{}", uuid::Uuid::new_v4()));
        let mut config = NetConfig::new(root.join("data"), root.join("cache"));
        config.system_proxy = Some(Arc::new(DirectOnly));
        tweak(&mut config);
        let net = Net::new(config).unwrap();
        Self { net, root }
    }
}

impl Drop for TempNet {
    fn drop(&mut self) {
        let _ = std::fs::remove_dir_all(&self.root);
    }
}

async fn read_head(socket: &mut tokio::net::TcpStream) {
    let mut raw = Vec::new();
    let mut buf = [0u8; 2048];
    while !raw.windows(4).any(|w| w == b"\r\n\r\n") {
        let read = socket.read(&mut buf).await.unwrap_or(0);
        if read == 0 {
            break;
        }
        raw.extend_from_slice(&buf[..read]);
    }
}

async fn serve(reply: Vec<u8>, delay: Duration) -> (String, Arc<AtomicUsize>) {
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    let hits = Arc::new(AtomicUsize::new(0));
    let seen = hits.clone();
    tokio::spawn(async move {
        while let Ok((mut socket, _)) = listener.accept().await {
            let reply = reply.clone();
            let seen = seen.clone();
            tokio::spawn(async move {
                read_head(&mut socket).await;
                seen.fetch_add(1, Ordering::SeqCst);
                if !delay.is_zero() {
                    tokio::time::sleep(delay).await;
                }
                let _ = socket.write_all(&reply).await;
            });
        }
    });
    (format!("http://{addr}/item"), hits)
}

fn settled_file(dir: &Path, len: u64) -> bool {
    let Ok(entries) = std::fs::read_dir(dir) else {
        return false;
    };
    entries.flatten().any(|entry| {
        let path = entry.path();
        if path.is_dir() {
            return settled_file(&path, len);
        }
        !entry.file_name().to_string_lossy().contains(".tmp-")
            && entry.metadata().is_ok_and(|meta| meta.len() >= len)
    })
}

async fn wait_cached(root: &Path, len: usize) {
    let dirs = [
        root.join("data").join("images"),
        root.join("cache").join("assets"),
    ];
    for _ in 0..400 {
        if dirs.iter().any(|dir| settled_file(dir, len as u64)) {
            return;
        }
        tokio::time::sleep(Duration::from_millis(25)).await;
    }
    panic!("the cache write did not land in 10 s");
}

fn get(id: u32, url: String) -> FetchRequest {
    FetchRequest {
        id,
        url,
        method: "GET".to_string(),
        headers: Vec::new(),
        body: None,
        timeout_ms: Some(15_000),
        route: None,
        long_poll: false,
        trace: None,
    }
}

#[tokio::test]
async fn routed_fetch_falls_over_from_transport_error_and_emits_events() {
    let env = TempNet::new();
    let mut events = env.net.subscribe();
    let (bad, bad_hits) = serve(
        b"HTTP/1.1 502 Bad Gateway\r\ncontent-type: text/html\r\ncontent-length: 3\r\nconnection: close\r\n\r\nbad"
            .to_vec(),
        Duration::ZERO,
    )
    .await;
    let (good, good_hits) = serve(
        b"HTTP/1.1 200 OK\r\ncontent-type: application/json\r\ncontent-length: 2\r\nconnection: close\r\n\r\nok"
            .to_vec(),
        Duration::ZERO,
    )
    .await;
    let hops = vec![
        Hop {
            url: bad,
            tier: Tier::Direct,
            origin: "images".to_string(),
        },
        Hop {
            url: good,
            tier: Tier::Relay,
            origin: "images".to_string(),
        },
    ];

    let first = env
        .net
        .run_hops(hops.clone(), get(1, "https://images.scnative.dev/a".into()))
        .await;
    assert!(matches!(first.head, Head::Answer { status: 200, .. }));
    assert_eq!(first.body, b"ok");

    let second = env
        .net
        .run_hops(hops, get(2, "https://images.scnative.dev/a".into()))
        .await;
    assert!(matches!(second.head, Head::Answer { status: 200, .. }));
    assert_eq!(bad_hits.load(Ordering::SeqCst), 2);
    assert_eq!(good_hits.load(Ordering::SeqCst), 2);

    let mut saw_autocheck = false;
    let mut saw_config = false;
    while let Ok(event) = events.try_recv() {
        match event {
            NetEvent::AutoCheckRequested { reason } if reason == "edge-pin" => {
                saw_autocheck = true;
            }
            NetEvent::EdgeConfigChanged(cfg) if cfg.hints.get("images") == Some(&Tier::Relay) => {
                saw_config = true;
            }
            _ => {}
        }
    }
    assert!(saw_autocheck);
    assert!(saw_config);
}

#[tokio::test]
async fn cancel_aborts_an_inflight_fetch() {
    let env = TempNet::new();
    let (slow, _) = serve(
        b"HTTP/1.1 200 OK\r\ncontent-length: 2\r\nconnection: close\r\n\r\nok".to_vec(),
        Duration::from_secs(10),
    )
    .await;
    let net = env.net.clone();
    let task = tokio::spawn(async move { net.fetch(get(42, slow)).await });
    tokio::time::sleep(Duration::from_millis(80)).await;
    env.net.cancel(42);
    let response = task.await.unwrap();
    let Head::Failed { error } = response.head else {
        panic!("expected aborted failure, got {:?}", response.head);
    };
    assert_eq!(error.kind, NetKind::Aborted);
}

#[tokio::test]
async fn unknown_our_service_returns_no_route_failure() {
    let env = TempNet::new();
    let response = env
        .net
        .fetch(get(9, "https://unknown-svc.scnative.dev/test".into()))
        .await;
    let Head::Failed { error } = response.head else {
        panic!("expected failure");
    };
    assert_eq!(error.kind, NetKind::Other);
    assert!(error.message.contains("no route"), "{}", error.message);
}

async fn capture(reply: Vec<u8>) -> (String, tokio::sync::mpsc::UnboundedReceiver<String>) {
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    let (heads, seen) = tokio::sync::mpsc::unbounded_channel();
    tokio::spawn(async move {
        while let Ok((mut socket, _)) = listener.accept().await {
            let reply = reply.clone();
            let heads = heads.clone();
            tokio::spawn(async move {
                let mut raw = Vec::new();
                let mut buf = [0u8; 2048];
                while !raw.windows(4).any(|w| w == b"\r\n\r\n") {
                    let read = socket.read(&mut buf).await.unwrap_or(0);
                    if read == 0 {
                        break;
                    }
                    raw.extend_from_slice(&buf[..read]);
                }
                let _ = heads.send(String::from_utf8_lossy(&raw).to_lowercase());
                let _ = socket.write_all(&reply).await;
            });
        }
    });
    (format!("http://{addr}"), seen)
}

#[tokio::test]
async fn relayed_images_go_to_the_configured_upstream_with_the_target_and_caller_headers() {
    let reply = b"HTTP/1.1 200 OK\r\ncontent-length: 4\r\nconnection: close\r\n\r\nwall".to_vec();
    let (upstream, mut heads) = capture(reply).await;
    let env = TempNet::with(|config| config.images_upstream = upstream.clone());
    assert_eq!(env.net.images().upstream(), upstream);

    let mut headers = wreq::header::HeaderMap::new();
    headers.insert("user-agent", "wallpaper-probe".parse().unwrap());
    let target = "https://wallhaven.cc/api/v1/search?q=sky";
    let (status, body) = env.net.relayed_image(target, &headers).await;

    assert_eq!(status, 200);
    assert_eq!(body, b"wall");
    let head = heads.recv().await.unwrap();
    assert!(head.starts_with("get / "), "{head}");
    let x_target = format!("x-target: {}", BASE64.encode(target).to_lowercase());
    assert!(head.contains(&x_target), "{head}");
    assert!(head.contains("user-agent: wallpaper-probe"), "{head}");
}

#[tokio::test]
async fn default_image_fetches_use_the_configured_upstream_and_keep_the_whitelist() {
    let mut png = vec![0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A];
    png.extend_from_slice(&[0u8; 16]);
    let mut reply = format!(
        "HTTP/1.1 200 OK\r\ncontent-type: image/png\r\ncontent-length: {}\r\nconnection: close\r\n\r\n",
        png.len()
    )
    .into_bytes();
    reply.extend_from_slice(&png);
    let (upstream, mut heads) = capture(reply).await;
    let env = TempNet::with(|config| config.images_upstream = upstream);

    let blocked = env.net.fetch_image("https://localhost/secret.png").await;
    assert_eq!(blocked.status, 403);

    let target = "https://i1.sndcdn.com/artwork-2.png";
    let image = env.net.fetch_image(target).await;
    assert_eq!(image.status, 200);
    assert_eq!(image.data, png);
    let head = heads.recv().await.unwrap();
    let x_target = format!("x-target: {}", BASE64.encode(target).to_lowercase());
    assert!(head.contains(&x_target), "{head}");
}

#[tokio::test]
async fn image_cache_enforces_whitelist_caches_hits_and_clears() {
    let env = TempNet::new();

    let blocked_upstream = env
        .net
        .fetch_image_via(
            "https://i1.sndcdn.com/art.png",
            &["https://evil.example/".to_string()],
        )
        .await;
    assert_eq!(blocked_upstream.status, 403);

    let blocked_target = env.net.fetch_image("https://localhost/secret.png").await;
    assert_eq!(blocked_target.status, 403);

    let mut png = vec![0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A];
    png.extend_from_slice(&[0u8; 64]);
    let mut reply = format!(
        "HTTP/1.1 200 OK\r\ncontent-type: image/png\r\ncontent-length: {}\r\nconnection: close\r\n\r\n",
        png.len()
    )
    .into_bytes();
    reply.extend_from_slice(&png);
    let (upstream, hits) = serve(reply, Duration::ZERO).await;
    let hops = vec![Hop {
        url: upstream,
        tier: Tier::Direct,
        origin: "images".to_string(),
    }];

    let target = "https://i1.sndcdn.com/artwork-1.png";
    let first = env.net.images().fetch_from_hops(target, &hops).await;
    assert_eq!(first.status, 200);
    assert_eq!(first.content_type, "image/png");
    assert_eq!(first.data, png);
    assert_eq!(hits.load(Ordering::SeqCst), 1);

    wait_cached(&env.root, png.len()).await;

    let second = env.net.images().fetch_from_hops(target, &hops).await;
    assert_eq!(second.status, 200);
    assert_eq!(second.content_type, "image/png");
    assert_eq!(second.data, png);
    assert_eq!(hits.load(Ordering::SeqCst), 1);

    env.net.clear_cache().await.unwrap();
    assert_eq!(env.net.cache_size().await, 0);
}

#[tokio::test]
async fn asset_proxy_handles_encoded_and_cached_images() {
    let env = TempNet::new();
    let bad = env.net.fetch_asset_encoded("!!!not-base64!!!").await;
    assert_eq!(bad.status, 400);

    let bad_upstream_payload =
        BASE64.encode(r#"["https://i1.sndcdn.com/a.jpg","https://evil.example/"]"#);
    let forbidden = env.net.fetch_asset_encoded(&bad_upstream_payload).await;
    assert_eq!(forbidden.status, 403);

    let jpeg = vec![0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10];
    let mut reply = format!(
        "HTTP/1.1 200 OK\r\ncontent-length: {}\r\nconnection: close\r\n\r\n",
        jpeg.len()
    )
    .into_bytes();
    reply.extend_from_slice(&jpeg);
    let (upstream, hits) = serve(reply, Duration::ZERO).await;
    let hops = vec![Hop {
        url: upstream,
        tier: Tier::Direct,
        origin: "images".to_string(),
    }];

    let target = "https://i1.sndcdn.com/cover.jpg";
    let first = env
        .net
        .asset_proxy()
        .fetch_from_hops(target, hops.clone())
        .await;
    assert_eq!(first.status, 200);
    assert_eq!(first.content_type, "image/jpeg");
    assert_eq!(first.data, jpeg);
    assert_eq!(hits.load(Ordering::SeqCst), 1);

    wait_cached(&env.root, jpeg.len()).await;

    let second = env.net.asset_proxy().fetch_from_hops(target, hops).await;
    assert_eq!(second.status, 200);
    assert_eq!(second.data, jpeg);
    assert_eq!(hits.load(Ordering::SeqCst), 1);
}

#[test]
fn ts_definitions_match_wire_contract() {
    let cfg = ts_rs::Config::default();
    let req = FetchRequest::inline(&cfg);
    assert!(req.contains("timeoutMs"), "{req}");
    assert!(req.contains("longPoll"), "{req}");
    let head = Head::inline(&cfg);
    assert!(head.contains("statusText"), "{head}");
    assert!(head.contains("error"), "{head}");
}
