use std::collections::HashMap;
use std::sync::Arc;
use std::time::Duration;

use bytes::Bytes;
use futures_util::StreamExt;
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::{TcpListener, TcpStream};
use tokio::sync::watch;

use super::{Answer, Asked, ProClient};
use crate::edge::Edge;

const TRACK_BYTES: usize = 300_000;
const NODE_WAIT: Duration = Duration::from_secs(8);
const LONG: Duration = Duration::from_secs(20);
const SAY: &[u8] = b"event: say\ndata: {\"text\":\"one\"}\n\n";
const KEEPALIVE: &[u8] = b": keepalive\n\n";
const DONE: &[u8] = b"event: done\ndata: {}\n\n";

pub(super) fn pro_client() -> ProClient {
    let client = wreq::Client::builder()
        .no_proxy()
        .pool_max_idle_per_host(0)
        .build()
        .unwrap();
    ProClient::from_client(client, Edge::default())
}

fn track() -> Vec<u8> {
    (0..TRACK_BYTES).map(|at| (at * 31 % 251) as u8).collect()
}

#[derive(Clone, Copy)]
struct Node {
    announces_length: bool,
    breaks_pieces_over: usize,
}

const HEALTHY: Node = Node {
    announces_length: true,
    breaks_pieces_over: usize::MAX,
};

pub(super) async fn read_request_line(socket: &mut TcpStream) -> Option<(String, String)> {
    let mut raw = Vec::new();
    let mut buf = [0u8; 4096];
    let split = loop {
        if let Some(pos) = raw.windows(4).position(|w| w == b"\r\n\r\n") {
            break pos;
        }
        let read = socket.read(&mut buf).await.ok()?;
        if read == 0 {
            return None;
        }
        raw.extend_from_slice(&buf[..read]);
    };
    let head = String::from_utf8_lossy(&raw[..split]);
    let mut lines = head.lines();
    let mut first = lines.next()?.split_whitespace();
    let method = first.next()?.to_string();
    let target = first.next()?.to_string();
    let content_len = lines
        .find_map(|line| {
            let (name, value) = line.split_once(':')?;
            name.eq_ignore_ascii_case("content-length")
                .then(|| value.trim().parse::<usize>().ok())
                .flatten()
        })
        .unwrap_or(0);
    let mut have = raw.len() - (split + 4);
    while have < content_len {
        let want = (content_len - have).min(buf.len());
        let read = socket.read(&mut buf[..want]).await.ok()?;
        if read == 0 {
            break;
        }
        have += read;
    }
    Some((method, target))
}

pub(super) fn query_of(target: &str) -> HashMap<String, String> {
    target
        .split_once('?')
        .map_or("", |(_, q)| q)
        .split('&')
        .filter_map(|pair| pair.split_once('='))
        .map(|(k, v)| (k.to_string(), v.to_string()))
        .collect()
}

async fn write_piece(socket: &mut TcpStream, node: Node, asked: HashMap<String, String>) {
    let whole = track();
    let from: usize = asked["from"].parse().unwrap();
    let max: usize = asked["max"].parse().unwrap();
    let bytes = whole[from..(from + max).min(whole.len())].to_vec();
    let end = from + bytes.len() == whole.len();
    let head = format!(
        "HTTP/1.1 200 OK\r\ncontent-length: {}\r\nx-pro-end: {}\r\nx-pro-total: {}\r\nconnection: close\r\n\r\n",
        bytes.len(),
        if end { "1" } else { "0" },
        whole.len()
    );
    let _ = socket.write_all(head.as_bytes()).await;
    if max > node.breaks_pieces_over {
        let _ = socket.write_all(&bytes[..bytes.len() / 2]).await;
        let _ = socket.flush().await;
    } else {
        let _ = socket.write_all(&bytes).await;
        let _ = socket.shutdown().await;
    }
}

