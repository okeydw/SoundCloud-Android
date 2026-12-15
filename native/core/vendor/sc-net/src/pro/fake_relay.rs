mod answers;
mod stage;

use std::collections::{HashMap, VecDeque};
use std::net::SocketAddr;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use serde::Deserialize;
use serde_json::Value;
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::{TcpListener, TcpStream};

use answers::{Opening, opened, piece};
use stage::Stage;

use super::ProClient;
use crate::edge::{self, Edge};

const FORGOTTEN: usize = 1024;
const NODE: &str = "p1.pro.scnative.dev";

type Shared = Arc<Mutex<Relay>>;

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Kind {
    Staging,
    Old,
    ForgetsOnce,
    RefusesOpen,
    Vanishes,
    #[allow(dead_code)]
    Forwards,
}

#[derive(Deserialize)]
struct Size {
    size: usize,
}

pub struct Reply {
    pub status: u16,
    pub headers: Vec<(String, String)>,
    pub body: Vec<u8>,
}

#[derive(Clone)]
pub struct Seen {
    pub method: String,
    pub url: String,
    pub headers: Vec<(String, String)>,
}

impl Seen {
    pub fn header(&self, name: &str) -> Option<&str> {
        self.headers
            .iter()
            .find(|(seen, _)| seen.eq_ignore_ascii_case(name))
            .map(|(_, value)| value.as_str())
    }
}

#[derive(Default)]
struct Relay {
    stages: HashMap<String, Stage>,
    answers: HashMap<String, Vec<u8>>,
    delivered: Vec<Vec<u8>>,
    seen: Vec<Seen>,
    replies: VecDeque<Reply>,
    stages_opened: usize,
    opens: usize,
    parts: usize,
    forgot: bool,
    on_part: Option<Box<dyn FnOnce() + Send>>,
    idle: Option<Duration>,
    failing_opens: usize,
    stage_refusal: Option<u16>,
}

impl Relay {
    fn sweep(&mut self) {
        if let Some(idle) = self.idle {
            self.stages
                .retain(|_, stage| stage.touched.elapsed() < idle);
        }
    }

    fn stage(&mut self, id: &str) -> Option<&mut Stage> {
        self.sweep();
        let stage = self.stages.get_mut(id)?;
        stage.touched = Instant::now();
        Some(stage)
    }

    fn take(&mut self, id: &str, kind: Kind) -> Result<Vec<u8>, u16> {
        let forget = kind == Kind::ForgetsOnce && !self.forgot;
        let stage = self.stage(id).ok_or(404u16)?;
        if forget {
            stage.forget(FORGOTTEN);
        }
        self.forgot |= forget;
        let stage = self.stages.get(id).ok_or(404u16)?;
        if !stage.missing().is_empty() {
            return Err(409);
        }
        self.stages.remove(id).map(|stage| stage.bytes).ok_or(404)
    }
}

pub struct FakeRelay {
    pub url: String,
    relay: Shared,
}

impl FakeRelay {
    fn read<T>(&self, read: impl FnOnce(&Relay) -> T) -> T {
        read(&self.relay.lock().unwrap())
    }

    pub fn delivered(&self) -> Vec<Vec<u8>> {
        self.read(|relay| relay.delivered.clone())
    }

    pub fn seen(&self) -> Vec<Seen> {
        self.read(|relay| relay.seen.clone())
    }

    pub fn reply(&self, reply: Reply) {
        self.relay.lock().unwrap().replies.push_back(reply);
    }

    pub fn route(&self) -> String {
        edge::pro_route(&format!("http://{NODE}:{}", self.addr().port()))
    }

    pub fn pro(&self, edge: Edge) -> ProClient {
        let client = wreq::Client::builder()
            .no_proxy()
            .resolve(NODE, self.addr())
            .pool_max_idle_per_host(0)
            .build()
            .unwrap();
        ProClient::from_client(client, edge)
    }

    fn addr(&self) -> SocketAddr {
        self.url.trim_start_matches("http://").parse().unwrap()
    }

    pub fn stages_opened(&self) -> usize {
        self.read(|relay| relay.stages_opened)
    }

    pub fn stages_left(&self) -> usize {
        self.read(|relay| relay.stages.len())
    }

    pub fn opens(&self) -> usize {
        self.read(|relay| relay.opens)
    }

    pub fn parts(&self) -> usize {
        self.read(|relay| relay.parts)
    }

    pub fn idle(&self, idle: Duration) {
        self.relay.lock().unwrap().idle = Some(idle);
    }

    pub fn fail_opens(&self, count: usize) {
        self.relay.lock().unwrap().failing_opens = count;
    }

    pub fn on_first_part(&self, hook: impl FnOnce() + Send + 'static) {
        self.relay.lock().unwrap().on_part = Some(Box::new(hook));
    }

    pub fn refuse_stages(&self, status: u16) {
        self.relay.lock().unwrap().stage_refusal = Some(status);
    }
}

pub async fn serve(kind: Kind) -> FakeRelay {
    let relay = Shared::default();
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    let shared = relay.clone();
    tokio::spawn(async move {
        while let Ok((socket, _)) = listener.accept().await {
            let shared = shared.clone();
            tokio::spawn(handle(socket, shared, kind));
        }
    });
    FakeRelay {
        url: format!("http://{addr}"),
        relay,
    }
}

