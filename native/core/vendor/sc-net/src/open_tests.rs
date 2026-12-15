use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::{Duration, Instant};

use futures_util::StreamExt;
use http::Uri;
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::{TcpListener, TcpStream};

use crate::edge::Tier;
use crate::fetch::{FetchRequest, NetKind, Route};
use crate::net::{Net, NetConfig};
use crate::system_proxy::SystemProxy;

struct DirectOnly;

impl SystemProxy for DirectOnly {
    fn proxy_for(&self, _uri: &Uri) -> Option<wreq::Proxy> {
        None
    }
}

fn net(root: &std::path::Path) -> Net {
    let mut config = NetConfig::new(root.join("data"), root.join("cache"));
    config.system_proxy = Some(Arc::new(DirectOnly));
    Net::new(config).unwrap()
}

fn data() -> Vec<u8> {
    (0..300_000u32).map(|i| (i % 251) as u8).collect()
}

fn request(url: &str) -> FetchRequest {
    FetchRequest {
        id: 1,
        url: url.to_string(),
        method: "GET".to_string(),
        headers: Vec::new(),
        body: None,
        timeout_ms: Some(5_000),
        route: None,
        long_poll: false,
        trace: None,
    }
}

async fn read_head(socket: &mut TcpStream) -> String {
    let mut raw = Vec::new();
    let mut buf = [0u8; 2048];
    while !raw.windows(4).any(|w| w == b"\r\n\r\n") {
        let read = socket.read(&mut buf).await.unwrap_or(0);
        if read == 0 {
            break;
        }
        raw.extend_from_slice(&buf[..read]);
    }
    String::from_utf8_lossy(&raw).to_lowercase()
}

fn range_start(head: &str) -> usize {
    head.lines()
        .find_map(|line| line.strip_prefix("range: bytes="))
        .and_then(|rest| rest.strip_suffix('-'))
        .and_then(|start| start.parse().ok())
        .unwrap_or(0)
}

async fn ranged() -> String {
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    tokio::spawn(async move {
        while let Ok((mut socket, _)) = listener.accept().await {
            tokio::spawn(async move {
                let all = data();
                let start = range_start(&read_head(&mut socket).await);
                let mut head = String::from("HTTP/1.1 200 OK\r\n");
                if start > 0 {
                    head = format!(
                        "HTTP/1.1 206 Partial\r\ncontent-range: bytes {start}-{}/{}\r\n",
                        all.len() - 1,
                        all.len()
                    );
                }
                head.push_str(&format!(
                    "content-length: {}\r\nconnection: close\r\n\r\n",
                    all.len() - start
                ));
                let _ = socket.write_all(head.as_bytes()).await;
                let _ = socket.write_all(&all[start..]).await;
            });
        }
    });
    format!("http://{addr}/model.bin")
}

async fn collect(mut opened: super::Opened) -> Vec<u8> {
    let mut body = Vec::new();
    while let Some(chunk) = opened.body.next().await {
        body.extend_from_slice(&chunk.unwrap());
    }
    body
}

#[tokio::test]
async fn a_file_streams_whole_and_from_an_offset() {
    let dir = tempfile::tempdir().unwrap();
    let net = net(dir.path());
    let url = ranged().await;

    let whole = net
        .open(request(&url), Duration::from_secs(5))
        .await
        .unwrap();
    assert_eq!((whole.status, whole.start, whole.total), (200, 0, 300_000));
    assert_eq!(collect(whole).await, data());

    let mut resume = request(&url);
    resume
        .headers
        .push(("range".into(), "bytes=120000-".into()));
    let rest = net.open(resume, Duration::from_secs(5)).await.unwrap();
    assert_eq!(
        (rest.status, rest.start, rest.total),
        (206, 120_000, 300_000)
    );
    assert_eq!(collect(rest).await, data()[120_000..]);
}

