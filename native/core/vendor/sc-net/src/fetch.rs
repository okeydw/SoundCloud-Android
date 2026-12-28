use std::future::Future;
use std::time::{Duration, Instant};

use bytes::Bytes;
use futures_util::StreamExt;
use serde::{Deserialize, Serialize};
use ts_rs::TS;
use wreq::header::{CONTENT_LENGTH, HeaderMap, HeaderName, HeaderValue};
use wreq::http2::Http2Options;
use wreq::{Method, redirect::Policy};

use crate::attempt::Role;
use crate::dns::Fallback;
use crate::edge::{self, Edge, Hop, Tier};
use crate::fail::{self, FailKind};
use crate::pace::{Pace, PaceTracker};
use crate::pro::ProClient;
use crate::trace;
use crate::traced::Tracer;

pub(crate) const CONNECT_TIMEOUT: Duration = Duration::from_secs(10);
const BODY_STALL: Duration = Duration::from_secs(10);
const PING_TIMEOUT: Duration = Duration::from_secs(5);
pub(crate) const IDLE_PER_HOST: usize = 8;
const MAX_REDIRECTS: usize = 10;
const MAX_MESSAGE: usize = 400;
const DROPPED: [&str; 3] = ["host", "content-length", "connection"];
const PINGS_GAVE_UP: &str = "keep-alive timed out";
const WEAK_BUDGET_MS: u64 = 5_000;
const FALLBACK_RESERVE_MS: u64 = 10_000;
const FOLLOW: bool = true;

#[derive(Clone, Debug, Serialize, Deserialize, TS)]
#[serde(rename_all = "camelCase")]
#[ts(rename_all = "camelCase")]
pub struct FetchRequest {
    pub id: u32,
    pub url: String,
    pub method: String,
    pub headers: Vec<(String, String)>,
    #[ts(type = "Array<number> | null")]
    pub body: Option<Bytes>,
    #[ts(type = "number | null")]
    pub timeout_ms: Option<u64>,
    pub route: Option<Route>,
    #[serde(default)]
    pub long_poll: bool,
    pub trace: Option<String>,
}

#[derive(Clone, Debug, Serialize, Deserialize, TS)]
#[serde(rename_all = "camelCase")]
#[ts(rename_all = "camelCase")]
pub struct Route {
    pub tier: Tier,
    pub origin: String,
    pub attempt: u8,
    #[serde(default)]
    pub last: bool,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "camelCase")]
#[ts(rename_all = "camelCase")]
pub enum NetKind {
    Aborted,
    Timeout,
    Dns,
    Connect,
    Tls,
    Reset,
    Body,
    Other,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "camelCase")]
#[ts(rename_all = "camelCase")]
pub struct NetFailure {
    pub kind: NetKind,
    pub message: String,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(untagged, rename_all = "camelCase")]
#[ts(untagged, rename_all = "camelCase")]
pub enum Head {
    #[serde(rename_all = "camelCase")]
    #[ts(rename_all = "camelCase")]
    Answer {
        status: u16,
        status_text: String,
        headers: Vec<(String, String)>,
        url: String,
        #[serde(default, skip_serializing_if = "std::ops::Not::not")]
        stalled: bool,
    },
    Failed {
        error: NetFailure,
    },
}