async fn handle(mut socket: TcpStream, relay: Shared, kind: Kind) {
    let Some((method, target, content_len, leftover)) = read_head(&mut socket).await else {
        return;
    };
    let (path, query) = split_target(&target);
    let reply = match (method.as_str(), path) {
        ("POST", "/stage") => {
            let body = read_body(&mut socket, leftover, content_len).await;
            match serde_json::from_slice::<Size>(&body) {
                Ok(asked) => create(&relay, kind, asked.size),
                Err(_) => empty(400),
            }
        }
        ("PUT", p) if p.starts_with("/stage/") => {
            let id = p.trim_start_matches("/stage/").to_string();
            put(&mut socket, relay, kind, id, query, leftover, content_len).await
        }
        ("GET", p) if p.starts_with("/stage/") => {
            let id = p.trim_start_matches("/stage/");
            status(&relay, id)
        }
        ("DELETE", p) if p.starts_with("/stage/") => {
            let id = p.trim_start_matches("/stage/");
            relay.lock().unwrap().stages.remove(id);
            empty(204)
        }
        ("POST", "/open") => {
            let body = read_body(&mut socket, leftover, content_len).await;
            match serde_json::from_slice::<Opening>(&body) {
                Ok(asked) => opened(relay, kind, asked).await,
                Err(_) => empty(400),
            }
        }
        ("GET", p) if p.starts_with("/take/") => {
            let id = p.trim_start_matches("/take/");
            piece(&relay, id, &query)
        }
        ("DELETE", p) if p.starts_with("/take/") => empty(200),
        _ => empty(404),
    };
    write_reply(&mut socket, reply).await;
}

async fn read_head(socket: &mut TcpStream) -> Option<(String, String, usize, Vec<u8>)> {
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
    let leftover = raw[split + 4..].to_vec();
    Some((method, target, content_len, leftover))
}

async fn read_body(socket: &mut TcpStream, mut body: Vec<u8>, content_len: usize) -> Vec<u8> {
    let mut buf = [0u8; 4096];
    while body.len() < content_len {
        let want = (content_len - body.len()).min(buf.len());
        let Ok(read) = socket.read(&mut buf[..want]).await else {
            break;
        };
        if read == 0 {
            break;
        }
        body.extend_from_slice(&buf[..read]);
    }
    body.truncate(content_len);
    body
}

fn split_target(target: &str) -> (&str, HashMap<String, String>) {
    let (path, raw_query) = target.split_once('?').unwrap_or((target, ""));
    let query = raw_query
        .split('&')
        .filter_map(|pair| pair.split_once('='))
        .map(|(k, v)| (k.to_string(), v.to_string()))
        .collect();
    (path, query)
}

async fn write_reply(socket: &mut TcpStream, reply: Reply) {
    let mut head = format!(
        "HTTP/1.1 {} OK\r\ncontent-length: {}\r\nconnection: close\r\n",
        reply.status,
        reply.body.len()
    );
    for (name, value) in &reply.headers {
        head.push_str(&format!("{name}: {value}\r\n"));
    }
    head.push_str("\r\n");
    let _ = socket.write_all(head.as_bytes()).await;
    let _ = socket.write_all(&reply.body).await;
    let _ = socket.shutdown().await;
}

fn create(relay: &Shared, kind: Kind, size: usize) -> Reply {
    if kind == Kind::Old {
        return empty(404);
    }
    let mut relay = relay.lock().unwrap();
    if let Some(status) = relay.stage_refusal {
        return empty(status);
    }
    relay.sweep();
    relay.stages_opened += 1;
    let id = format!("stage-{}", relay.stages_opened);
    let stage = Stage::new(size);
    let answer = stage.answer(&id);
    relay.stages.insert(id, stage);
    json_reply(answer)
}

async fn put(
    socket: &mut TcpStream,
    relay: Shared,
    kind: Kind,
    id: String,
    query: HashMap<String, String>,
    leftover: Vec<u8>,
    content_len: usize,
) -> Reply {
    if kind == Kind::Old {
        return empty(404);
    }
    if kind == Kind::Vanishes {
        relay.lock().unwrap().stages.clear();
    }
    let hook = {
        let mut relay = relay.lock().unwrap();
        relay.parts += 1;
        relay.on_part.take()
    };
    if let Some(hook) = hook {
        hook();
    }
    let mut at: usize = query.get("at").and_then(|at| at.parse().ok()).unwrap_or(0);
    let mut remaining = content_len;
    if !leftover.is_empty() {
        let take = leftover.len().min(remaining);
        if let Some(reply) = write_chunk(&relay, &id, at, &leftover[..take]) {
            return reply;
        }
        at += take;
        remaining -= take;
    }
    let mut buf = [0u8; 4096];
    while remaining > 0 {
        let want = remaining.min(buf.len());
        let read = match socket.read(&mut buf[..want]).await {
            Ok(0) | Err(_) => return empty(400),
            Ok(read) => read,
        };
        if let Some(reply) = write_chunk(&relay, &id, at, &buf[..read]) {
            return reply;
        }
        at += read;
        remaining -= read;
    }
    status(&relay, &id)
}

fn write_chunk(relay: &Shared, id: &str, at: usize, bytes: &[u8]) -> Option<Reply> {
    let mut relay = relay.lock().unwrap();
    let Some(stage) = relay.stage(id) else {
        return Some(empty(404));
    };
    if at + bytes.len() > stage.bytes.len() {
        return Some(empty(413));
    }
    stage.write(at, bytes);
    None
}

fn status(relay: &Shared, id: &str) -> Reply {
    match relay.lock().unwrap().stage(id) {
        Some(stage) => json_reply(stage.answer(id)),
        None => empty(404),
    }
}

fn json_reply(value: Value) -> Reply {
    Reply {
        status: 200,
        headers: vec![("content-type".to_string(), "application/json".to_string())],
        body: value.to_string().into_bytes(),
    }
}

fn empty(status: u16) -> Reply {
    Reply {
        status,
        headers: Vec::new(),
        body: Vec::new(),
    }
}
