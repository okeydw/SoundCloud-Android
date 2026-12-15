use std::time::Duration;

use bytes::Bytes;
use futures_util::StreamExt;
use futures_util::stream::{self, BoxStream};
use wreq::Method;
use wreq::header::{CONTENT_LENGTH, CONTENT_RANGE};

use crate::attempt::Role;
use crate::edge::{self, Edge, Hop, Tier};
use crate::fail::{self, FailKind};
use crate::fetch::{self, FetchRequest, NetFailure, NetKind};
use crate::net::Net;
use crate::relay_speed::Meter;
use crate::trace;

pub type Chunks = BoxStream<'static, Result<Bytes, NetFailure>>;

pub struct Opened {
    pub status: u16,
    pub headers: Vec<(String, String)>,
    pub start: u64,
    pub total: u64,
    pub body: Chunks,
}

struct Reading {
    chunks: BoxStream<'static, Result<Bytes, wreq::Error>>,
    meter: Meter,
    edge: Edge,
    hop: Hop,
    stall: Duration,
    got: u64,
    ended: bool,
}

impl Net {
    pub async fn open(&self, request: FetchRequest, stall: Duration) -> Result<Opened, NetFailure> {
        let id = request
            .trace
            .clone()
            .filter(|id| trace::valid_trace(id))
            .unwrap_or_else(trace::new_trace);
        trace::within(id, self.open_hops(request, stall)).await
    }

    async fn open_hops(
        &self,
        request: FetchRequest,
        stall: Duration,
    ) -> Result<Opened, NetFailure> {
        let Ok(method) = Method::from_bytes(request.method.to_ascii_uppercase().as_bytes()) else {
            return Err(failure(NetKind::Other, "bad method"));
        };
        let hops = self.hops_of(&request);
        if hops.is_empty() {
            return Err(failure(NetKind::Other, "edge: no route"));
        }
        let headers = fetch::outgoing(&method, &request.headers, request.body.is_some());
        let deadline = request
            .timeout_ms
            .map(|ms| tokio::time::Instant::now() + Duration::from_millis(ms));
        let mut last = failure(NetKind::Other, "edge: no hop answered");
        for (at, hop) in hops.iter().enumerate() {
            let (builder, flight) = self.tracer().begin(
                self.media_client(),
                method.clone(),
                hop,
                Role::of_index(at),
                "open",
            );
            let mut builder = builder.headers(headers.clone());
            if let Some(body) = request.body.clone() {
                builder = builder.body(body);
            }
            let sent = self.pro().send(builder, true);
            let sent = match deadline {
                Some(until) => tokio::time::timeout_at(until, sent).await.ok(),
                None => Some(sent.await),
            };
            let response = match sent {
                None => {
                    flight.failed(FailKind::Timeout, "no answer in time");
                    self.edge().note_hop_kind(hop, false, "timeout");
                    return Err(failure(NetKind::Timeout, "no answer in time"));
                }
                Some(Err(error)) => {
                    let kind = fail::of_wreq(&error);
                    let message = error.without_uri().to_string();
                    flight.failed(kind, message.clone());
                    self.edge()
                        .note_hop_kind(hop, false, &format!("{kind:?}").to_lowercase());
                    if let Some(host) = host_of(&hop.url) {
                        self.dns().suspect(&host);
                    }
                    last = failure(fetch::net_kind(kind), message);
                    continue;
                }
                Some(Ok(response)) => response,
            };
            let status = response.status().as_u16();
            flight.answered(status, 0);
            if !self.edge().hop_ok(hop, &response) {
                last = failure(
                    NetKind::Other,
                    format!("edge: {} answered {status} (transport)", hop.tier_label()),
                );
                continue;
            }
            self.edge().note_hop(hop, true);
            return Ok(self.opened(response, hop.clone(), stall));
        }
        Err(last)
    }

    fn hops_of(&self, request: &FetchRequest) -> Vec<Hop> {
        match &request.route {
            Some(route) => vec![Hop {
                url: request.url.clone(),
                tier: route.tier,
                origin: route.origin.clone(),
            }],
            None if edge::carried(&request.url).is_some() => vec![Hop::unplanned(&request.url)],
            None => self.edge().plan(&request.url),
        }
    }

    fn opened(&self, response: wreq::Response, hop: Hop, stall: Duration) -> Opened {
        let status = response.status().as_u16();
        let headers = headers_of(&response);
        let (start, total) = span(&response, status);
        let reading = Reading {
            meter: self.relay_speed().meter(&hop),
            edge: self.edge().clone(),
            chunks: response.bytes_stream().boxed(),
            hop,
            stall,
            got: 0,
            ended: false,
        };
        Opened {
            status,
            headers,
            start,
            total,
            body: stream::unfold(reading, next).boxed(),
        }
    }
}

async fn next(mut reading: Reading) -> Option<(Result<Bytes, NetFailure>, Reading)> {
    if reading.ended {
        return None;
    }
    let waited =
        tokio::time::timeout(reading.stall, reading.meter.watch(reading.chunks.next())).await;
    let broken = match waited {
        Ok(Some(Ok(chunk))) => {
            reading.got += chunk.len() as u64;
            reading.meter.got(chunk.len());
            return Some((Ok(chunk), reading));
        }
        Ok(None) => {
            reading.meter.done();
            reading.edge.note_hop_delivered(&reading.hop, reading.got);
            return None;
        }
        Ok(Some(Err(error))) => failure(NetKind::Body, error.without_uri().to_string()),
        Err(_) => failure(NetKind::Timeout, "the body stalled"),
    };
    reading.meter.broke();
    reading.ended = true;
    if reading.hop.tier == Tier::Direct {
        reading.edge.note_hop_kind(&reading.hop, false, "body");
    }
    Some((Err(broken), reading))
}

fn failure(kind: NetKind, message: impl Into<String>) -> NetFailure {
    NetFailure {
        kind,
        message: message.into(),
    }
}

fn host_of(url: &str) -> Option<String> {
    url::Url::parse(url)
        .ok()
        .and_then(|url| url.host_str().map(str::to_string))
}

fn headers_of(response: &wreq::Response) -> Vec<(String, String)> {
    response
        .headers()
        .iter()
        .map(|(name, value)| {
            (
                name.as_str().to_string(),
                String::from_utf8_lossy(value.as_bytes()).into_owned(),
            )
        })
        .collect()
}

fn span(response: &wreq::Response, status: u16) -> (u64, u64) {
    let text = |name| {
        response
            .headers()
            .get(name)
            .and_then(|value| value.to_str().ok())
    };
    if status == 206
        && let Some((start, total)) = text(CONTENT_RANGE).and_then(content_range)
    {
        return (start, total);
    }
    let length = text(CONTENT_LENGTH)
        .and_then(|value| value.trim().parse().ok())
        .unwrap_or(0);
    (0, length)
}

fn content_range(value: &str) -> Option<(u64, u64)> {
    let rest = value.trim().strip_prefix("bytes")?.trim();
    let (range, total) = rest.split_once('/')?;
    let (start, _) = range.split_once('-')?;
    Some((start.trim().parse().ok()?, total.trim().parse().ok()?))
}

#[cfg(test)]
#[path = "open_tests.rs"]
mod tests;
