use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpListener;
use tokio::sync::oneshot;

use super::fake_relay::{self, FakeRelay, Kind, Reply};
use crate::attempt::AttemptRing;
use crate::audio_route;
use crate::dns;
use crate::edge::{self, Edge, Hop, Tier};
use crate::fetch::{self, FetchRequest, FetchResponse, Head};
use crate::pace::PaceTracker;
use crate::relay_speed::RelaySpeed;
use crate::trace::TraceState;
use crate::traced::Tracer;

const ME: &str = "https://api.scnative.dev/me";

struct Rig {
    node: FakeRelay,
    edge: Edge,
    attempts: AttemptRing,
    tracer: Tracer,
    client: wreq::Client,
}

async fn rig() -> Rig {
    let edge = Edge::default();
    let attempts = AttemptRing::new();
    let tracer = Tracer::new(
        edge.clone(),
        attempts.clone(),
        TraceState::new(),
        "test".to_string(),
    );
    Rig {
        node: fake_relay::serve(Kind::Staging).await,
        edge,
        attempts,
        tracer,
        client: wreq::Client::builder().no_proxy().build().unwrap(),
    }
}

impl Rig {
    fn pro_hop(&self) -> Hop {
        Hop {
            url: edge::through_pro(&self.node.route(), ME),
            tier: Tier::Pro,
            origin: "api".to_string(),
        }
    }

    async fn fetched(&self, hops: Vec<Hop>) -> FetchResponse {
        self.send(hops, "GET", Vec::new(), None).await
    }

    async fn post(&self, hops: Vec<Hop>, body: Vec<u8>) -> FetchResponse {
        let headers = vec![(
            "content-type".to_string(),
            "application/octet-stream".to_string(),
        )];
        self.send(hops, "POST", headers, Some(body)).await
    }

    async fn send(
        &self,
        hops: Vec<Hop>,
        method: &str,
        headers: Vec<(String, String)>,
        body: Option<Vec<u8>>,
    ) -> FetchResponse {
        let pro = self.node.pro(self.edge.clone());
        let dns = dns::build(self.edge.clone(), None, None, Vec::new());
        let request = FetchRequest {
            id: 1,
            url: ME.to_string(),
            method: method.to_string(),
            headers,
            body: body.map(Into::into),
            timeout_ms: Some(20_000),
            route: None,
            long_poll: false,
            trace: None,
        };
        let client = &self.client;
        fetch::perform_routed(
            client,
            client,
            client,
            &pro,
            &self.edge,
            &self.tracer,
            &dns,
            &PaceTracker::new(),
            hops,
            request,
        )
        .await
    }
}

async fn relay_answering(body: &'static str) -> String {
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    tokio::spawn(async move {
        while let Ok((mut socket, _)) = listener.accept().await {
            let mut head = [0u8; 2048];
            let _ = socket.read(&mut head).await;
            let reply = format!(
                "HTTP/1.1 200 OK\r\ncontent-length: {}\r\nconnection: close\r\n\r\n{body}",
                body.len()
            );
            let _ = socket.write_all(reply.as_bytes()).await;
        }
    });
    format!("http://{addr}/me")
}

#[tokio::test(flavor = "multi_thread")]
async fn a_fetch_reaches_the_pro_tier_in_process_with_its_trace() {
    let rig = rig().await;
    let headers = vec![("content-type".to_string(), "application/json".to_string())];
    rig.node.reply(Reply {
        status: 200,
        headers,
        body: b"{}".to_vec(),
    });

    let answer = rig.fetched(vec![rig.pro_hop()]).await;

    assert!(
        matches!(answer.head, Head::Answer { status: 200, .. }),
        "{:?}",
        answer.head
    );
    assert_eq!(answer.body, b"{}");
    let seen = &rig.node.seen()[0];
    assert_eq!(seen.url, ME);
    assert!(seen.header("traceparent").is_some());
    assert_eq!(seen.header("x-scd-version"), Some("test"));
    let attempt = &rig.attempts.newest_first(1)[0];
    assert_eq!((attempt.hop.as_str(), attempt.tier), ("p1", Tier::Pro));
    assert_eq!((attempt.path.as_str(), attempt.status), ("/me", 200));
}

#[tokio::test(flavor = "multi_thread")]
async fn a_failed_pro_node_falls_over_to_the_next_hop() {
    let rig = rig().await;
    rig.node.fail_opens(1);
    let relay = Hop {
        url: relay_answering("relayed").await,
        tier: Tier::Relay,
        origin: "api".to_string(),
    };

    let answer = rig.fetched(vec![rig.pro_hop(), relay]).await;

    assert!(
        matches!(answer.head, Head::Answer { status: 200, .. }),
        "{:?}",
        answer.head
    );
    assert_eq!(answer.body, b"relayed");
    let tried: Vec<(Tier, u16)> = rig
        .attempts
        .oldest_first()
        .iter()
        .map(|attempt| (attempt.tier, attempt.status))
        .collect();
    assert_eq!(tried, [(Tier::Pro, 502), (Tier::Relay, 200)]);
}

