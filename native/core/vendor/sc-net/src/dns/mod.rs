mod cache;
mod distrust;
pub mod doh;
mod fallback;
mod wire;

#[cfg(test)]
mod tests;

use std::error::Error;
use std::fmt;
use std::io;
use std::net::IpAddr;
use std::sync::Arc;
use std::time::Duration;

use futures_util::future::{BoxFuture, FutureExt};
use tokio::runtime::Handle;

use self::doh::{DohAnswer, DohClient};
pub use self::fallback::Fallback;
pub use self::wire::{garbage, tunnelled};
use crate::edge::Edge;
use crate::fail::{Fail, FailKind};

const SYSTEM_BUDGET: Duration = Duration::from_secs(2);
const OUR_ZONES: [&str; 2] = ["scnative.dev", "getsoundcloud.app"];
const LOCAL_SUFFIXES: [&str; 5] = [".localhost", ".local", ".lan", ".internal", ".home.arpa"];
const NOT_FOUND_CODES: [i32; 2] = [11001, 11004];
const NOT_FOUND_TEXTS: [&str; 4] = [
    "not known",
    "no address associated",
    "does not resolve",
    "no such host",
];

pub type Lookup<T> = Arc<dyn Fn(String) -> BoxFuture<'static, Result<T, Fail>> + Send + Sync>;

pub struct Config {
    pub system: Lookup<Vec<IpAddr>>,
    pub doh: Lookup<DohAnswer>,
    pub system_budget: Duration,
    pub known: Arc<dyn Fn(&str) -> bool + Send + Sync>,
    pub zone: Arc<dyn Fn() -> Vec<String> + Send + Sync>,
}

#[derive(Clone, Debug)]
pub struct DnsError {
    pub kind: FailKind,
    pub host: String,
    pub reason: String,
}

impl fmt::Display for DnsError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "dns error for {}: {}", self.host, self.reason)
    }
}

impl Error for DnsError {}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
enum Scope {
    Local,
    Ours,
    Foreign,
}

pub fn build(
    edge: Edge,
    runtime: Option<Handle>,
    fingerprint: Option<String>,
    not_found_texts: Vec<String>,
) -> Fallback {
    let doh = DohClient::new(fingerprint);
    build_with_doh(edge, runtime, doh, not_found_texts)
}

pub fn build_with_doh(
    edge: Edge,
    runtime: Option<Handle>,
    doh: DohClient,
    not_found_texts: Vec<String>,
) -> Fallback {
    let localized = Arc::new(not_found_texts);
    let edge_known = edge.clone();
    let edge_zone = edge;
    Fallback::with_runtime(
        Config {
            system: Arc::new(move |host| {
                let localized = localized.clone();
                async move { system_lookup(host, &localized).await }.boxed()
            }),
            doh: Arc::new(move |host| {
                let doh = doh.clone();
                async move { doh.query(&host).await }.boxed()
            }),
            system_budget: SYSTEM_BUDGET,
            known: Arc::new(move |host| edge_known.is_known_host(host)),
            zone: Arc::new(move || edge_zone.zone_hosts()),
        },
        runtime,
    )
}

pub fn install(builder: wreq::ClientBuilder, resolver: &Fallback) -> wreq::ClientBuilder {
    builder.dns_resolver(Arc::new(resolver.clone()))
}

async fn system_lookup(host: String, localized: &[String]) -> Result<Vec<IpAddr>, Fail> {
    match tokio::net::lookup_host((host.as_str(), 0)).await {
        Ok(addrs) => Ok(addrs.map(|addr| addr.ip()).collect()),
        Err(error) if not_found(&error, localized) => Ok(Vec::new()),
        Err(error) => Err(Fail {
            detail: Some(error.to_string()),
            ..Fail::of(FailKind::Dns)
        }),
    }
}

pub fn not_found(error: &io::Error, localized: &[String]) -> bool {
    if error
        .raw_os_error()
        .is_some_and(|code| NOT_FOUND_CODES.contains(&code))
    {
        return true;
    }
    reads_as_not_found(&error.to_string(), localized)
}

fn reads_as_not_found(text: &str, localized: &[String]) -> bool {
    let lower = text.to_ascii_lowercase();
    NOT_FOUND_TEXTS.iter().any(|needle| lower.contains(needle))
        || localized.iter().any(|line| text.contains(line.as_str()))
}

fn normalize(host: &str) -> String {
    host.trim_end_matches('.').to_ascii_lowercase()
}

fn scope(host: &str) -> Scope {
    let literal = host.trim_start_matches('[').trim_end_matches(']');
    if literal.parse::<IpAddr>().is_ok()
        || !host.contains('.')
        || host == "localhost"
        || LOCAL_SUFFIXES.iter().any(|suffix| host.ends_with(suffix))
    {
        return Scope::Local;
    }
    let ours = OUR_ZONES.iter().any(|zone| {
        host == *zone
            || host
                .strip_suffix(zone)
                .is_some_and(|rest| rest.ends_with('.'))
    });
    if ours { Scope::Ours } else { Scope::Foreign }
}
