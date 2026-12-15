use std::time::Duration;

use futures_util::stream::{FuturesUnordered, StreamExt};
use wreq::redirect::Policy;
use wreq::{Client, Method, Response, StatusCode};

use crate::attempt::Role;
use crate::edge::{Edge, Hop};
use crate::pro::ProClient;
use crate::relay_speed::RelaySpeed;
use crate::traced::{Flight, Tracer};

const HEDGE_DELAY: Duration = Duration::from_millis(300);
const ROUTE_SILENCE: Duration = Duration::from_secs(15);
const SOURCE: &str = "audio";
const FOLLOW: bool = false;

pub async fn get_without_redirects(
    client: &Client,
    pro: &ProClient,
    edge: &Edge,
    tracer: &Tracer,
    speed: &RelaySpeed,
    url: &str,
    session_id: Option<&str>,
) -> Result<(Response, Hop), String> {
    let mut hops = edge.audio_plan(url);
    let (response, at) = get_from_hops(
        client,
        pro,
        edge,
        tracer,
        speed,
        &hops,
        session_id,
        HEDGE_DELAY,
        Some(Policy::none()),
    )
    .await?;
    Ok((response, hops.swap_remove(at)))
}

pub async fn get_in_order(
    client: &Client,
    pro: &ProClient,
    edge: &Edge,
    tracer: &Tracer,
    speed: &RelaySpeed,
    url: &str,
    session_id: Option<&str>,
) -> Result<(Response, Hop), String> {
    let mut hops = edge.audio_plan(url);
    let (response, at) = first_answer(client, pro, edge, tracer, speed, &hops, session_id).await?;
    Ok((response, hops.swap_remove(at)))
}

pub async fn first_answer(
    client: &Client,
    pro: &ProClient,
    edge: &Edge,
    tracer: &Tracer,
    speed: &RelaySpeed,
    hops: &[Hop],
    session_id: Option<&str>,
) -> Result<(Response, usize), String> {
    get_from_hops(
        client,
        pro,
        edge,
        tracer,
        speed,
        hops,
        session_id,
        ROUTE_SILENCE,
        None,
    )
    .await
}

#[allow(clippy::too_many_arguments)]
async fn get_from_hops(
    client: &Client,
    pro: &ProClient,
    edge: &Edge,
    tracer: &Tracer,
    speed: &RelaySpeed,
    hops: &[Hop],
    session_id: Option<&str>,
    hedge_after: Duration,
    redirects: Option<Policy>,
) -> Result<(Response, usize), String> {
    let send = |at: usize, role: Role| {
        let (mut request, flight) = tracer.begin(client, Method::GET, &hops[at], role, SOURCE);
        if let Some(session_id) = session_id {
            request = request.header("x-session-id", session_id);
        }
        if let Some(policy) = redirects.clone() {
            request = request.redirect(policy);
        }
        async move {
            let result = pro.send(request, FOLLOW).await;
            (at, flight, result)
        }
    };

    let mut attempts = FuturesUnordered::new();
    let mut errors = Vec::new();
    let mut next = 0;
    while next < hops.len() || !attempts.is_empty() {
        if attempts.is_empty() {
            attempts.push(send(next, Role::of_index(next)));
            next += 1;
        }
        tokio::select! {
            Some((at, flight, result)) = attempts.next() => {
                if let Some(response) = settle(edge, speed, &hops[at], flight, result, session_id, &mut errors) {
                    return Ok((response, at));
                }
            }
            () = tokio::time::sleep(hedge_after), if next < hops.len() => {
                attempts.push(send(next, Role::Hedge));
                next += 1;
            }
        }
    }
    Err(route_error(errors))
}

fn settle(
    edge: &Edge,
    speed: &RelaySpeed,
    hop: &Hop,
    flight: Flight,
    result: Result<Response, wreq::Error>,
    session_id: Option<&str>,
    errors: &mut Vec<String>,
) -> Option<Response> {
    match &result {
        Ok(response) => flight.answered(response.status().as_u16(), 0),
        Err(error) => {
            flight.broke(error);
        }
    }
    match result {
        Ok(response) if edge.hop_ok(hop, &response) => {
            edge.note_hop(hop, true);
            if response.status() == StatusCode::UNAUTHORIZED {
                let sent = match session_id {
                    Some(id) => format!(
                        "{} chars, uuid {}",
                        id.len(),
                        uuid::Uuid::parse_str(id).is_ok()
                    ),
                    None => "none".to_string(),
                };
                tracing::warn!(
                    "[audio] 401 from {} via {}, session id sent: {sent}",
                    hop.origin,
                    hop.tier_label()
                );
            }
            Some(response)
        }
        Ok(response) => {
            errors.push(format!("{}: HTTP {}", hop.tier_label(), response.status()));
            None
        }
        Err(error) => {
            edge.note_hop(hop, false);
            speed.failed(hop);
            errors.push(format!("{}: {error}", hop.tier_label()));
            None
        }
    }
}