impl Head {
    pub fn failed(kind: NetKind, message: impl Into<String>) -> Self {
        let mut message = message.into();
        if message.len() > MAX_MESSAGE {
            let cut = (0..=MAX_MESSAGE)
                .rev()
                .find(|at| message.is_char_boundary(*at))
                .unwrap_or(0);
            message.truncate(cut);
        }
        Self::Failed {
            error: NetFailure { kind, message },
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct FetchResponse {
    pub head: Head,
    pub body: Vec<u8>,
}

impl FetchResponse {
    pub fn failed(kind: NetKind, message: impl Into<String>) -> Self {
        Self {
            head: Head::failed(kind, message),
            body: Vec::new(),
        }
    }

    pub fn to_frame(&self) -> Vec<u8> {
        frame(&self.head, &self.body)
    }
}

pub fn configured(builder: wreq::ClientBuilder) -> wreq::ClientBuilder {
    builder
        .redirect(Policy::limited(MAX_REDIRECTS))
        .pool_max_idle_per_host(IDLE_PER_HOST)
        .connect_timeout(CONNECT_TIMEOUT)
}

pub fn pinging(mut emulation: wreq::Emulation, pace: Pace) -> wreq::Emulation {
    if let Some(http2) = emulation.http2_options.as_mut() {
        ping(http2, pace);
    }
    emulation
}

pub(crate) fn ping(http2: &mut Http2Options, pace: Pace) {
    http2.keep_alive_interval = Some(pace.silence());
    http2.keep_alive_timeout = PING_TIMEOUT;
    http2.keep_alive_while_idle = false;
}

pub(crate) async fn perform(
    pooled: &wreq::Client,
    fresh: &wreq::Client,
    pro: &ProClient,
    tracer: &Tracer,
    dns: &Fallback,
    pace: &PaceTracker,
    request: FetchRequest,
) -> (Head, Vec<u8>) {
    let id = request
        .trace
        .clone()
        .filter(|id| trace::valid_trace(id))
        .unwrap_or_else(trace::new_trace);
    let (head, body, answered_in) =
        trace::within(id, exchange(pooled, fresh, pro, tracer, dns, &request)).await;
    if let Some(took) = answered_in {
        pace.note(took);
    }
    (head, body)
}

#[allow(clippy::too_many_arguments)]
pub(crate) async fn perform_routed(
    quick: &wreq::Client,
    patient: &wreq::Client,
    fresh: &wreq::Client,
    pro: &ProClient,
    edge: &Edge,
    tracer: &Tracer,
    dns: &Fallback,
    pace: &PaceTracker,
    hops: Vec<Hop>,
    request: FetchRequest,
) -> FetchResponse {
    if hops.is_empty() {
        return FetchResponse::failed(NetKind::Other, format!("edge: no route to {}", request.url));
    }
    let trace_id = request
        .trace
        .clone()
        .filter(|id| trace::valid_trace(id))
        .unwrap_or_else(trace::new_trace);
    let weak_budget = request.timeout_ms.is_some_and(|ms| ms < WEAK_BUDGET_MS);
    let replayable = Method::from_bytes(request.method.to_ascii_uppercase().as_bytes())
        .is_ok_and(|method| matches!(method, Method::GET | Method::HEAD));
    let deadline = request
        .timeout_ms
        .map(|ms| tokio::time::Instant::now() + Duration::from_millis(ms));
    let mut last_failure = None;

    for (index, hop) in hops.iter().enumerate() {
        let is_last = index + 1 == hops.len();
        let hop_budget = match deadline {
            Some(until) => {
                let now = tokio::time::Instant::now();
                if now >= until {
                    break;
                }
                let remaining = until.saturating_duration_since(now).as_millis() as u64;
                if remaining == 0 {
                    break;
                }
                Some(hop_budget_ms(remaining, hops.len() - index))
            }
            None => None,
        };
        let hop_request = FetchRequest {
            id: request.id,
            url: hop.url.clone(),
            method: request.method.clone(),
            headers: request.headers.clone(),
            body: request.body.clone(),
            timeout_ms: hop_budget,
            route: Some(Route {
                tier: hop.tier,
                origin: hop.origin.clone(),
                attempt: index.min(u8::MAX as usize) as u8,
                last: is_last,
            }),
            long_poll: request.long_poll,
            trace: Some(trace_id.clone()),
        };
        let pooled = match pace.now() {
            Pace::Quick => quick,
            Pace::Patient => patient,
        };
        let (head, body) = perform(pooled, fresh, pro, tracer, dns, pace, hop_request).await;
        match &head {
            Head::Answer {
                status,
                headers,
                stalled,
                ..
            } => {
                let content_type = headers
                    .iter()
                    .find(|(name, _)| name.eq_ignore_ascii_case("content-type"))
                    .map(|(_, value)| value.as_str())
                    .unwrap_or("");
                if !edge::transport_failure(hop.tier, *status, content_type) {
                    let healthy = !(*stalled && hop.tier == Tier::Direct);
                    edge.note_hop(hop, healthy);
                    if healthy {
                        edge.note_hop_delivered(hop, body.len() as u64);
                    }
                    return FetchResponse { head, body };
                }
                edge.note_hop(hop, false);
                if is_last {
                    return FetchResponse::failed(
                        NetKind::Other,
                        format!(
                            "edge: {} answered {} (transport, not the application)",
                            hop.tier_label(),
                            status
                        ),
                    );
                }
            }
            Head::Failed { error } => {
                if error.kind == NetKind::Aborted {
                    return FetchResponse { head, body };
                }
                if !(weak_budget && error.kind == NetKind::Timeout) {
                    edge.note_hop_kind(hop, false, &format!("{:?}", error.kind).to_lowercase());
                }
                if error.kind == NetKind::Body && !replayable {
                    return FetchResponse { head, body };
                }
                last_failure = Some(FetchResponse { head, body });
            }
        }
    }

    last_failure.unwrap_or_else(|| {
        FetchResponse::failed(
            NetKind::Timeout,
            "edge: budget exhausted before any hop answered",
        )
    })
}

fn hop_budget_ms(remaining: u64, hops_left: usize) -> u64 {
    if hops_left <= 1 {
        return remaining;
    }
    let reserve = FALLBACK_RESERVE_MS.min(remaining / 3);
    remaining.saturating_sub(reserve).max(1)
}

async fn exchange(
    pooled: &wreq::Client,
    fresh: &wreq::Client,
    pro: &ProClient,
    tracer: &Tracer,
    dns: &Fallback,
    request: &FetchRequest,
) -> (Head, Vec<u8>, Option<Duration>) {
    let deadline = request
        .timeout_ms
        .map(|ms| tokio::time::Instant::now() + Duration::from_millis(ms));
    let Ok(method) = Method::from_bytes(request.method.to_ascii_uppercase().as_bytes()) else {
        return (Head::failed(NetKind::Other, "bad method"), Vec::new(), None);
    };
    let headers = outgoing(&method, &request.headers, request.body.is_some());
    let follow = !headers.contains_key("x-session-id") && FOLLOW;
    let replayable = matches!(method, Method::GET | Method::HEAD)
        && request.route.as_ref().is_none_or(|route| route.last);
    let hop = Hop {
        url: request.url.clone(),
        tier: request
            .route
            .as_ref()
            .map_or(Tier::Direct, |route| route.tier),
        origin: request
            .route
            .as_ref()
            .map_or_else(String::new, |route| route.origin.clone()),
    };
    let role = Role::of_index(
        request
            .route
            .as_ref()
            .map_or(0, |route| usize::from(route.attempt)),
    );
    let mut stalled = false;
    let (response, flight, answered_in) = loop {
        let client = if stalled { fresh } else { pooled };
        let asked = Instant::now();
        let (builder, flight) = tracer.begin(client, method.clone(), &hop, role, "api");
        let flight = if request.long_poll {
            flight.unrecorded()
        } else {
            flight
        };
        let mut builder = builder.headers(headers.clone());
        if !follow {
            builder = builder.redirect(Policy::none());
        }
        if let Some(body) = request.body.clone() {
            builder = builder.body(body);
        }
        match within(deadline, pro.send(builder, follow)).await {
            None => {
                suspect(dns, request);
                flight.failed(FailKind::Timeout, "no answer in time");
                return (
                    Head::failed(NetKind::Timeout, "no answer in time"),
                    Vec::new(),
                    None,
                );
            }
            Some(Err(error)) if replayable && !stalled && dropped_by_pings(&error) => {
                flight.failed(FailKind::Timeout, PINGS_GAVE_UP);
                stalled = true;
            }
            Some(Err(error)) => {
                suspect(dns, request);
                let text = described(&error);
                let kind = fail::of_wreq(&error);
                flight.failed(kind, text.clone());
                return (Head::failed(net_kind(kind), text), Vec::new(), None);
            }
            Some(Ok(response)) => {
                let measured = !stalled && !request.long_poll;
                break (response, flight, measured.then(|| asked.elapsed()));
            }
        }
    };
    let status = response.status();
    let head = Head::Answer {
        status: status.as_u16(),
        status_text: status.canonical_reason().unwrap_or_default().to_string(),
        headers: incoming(response.headers()),
        url: response.uri().to_string(),
        stalled,
    };
    match read_body(response, deadline).await {
        Ok(body) => {
            flight.answered(status.as_u16(), body.len() as u64);
            (head, body, answered_in)
        }
        Err(message) => {
            flight.cut(FailKind::Body, message.clone(), status.as_u16());
            (
                Head::failed(NetKind::Body, message),
                Vec::new(),
                answered_in,
            )
        }
    }
}

const MAX_BODY_BYTES: usize = 32 * 1024 * 1024;

async fn read_body(
    response: wreq::Response,
    deadline: Option<tokio::time::Instant>,
) -> Result<Vec<u8>, String> {
    let mut body = Vec::new();
    let mut chunks = std::pin::pin!(response.bytes_stream());
    loop {
        let stall_at = tokio::time::Instant::now() + BODY_STALL;
        let until = deadline.map_or(stall_at, |at| at.min(stall_at));
        match tokio::time::timeout_at(until, chunks.next()).await {
            Err(_) if until < stall_at => {
                return Err("timed out while reading the body".to_string());
            }
            Err(_) => return Err("the body stalled".to_string()),
            Ok(Some(Err(error))) => return Err(described(&error)),
            Ok(None) => return Ok(body),
            Ok(Some(Ok(chunk))) => {
                if body.len().saturating_add(chunk.len()) > MAX_BODY_BYTES {
                    return Err("response body exceeded size limit".to_string());
                }
                body.extend_from_slice(&chunk);
            }
        }
    }
}

async fn within<F: Future>(deadline: Option<tokio::time::Instant>, work: F) -> Option<F::Output> {
    match deadline {
        Some(at) => tokio::time::timeout_at(at, work).await.ok(),
        None => Some(work.await),
    }
}

fn suspect(dns: &Fallback, request: &FetchRequest) {
    if let Some(host) = host_of(&request.url) {
        dns.suspect(&host);
    }
}

fn host_of(url: &str) -> Option<String> {
    url::Url::parse(url)
        .ok()
        .and_then(|url| url.host_str().map(str::to_string))
}

pub fn outgoing(method: &Method, headers: &[(String, String)], has_body: bool) -> HeaderMap {
    let mut map = HeaderMap::new();
    for (name, value) in headers {
        if DROPPED
            .iter()
            .any(|dropped| name.eq_ignore_ascii_case(dropped))
        {
            continue;
        }
        if let (Ok(name), Ok(value)) = (
            HeaderName::from_bytes(name.as_bytes()),
            HeaderValue::from_str(value),
        ) {
            map.append(name, value);
        }
    }
    if !has_body && matches!(*method, Method::POST | Method::PUT) {
        map.insert(CONTENT_LENGTH, HeaderValue::from_static("0"));
    }
    map
}

fn incoming(headers: &HeaderMap) -> Vec<(String, String)> {
    headers
        .iter()
        .map(|(name, value)| {
            (
                name.as_str().to_string(),
                String::from_utf8_lossy(value.as_bytes()).into_owned(),
            )
        })
        .collect()
}

pub fn net_kind(kind: FailKind) -> NetKind {
    match kind {
        FailKind::Dns | FailKind::DnsBogus => NetKind::Dns,
        FailKind::Timeout => NetKind::Timeout,
        FailKind::Refused | FailKind::Unreachable => NetKind::Connect,
        FailKind::Reset | FailKind::Closed => NetKind::Reset,
        FailKind::TlsCert | FailKind::Tls => NetKind::Tls,
        FailKind::Body => NetKind::Body,
        FailKind::Status | FailKind::Other => NetKind::Other,
    }
}

fn dropped_by_pings(error: &wreq::Error) -> bool {
    let mut cause = std::error::Error::source(error);
    while let Some(current) = cause {
        if current.to_string().contains(PINGS_GAVE_UP) {
            return true;
        }
        cause = current.source();
    }
    false
}

fn described(error: &wreq::Error) -> String {
    let mut text = error.to_string();
    if let Some(uri) = error.uri() {
        text = text.replace(&format!(" for uri ({uri})"), "");
    }
    let mut cause = std::error::Error::source(error);
    while let Some(current) = cause {
        let part = current.to_string();
        if !text.contains(&part) {
            text.push_str(": ");
            text.push_str(&part);
        }
        cause = current.source();
    }
    text
}

pub fn frame(head: &Head, body: &[u8]) -> Vec<u8> {
    let json = serde_json::to_vec(head).unwrap_or_else(|_| b"{}".to_vec());
    let mut out = Vec::with_capacity(4 + json.len() + body.len());
    out.extend_from_slice(&(json.len() as u32).to_be_bytes());
    out.extend_from_slice(&json);
    out.extend_from_slice(body);
    out
}

#[cfg(test)]
#[path = "fetch_tests.rs"]
mod tests;

#[cfg(test)]
#[path = "fetch_h2_tests.rs"]
mod h2_tests;

#[cfg(all(test, target_os = "linux"))]
#[path = "nodelay_tests.rs"]
mod nodelay_tests;