async fn serving(node: Node) -> String {
    let headers = if node.announces_length {
        format!(r#"[["content-length","{TRACK_BYTES}"]]"#)
    } else {
        "[]".to_string()
    };
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    tokio::spawn(async move {
        while let Ok((mut socket, _)) = listener.accept().await {
            let headers = headers.clone();
            tokio::spawn(async move {
                let Some((method, target)) = read_request_line(&mut socket).await else {
                    return;
                };
                let path = target.split_once('?').map_or(target.as_str(), |(p, _)| p);
                match (method.as_str(), path) {
                    ("POST", "/open") => {
                        let body = format!(r#"{{"id":"answer","status":200,"headers":{headers}}}"#);
                        let reply = format!(
                            "HTTP/1.1 200 OK\r\ncontent-type: application/json\r\ncontent-length: {}\r\nconnection: close\r\n\r\n{body}",
                            body.len()
                        );
                        let _ = socket.write_all(reply.as_bytes()).await;
                    }
                    ("GET", p) if p.starts_with("/take/") => {
                        write_piece(&mut socket, node, query_of(&target)).await;
                    }
                    ("DELETE", p) if p.starts_with("/take/") => {
                        let _ = socket
                            .write_all(
                                b"HTTP/1.1 200 OK\r\ncontent-length: 0\r\nconnection: close\r\n\r\n",
                            )
                            .await;
                    }
                    _ => {
                        let _ = socket
                            .write_all(
                                b"HTTP/1.1 404 Not Found\r\ncontent-length: 0\r\nconnection: close\r\n\r\n",
                            )
                            .await;
                    }
                }
            });
        }
    });
    format!("http://{addr}")
}

#[derive(Clone, Default)]
struct Written {
    bytes: Vec<u8>,
    ended: bool,
}

#[derive(Clone)]
struct Origin(Arc<watch::Sender<Written>>);

impl Origin {
    fn open() -> Origin {
        Origin(Arc::new(watch::channel(Written::default()).0))
    }

    fn write(&self, bytes: &[u8], ended: bool) {
        self.0.send_modify(|written| {
            written.bytes.extend_from_slice(bytes);
            written.ended = ended;
        });
    }

    async fn write_piece(self, socket: &mut TcpStream, asked: HashMap<String, String>) {
        let from: usize = asked["from"].parse().unwrap();
        let max: usize = asked["max"].parse().unwrap();
        let mut watched = self.0.subscribe();
        let arrived = watched.wait_for(|written| written.bytes.len() > from || written.ended);
        let written = match tokio::time::timeout(NODE_WAIT, arrived).await {
            Ok(Ok(written)) => written.clone(),
            _ => self.0.borrow().clone(),
        };
        let bytes = written.bytes[from..(from + max).min(written.bytes.len())].to_vec();
        let last = written.ended && from + bytes.len() == written.bytes.len();
        let mut head = format!(
            "HTTP/1.1 200 OK\r\ncontent-length: {}\r\nx-pro-end: {}\r\nconnection: close\r\n",
            bytes.len(),
            if last { "1" } else { "0" }
        );
        if written.ended {
            head.push_str(&format!("x-pro-total: {}\r\n", written.bytes.len()));
        }
        head.push_str("\r\n");
        let _ = socket.write_all(head.as_bytes()).await;
        let _ = socket.write_all(&bytes).await;
    }
}

async fn streaming(origin: Origin) -> String {
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    tokio::spawn(async move {
        while let Ok((mut socket, _)) = listener.accept().await {
            let origin = origin.clone();
            tokio::spawn(async move {
                let Some((method, target)) = read_request_line(&mut socket).await else {
                    return;
                };
                let path = target.split_once('?').map_or(target.as_str(), |(p, _)| p);
                match (method.as_str(), path) {
                    ("POST", "/open") => {
                        let body = r#"{"id":"answer","status":200,"headers":[["content-type","text/event-stream"]]}"#;
                        let reply = format!(
                            "HTTP/1.1 200 OK\r\ncontent-type: application/json\r\ncontent-length: {}\r\nconnection: close\r\n\r\n{body}",
                            body.len()
                        );
                        let _ = socket.write_all(reply.as_bytes()).await;
                    }
                    ("GET", p) if p.starts_with("/take/") => {
                        origin.write_piece(&mut socket, query_of(&target)).await;
                    }
                    ("DELETE", p) if p.starts_with("/take/") => {
                        let _ = socket
                            .write_all(
                                b"HTTP/1.1 200 OK\r\ncontent-length: 0\r\nconnection: close\r\n\r\n",
                            )
                            .await;
                    }
                    _ => {}
                }
            });
        }
    });
    format!("http://{addr}")
}

fn turn() -> Asked {
    Asked {
        method: "POST".to_string(),
        url: "https://api.scnative.dev/voice/chat".to_string(),
        headers: Vec::new(),
        body: Some(b"{}".to_vec()),
    }
}

async fn next(answer: &mut Answer) -> Option<Bytes> {
    let piece = tokio::time::timeout(LONG, answer.body.next()).await;
    piece.expect("a piece in time").map(|piece| piece.unwrap())
}

fn asked() -> Asked {
    Asked {
        method: "GET".to_string(),
        url: "https://storage.scnative.dev/track".to_string(),
        headers: Vec::new(),
        body: None,
    }
}

async fn collected(pro: &ProClient, node: &str) -> Result<Vec<u8>, String> {
    let mut answer = pro.fetch(node, asked()).await?;
    let mut body = Vec::new();
    while let Some(piece) = answer.body.next().await {
        body.extend_from_slice(&piece?);
    }
    Ok(body)
}

#[tokio::test(flavor = "multi_thread")]
async fn an_answer_of_known_length_is_put_back_together() {
    let pro = pro_client();
    assert_eq!(
        collected(&pro, &serving(HEALTHY).await).await.unwrap(),
        track()
    );
}

#[tokio::test(flavor = "multi_thread")]
async fn an_answer_of_unknown_length_is_put_back_together() {
    let pro = pro_client();
    let node = Node {
        announces_length: false,
        ..HEALTHY
    };
    assert_eq!(
        collected(&pro, &serving(node).await).await.unwrap(),
        track()
    );
}

#[tokio::test(flavor = "multi_thread")]
async fn pieces_get_smaller_until_they_pass_a_link_that_cuts_big_ones() {
    let pro = pro_client();
    let node = Node {
        breaks_pieces_over: 4 * 1024,
        ..HEALTHY
    };
    assert_eq!(
        collected(&pro, &serving(node).await).await.unwrap(),
        track()
    );
    assert!(pro.piece_size() <= 4 * 1024);
}

#[tokio::test(flavor = "multi_thread")]
async fn a_node_that_refuses_to_open_is_an_error() {
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    tokio::spawn(async move {
        while let Ok((mut socket, _)) = listener.accept().await {
            tokio::spawn(async move {
                let _ = read_request_line(&mut socket).await;
                let _ = socket
                    .write_all(
                        b"HTTP/1.1 503 Service Unavailable\r\ncontent-length: 0\r\nconnection: close\r\n\r\n",
                    )
                    .await;
            });
        }
    });
    let pro = pro_client();
    assert!(pro.fetch(&format!("http://{addr}"), asked()).await.is_err());
}

#[tokio::test(flavor = "multi_thread")]
async fn an_answer_still_being_written_comes_as_it_is_written() {
    let origin = Origin::open();
    let node = streaming(origin.clone()).await;
    let pro = pro_client();
    origin.write(SAY, false);
    let mut answer = pro.fetch(&node, turn()).await.unwrap();
    assert_eq!(next(&mut answer).await.as_deref(), Some(SAY));
    origin.write(KEEPALIVE, false);
    assert_eq!(next(&mut answer).await.as_deref(), Some(KEEPALIVE));
    origin.write(DONE, true);
    assert_eq!(next(&mut answer).await.as_deref(), Some(DONE));
    assert_eq!(next(&mut answer).await, None);
}

#[tokio::test(flavor = "multi_thread")]
async fn an_answer_that_ended_stays_ended() {
    let pro = pro_client();
    let mut answer = pro.fetch(&serving(HEALTHY).await, asked()).await.unwrap();
    while answer.body.next().await.is_some() {}
    assert!(answer.body.next().await.is_none());
}