#[tokio::test]
async fn a_stalled_body_ends_with_a_timeout_after_the_bytes_that_came() {
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let url = format!("http://{}/x", listener.local_addr().unwrap());
    tokio::spawn(async move {
        let mut held = Vec::new();
        while let Ok((mut socket, _)) = listener.accept().await {
            read_head(&mut socket).await;
            let head = "HTTP/1.1 200 OK\r\ncontent-length: 100000\r\n\r\n";
            let _ = socket.write_all(head.as_bytes()).await;
            let _ = socket.write_all(&[7u8; 1000]).await;
            held.push(socket);
        }
    });
    let dir = tempfile::tempdir().unwrap();
    let net = net(dir.path());

    let started = Instant::now();
    let mut opened = net
        .open(request(&url), Duration::from_millis(400))
        .await
        .unwrap();
    let first = opened.body.next().await.unwrap().unwrap();
    assert_eq!(first.len(), 1000);
    let error = opened.body.next().await.unwrap().unwrap_err();
    assert_eq!(error.kind, NetKind::Timeout);
    assert!(opened.body.next().await.is_none());
    assert!(started.elapsed() < Duration::from_secs(3));
}

#[tokio::test]
async fn dropping_the_body_closes_the_connection() {
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let url = format!("http://{}/x", listener.local_addr().unwrap());
    let closed = Arc::new(AtomicBool::new(false));
    let seen = closed.clone();
    tokio::spawn(async move {
        let (mut socket, _) = listener.accept().await.unwrap();
        read_head(&mut socket).await;
        let head = "HTTP/1.1 200 OK\r\ncontent-length: 100000000\r\n\r\n";
        let _ = socket.write_all(head.as_bytes()).await;
        let piece = [1u8; 16 * 1024];
        while socket.write_all(&piece).await.is_ok() {}
        seen.store(true, Ordering::SeqCst);
    });
    let dir = tempfile::tempdir().unwrap();
    let net = net(dir.path());

    let mut opened = net
        .open(request(&url), Duration::from_secs(5))
        .await
        .unwrap();
    opened.body.next().await.unwrap().unwrap();
    drop(opened);

    let waited = Instant::now();
    while !closed.load(Ordering::SeqCst) && waited.elapsed() < Duration::from_secs(5) {
        tokio::time::sleep(Duration::from_millis(20)).await;
    }
    assert!(closed.load(Ordering::SeqCst));
}

async fn answering(status: u16) -> String {
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let url = format!("http://{}/x", listener.local_addr().unwrap());
    tokio::spawn(async move {
        while let Ok((mut socket, _)) = listener.accept().await {
            read_head(&mut socket).await;
            let reply =
                format!("HTTP/1.1 {status} X\r\ncontent-length: 0\r\nconnection: close\r\n\r\n");
            let _ = socket.write_all(reply.as_bytes()).await;
        }
    });
    url
}

fn routed(url: &str, tier: Tier) -> FetchRequest {
    let mut asked = request(url);
    asked.route = Some(Route {
        tier,
        origin: "storage".to_string(),
        attempt: 0,
        last: true,
    });
    asked
}

#[tokio::test]
async fn a_relay_that_answers_421_is_a_transport_failure_and_a_direct_one_is_an_answer() {
    let dir = tempfile::tempdir().unwrap();
    let net = net(dir.path());
    let url = answering(421).await;

    let relay = net
        .open(routed(&url, Tier::Relay), Duration::from_secs(5))
        .await
        .err()
        .unwrap();
    assert_eq!(relay.kind, NetKind::Other);

    let direct = net
        .open(routed(&url, Tier::Direct), Duration::from_secs(5))
        .await
        .unwrap();
    assert_eq!(direct.status, 421);
}

#[tokio::test]
async fn a_refused_connection_is_a_connect_failure() {
    let dir = tempfile::tempdir().unwrap();
    let net = net(dir.path());
    let closed = {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        format!("http://{}/x", listener.local_addr().unwrap())
    };
    let error = net
        .open(request(&closed), Duration::from_secs(5))
        .await
        .err()
        .unwrap();
    assert_eq!(error.kind, NetKind::Connect);
}