fn route_error(errors: Vec<String>) -> String {
    if errors.is_empty() {
        "no audio route".to_string()
    } else {
        errors.join("; ")
    }
}

#[cfg(test)]
mod tests {
    use std::sync::Arc;
    use std::sync::atomic::{AtomicUsize, Ordering};
    use std::time::{Duration, Instant};

    use tokio::io::{AsyncReadExt, AsyncWriteExt};
    use tokio::net::TcpListener;
    use wreq::redirect::Policy;

    use super::{ROUTE_SILENCE, first_answer, get_from_hops};
    use crate::attempt::{AttemptRing, Role};
    use crate::edge::{Edge, Hop, Tier};
    use crate::pro::ProClient;
    use crate::relay_speed::RelaySpeed;
    use crate::trace::TraceState;
    use crate::traced::Tracer;

    fn deps() -> (Edge, AttemptRing, Tracer, RelaySpeed, ProClient) {
        let edge = Edge::default();
        let attempts = AttemptRing::new();
        let tracer = Tracer::new(
            edge.clone(),
            attempts.clone(),
            TraceState::new(),
            "test".to_string(),
        );
        let speed = RelaySpeed::new(edge.clone(), None);
        let pro = ProClient::from_client(test_client(), edge.clone());
        (edge, attempts, tracer, speed, pro)
    }

    fn hop(url: String, tier: Tier) -> Hop {
        Hop {
            url,
            tier,
            origin: String::new(),
        }
    }

    async fn read_head(socket: &mut tokio::net::TcpStream) {
        let mut raw = Vec::new();
        let mut buf = [0u8; 1024];
        while !raw.windows(4).any(|w| w == b"\r\n\r\n") {
            let read = socket.read(&mut buf).await.unwrap_or(0);
            if read == 0 {
                break;
            }
            raw.extend_from_slice(&buf[..read]);
        }
    }

    async fn serve_http(
        delay: Duration,
        response: String,
        counter: Option<Arc<AtomicUsize>>,
    ) -> String {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        tokio::spawn(async move {
            while let Ok((mut socket, _)) = listener.accept().await {
                let response = response.clone();
                let counter = counter.clone();
                tokio::spawn(async move {
                    read_head(&mut socket).await;
                    if let Some(counter) = counter {
                        counter.fetch_add(1, Ordering::SeqCst);
                    }
                    if !delay.is_zero() {
                        tokio::time::sleep(delay).await;
                    }
                    let _ = socket.write_all(response.as_bytes()).await;
                });
            }
        });
        format!("http://{addr}")
    }

    async fn answering(body: &'static str) -> String {
        let response = format!(
            "HTTP/1.1 200 OK\r\ncontent-length: {}\r\nconnection: close\r\n\r\n{body}",
            body.len()
        );
        serve_http(Duration::ZERO, response, None).await
    }

    async fn slow_answering(delay: Duration, body: &'static str) -> String {
        let response = format!(
            "HTTP/1.1 200 OK\r\ncontent-length: {}\r\nconnection: close\r\n\r\n{body}",
            body.len()
        );
        serve_http(delay, response, None).await
    }

    async fn silent() -> String {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        tokio::spawn(async move {
            let mut held = Vec::new();
            while let Ok((socket, _)) = listener.accept().await {
                held.push(socket);
            }
        });
        format!("http://{addr}")
    }

    fn test_client() -> wreq::Client {
        wreq::Client::builder().no_proxy().build().unwrap()
    }

    #[tokio::test]
    async fn hedge_uses_fast_alternate_without_waiting_for_slow_headers() {
        let (edge, _, tracer, speed, pro) = deps();
        let slow = slow_answering(Duration::from_secs(2), "slow").await;
        let hops = vec![
            hop(slow, Tier::Direct),
            hop(answering("fast").await, Tier::Relay),
        ];
        let started = Instant::now();
        let (response, at) = get_from_hops(
            &test_client(),
            &pro,
            &edge,
            &tracer,
            &speed,
            &hops,
            None,
            Duration::from_millis(40),
            Some(Policy::none()),
        )
        .await
        .unwrap();

        assert_eq!(hops[at].tier, Tier::Relay);
        assert_eq!(response.text().await.unwrap(), "fast");
        assert!(started.elapsed() < Duration::from_secs(1));
    }