#[tokio::test(flavor = "multi_thread")]
async fn audio_streams_through_the_pro_tier_with_the_session() {
    let rig = rig().await;
    rig.node.reply(Reply {
        status: 200,
        headers: Vec::new(),
        body: b"audio".to_vec(),
    });
    let pro = rig.node.pro(rig.edge.clone());
    let speed = RelaySpeed::new(rig.edge.clone(), None);
    let hops = [rig.pro_hop()];

    let (answer, at) = audio_route::first_answer(
        &rig.client,
        &pro,
        &rig.edge,
        &rig.tracer,
        &speed,
        &hops,
        Some("s1"),
    )
    .await
    .unwrap();

    assert_eq!(at, 0);
    assert_eq!(answer.text().await.unwrap(), "audio");
    assert_eq!(rig.node.seen()[0].header("x-session-id"), Some("s1"));
}

fn binary_body(len: usize) -> Vec<u8> {
    let mut state = 0x9e37_79b9_7f4a_7c15_u64;
    let mut bytes: Vec<u8> = (0..len)
        .map(|_| {
            state ^= state << 13;
            state ^= state >> 7;
            state ^= state << 17;
            state as u8
        })
        .collect();
    if bytes.len() >= 4 {
        bytes[..4].copy_from_slice(&[0xff, 0xfe, 0x00, 0x80]);
    }
    assert!(std::str::from_utf8(&bytes).is_err());
    bytes
}

async fn echo_server() -> (String, oneshot::Receiver<Vec<u8>>) {
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    let (sent, heard) = oneshot::channel();
    tokio::spawn(async move {
        let Ok((mut socket, _)) = listener.accept().await else {
            return;
        };
        let mut raw = Vec::new();
        let mut buf = [0u8; 4096];
        let split = loop {
            if let Some(pos) = raw.windows(4).position(|w| w == b"\r\n\r\n") {
                break pos;
            }
            let Ok(read) = socket.read(&mut buf).await else {
                return;
            };
            if read == 0 {
                return;
            }
            raw.extend_from_slice(&buf[..read]);
        };
        let head = String::from_utf8_lossy(&raw[..split]);
        let content_len = head
            .lines()
            .find_map(|line| {
                let (name, value) = line.split_once(':')?;
                name.eq_ignore_ascii_case("content-length")
                    .then(|| value.trim().parse::<usize>().ok())
                    .flatten()
            })
            .unwrap_or(0);
        let mut body = raw[split + 4..].to_vec();
        while body.len() < content_len {
            let Ok(read) = socket.read(&mut buf).await else {
                break;
            };
            if read == 0 {
                break;
            }
            body.extend_from_slice(&buf[..read]);
        }
        body.truncate(content_len);
        let _ = sent.send(body.clone());
        let reply = format!(
            "HTTP/1.1 200 OK\r\ncontent-type: application/octet-stream\r\ncontent-length: {}\r\nconnection: close\r\n\r\n",
            body.len()
        );
        let _ = socket.write_all(reply.as_bytes()).await;
        let _ = socket.write_all(&body).await;
        let _ = socket.shutdown().await;
    });
    (format!("http://{addr}/me"), heard)
}

#[tokio::test(flavor = "multi_thread")]
async fn a_binary_post_under_the_stage_threshold_reaches_pro_byte_exact() {
    let rig = rig().await;
    let body = binary_body(1024);

    let answer = rig.post(vec![rig.pro_hop()], body.clone()).await;

    assert!(
        matches!(answer.head, Head::Answer { status: 200, .. }),
        "{:?}",
        answer.head
    );
    assert_eq!(answer.body, body);
    assert_eq!(rig.node.delivered(), [body]);
    assert_eq!(rig.node.stages_opened(), 0);
    assert_eq!(rig.node.seen()[0].method, "POST");
}

#[tokio::test(flavor = "multi_thread")]
async fn a_binary_post_over_the_stage_threshold_stages_through_pro_byte_exact() {
    let rig = rig().await;
    let body = binary_body(40 * 1024);

    let answer = rig.post(vec![rig.pro_hop()], body.clone()).await;

    assert!(
        matches!(answer.head, Head::Answer { status: 200, .. }),
        "{:?}",
        answer.head
    );
    assert_eq!(answer.body, body);
    assert_eq!(rig.node.delivered(), [body]);
    assert_eq!(rig.node.stages_opened(), 1);
    assert!(rig.node.parts() >= 2);
    assert_eq!(rig.node.stages_left(), 0);
}

#[tokio::test(flavor = "multi_thread")]
async fn a_binary_post_passes_direct_and_relay_hops_byte_exact() {
    let rig = rig().await;
    let body = binary_body(12 * 1024);

    for tier in [Tier::Direct, Tier::Relay] {
        let (url, heard) = echo_server().await;
        let hop = Hop {
            url,
            tier,
            origin: "api".to_string(),
        };
        let answer = rig.post(vec![hop], body.clone()).await;
        assert!(
            matches!(answer.head, Head::Answer { status: 200, .. }),
            "{tier:?}: {:?}",
            answer.head
        );
        assert_eq!(heard.await.unwrap(), body);
        assert_eq!(answer.body, body);
    }
}

#[tokio::test(flavor = "multi_thread")]
async fn a_binary_post_keeps_its_bytes_when_pro_fails_over_to_relay() {
    let rig = rig().await;
    rig.node.fail_opens(1);
    let body = binary_body(10 * 1024);
    let (url, heard) = echo_server().await;
    let relay = Hop {
        url,
        tier: Tier::Relay,
        origin: "api".to_string(),
    };

    let answer = rig.post(vec![rig.pro_hop(), relay], body.clone()).await;

    assert!(
        matches!(answer.head, Head::Answer { status: 200, .. }),
        "{:?}",
        answer.head
    );
    assert_eq!(heard.await.unwrap(), body);
    assert_eq!(answer.body, body);
}
