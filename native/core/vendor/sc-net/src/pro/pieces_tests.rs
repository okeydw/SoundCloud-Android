use std::sync::Arc;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::time::{Duration, Instant};

use futures_util::StreamExt;
use tokio::io::AsyncWriteExt;
use tokio::net::TcpListener;

use super::piece_size::{GROW_AFTER, MAX_PIECE, START_PIECE};
use super::tests::{pro_client, query_of, read_request_line};
use super::{Asked, ProClient};

const MIB: usize = 1024 * 1024;

struct Relay {
    node: String,
    takes: Arc<AtomicUsize>,
    biggest: Arc<AtomicUsize>,
}

fn body_of(len: usize) -> Vec<u8> {
    (0..len).map(|at| (at * 31 % 251) as u8).collect()
}

async fn relay(len: usize, per_take: Duration, cuts_over: usize) -> Relay {
    let body = Arc::new(body_of(len));
    let takes = Arc::new(AtomicUsize::new(0));
    let biggest = Arc::new(AtomicUsize::new(0));
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    let (counted, widest) = (takes.clone(), biggest.clone());
    tokio::spawn(async move {
        while let Ok((mut socket, _)) = listener.accept().await {
            let (body, counted, widest) = (body.clone(), counted.clone(), widest.clone());
            tokio::spawn(async move {
                let Some((method, target)) = read_request_line(&mut socket).await else {
                    return;
                };
                let reply = match method.as_str() {
                    "POST" => {
                        let json = format!(
                            r#"{{"id":"a","status":200,"headers":[["content-length","{}"]]}}"#,
                            body.len()
                        );
                        format!(
                            "HTTP/1.1 200 OK\r\ncontent-type: application/json\r\ncontent-length: {}\r\nconnection: close\r\n\r\n{json}",
                            json.len()
                        )
                        .into_bytes()
                    }
                    "GET" => {
                        let asked = query_of(&target);
                        let from: usize = asked["from"].parse().unwrap();
                        let max: usize = asked["max"].parse().unwrap();
                        counted.fetch_add(1, Ordering::SeqCst);
                        widest.fetch_max(max, Ordering::SeqCst);
                        tokio::time::sleep(per_take).await;
                        let bytes = &body[from..(from + max).min(body.len())];
                        let end = from + bytes.len() == body.len();
                        let head = format!(
                            "HTTP/1.1 200 OK\r\ncontent-length: {}\r\nx-pro-end: {}\r\nx-pro-total: {}\r\nconnection: close\r\n\r\n",
                            bytes.len(),
                            u8::from(end),
                            body.len()
                        );
                        let mut reply = head.into_bytes();
                        if max > cuts_over {
                            reply.extend_from_slice(&bytes[..bytes.len() / 2]);
                            let _ = socket.write_all(&reply).await;
                            return;
                        }
                        reply.extend_from_slice(bytes);
                        reply
                    }
                    _ => b"HTTP/1.1 200 OK\r\ncontent-length: 0\r\nconnection: close\r\n\r\n"
                        .to_vec(),
                };
                let _ = socket.write_all(&reply).await;
                let _ = socket.shutdown().await;
            });
        }
    });
    Relay {
        node: format!("http://{addr}"),
        takes,
        biggest,
    }
}

async fn collected(pro: &ProClient, node: &str) -> Vec<u8> {
    let asked = Asked {
        method: "GET".to_string(),
        url: "https://storage.scnative.dev/track".to_string(),
        headers: Vec::new(),
        body: None,
    };
    let mut answer = pro.fetch(node, asked).await.unwrap();
    let mut body = Vec::new();
    while let Some(piece) = answer.body.next().await {
        body.extend_from_slice(&piece.unwrap());
    }
    body
}

#[tokio::test(flavor = "multi_thread")]
async fn pieces_grow_from_the_start_size_to_the_server_cap_while_they_come_whole() {
    let pro = pro_client();
    let relay = relay(6 * MIB, Duration::from_millis(5), usize::MAX).await;
    assert_eq!(pro.piece_size(), START_PIECE);
    assert_eq!(collected(&pro, &relay.node).await, body_of(6 * MIB));
    assert_eq!(pro.piece_size(), MAX_PIECE);
    assert_eq!(relay.biggest.load(Ordering::SeqCst), MAX_PIECE);
}

#[tokio::test(flavor = "multi_thread")]
async fn growth_waits_for_a_run_of_whole_pieces_before_every_doubling() {
    let pro = pro_client();
    let relay = relay(2 * MIB, Duration::from_millis(1), usize::MAX).await;
    collected(&pro, &relay.node).await;
    let takes = relay.takes.load(Ordering::SeqCst);
    let ceiling_steps = (MAX_PIECE / START_PIECE).ilog2() as usize;
    assert!(takes >= GROW_AFTER * ceiling_steps);
}

#[tokio::test(flavor = "multi_thread")]
async fn a_link_that_cuts_big_pieces_shrinks_them_and_they_stay_small() {
    let pro = pro_client();
    let relay = relay(MIB, Duration::from_millis(1), 13 * 1024).await;
    assert_eq!(collected(&pro, &relay.node).await, body_of(MIB));
    let settled = pro.piece_size();
    assert!(settled <= 13 * 1024, "{settled}");
    assert!(settled >= 3 * 1024, "{settled}");
    let again = collected(&pro, &relay.node).await;
    assert_eq!(again, body_of(MIB));
    assert!(pro.piece_size() <= 13 * 1024);
}

#[tokio::test(flavor = "multi_thread")]
async fn a_six_megabyte_body_with_a_fixed_take_delay_moves_at_least_twice_as_fast_with_growth() {
    let delay = Duration::from_millis(150);
    let relay = relay(6 * MIB, delay, usize::MAX).await;
    let pro = pro_client();
    let started = Instant::now();
    assert_eq!(collected(&pro, &relay.node).await, body_of(6 * MIB));
    let grown = started.elapsed();
    let takes = relay.takes.load(Ordering::SeqCst);

    let small_takes = 6 * MIB / START_PIECE;
    let small_time = delay * (small_takes / 8) as u32;
    eprintln!(
        "grown: {takes} takes in {grown:?}, fixed 8 KiB would be {small_takes} takes in about {small_time:?}"
    );
    assert!(takes * 4 < small_takes);
    assert!(grown * 2 < small_time);
}