    #[tokio::test]
    async fn a_ticket_redirect_is_handed_back_instead_of_followed() {
        let (edge, _, tracer, speed, pro) = deps();
        let ticket = "http://127.0.0.1:9/stream/urn?ticket=signed";
        let response = format!(
            "HTTP/1.1 307 Temporary Redirect\r\nlocation: {ticket}\r\ncontent-length: 0\r\nconnection: close\r\n\r\n"
        );
        let api = serve_http(Duration::ZERO, response, None).await;

        let hops = vec![hop(api, Tier::Direct)];
        let (response, _) = get_from_hops(
            &test_client(),
            &pro,
            &edge,
            &tracer,
            &speed,
            &hops,
            None,
            Duration::from_millis(40),
            Some(Policy::none()),
        )
        .await
        .unwrap();

        assert_eq!(response.status().as_u16(), 307);
        assert_eq!(response.headers()["location"], ticket);
    }

    #[tokio::test]
    async fn a_slow_stream_is_waited_for_instead_of_asked_twice() {
        let (edge, _, tracer, speed, pro) = deps();
        let slow = slow_answering(Duration::from_millis(600), "slow").await;

        let relay_calls = Arc::new(AtomicUsize::new(0));
        let relay = serve_http(
            Duration::ZERO,
            "HTTP/1.1 200 OK\r\ncontent-length: 5\r\nconnection: close\r\n\r\nrelay".to_string(),
            Some(relay_calls.clone()),
        )
        .await;

        let hops = vec![hop(slow, Tier::Direct), hop(relay, Tier::Relay)];
        let (response, at) =
            first_answer(&test_client(), &pro, &edge, &tracer, &speed, &hops, None)
                .await
                .unwrap();

        assert_eq!(hops[at].tier, Tier::Direct);
        assert_eq!(response.text().await.unwrap(), "slow");
        assert_eq!(relay_calls.load(Ordering::SeqCst), 0);
    }

    #[tokio::test]
    async fn the_relay_is_asked_at_once_when_the_direct_route_cannot_connect() {
        let (edge, _, tracer, speed, pro) = deps();
        let hops = vec![
            hop("http://127.0.0.1:9".to_string(), Tier::Direct),
            hop(answering("relay").await, Tier::Relay),
        ];
        let started = Instant::now();
        let (response, at) =
            first_answer(&test_client(), &pro, &edge, &tracer, &speed, &hops, None)
                .await
                .unwrap();

        assert_eq!(hops[at].tier, Tier::Relay);
        assert_eq!(response.text().await.unwrap(), "relay");
        assert!(started.elapsed() < ROUTE_SILENCE / 2);
    }

    #[tokio::test]
    async fn a_route_that_connects_and_stays_silent_is_hedged_by_the_next() {
        let (edge, _, tracer, speed, pro) = deps();
        let silence = Duration::from_millis(300);
        let hops = vec![
            hop(silent().await, Tier::Direct),
            hop(answering("relay").await, Tier::Relay),
        ];
        let started = Instant::now();
        let (response, at) = get_from_hops(
            &test_client(),
            &pro,
            &edge,
            &tracer,
            &speed,
            &hops,
            None,
            silence,
            None,
        )
        .await
        .unwrap();

        assert_eq!(hops[at].tier, Tier::Relay);
        assert_eq!(response.text().await.unwrap(), "relay");
        assert!(started.elapsed() >= silence);
        assert!(started.elapsed() < silence * 4);
    }

    #[tokio::test]
    async fn a_hedge_winner_is_recorded_as_hedge() {
        let (edge, attempts, tracer, speed, pro) = deps();
        let origin = "hedge-recorded.scnative.dev";
        let slow = slow_answering(Duration::from_secs(2), "slow").await;
        let routed = |url: String, tier: Tier| Hop {
            url,
            tier,
            origin: origin.to_string(),
        };
        let hops = vec![
            routed(slow, Tier::Direct),
            routed(answering("fast").await, Tier::Relay),
        ];
        get_from_hops(
            &test_client(),
            &pro,
            &edge,
            &tracer,
            &speed,
            &hops,
            None,
            Duration::from_millis(40),
            None,
        )
        .await
        .unwrap();

        let events: Vec<_> = attempts
            .recent_paths(100)
            .into_iter()
            .filter(|event| event.origin == origin)
            .collect();
        assert_eq!(events.len(), 1, "{events:?}");
        assert_eq!(events[0].role, Role::Hedge);
        assert_eq!(events[0].tier, Tier::Relay);
        assert!(events[0].ok);
        assert_eq!(events[0].source, "audio");
    }
}
