mod disk;
pub mod maintenance;

use std::path::{Path, PathBuf};
use std::time::Duration;

use base64::{Engine as _, engine::general_purpose::STANDARD as BASE64};
use futures_util::stream::{FuturesUnordered, StreamExt};
use percent_encoding::percent_decode_str;
use tokio::fs;
use wreq::Method;
use wreq::header::HeaderMap;

pub(crate) use self::disk::spawn_mark_used;
use self::disk::{cache_key, cache_path, write_atomic};
use crate::attempt::Role;
use crate::constants::{is_domain_whitelisted, is_image_upstream};
use crate::edge::{Edge, Hop};
use crate::pro::ProClient;
use crate::proxy::{extract_host, sniff_content_type};
use crate::traced::Tracer;

const SOURCE: &str = "image";
const FOLLOW: bool = false;
pub const DEFAULT_UPSTREAM: &str = "https://images.scnative.dev";
const HEDGE_DELAY: Duration = Duration::from_millis(300);

pub struct ImageResult {
    pub status: u16,
    pub content_type: String,
    pub data: Vec<u8>,
}

#[derive(Clone)]
pub struct ImageCache {
    dir: PathBuf,
    client: wreq::Client,
    pro: ProClient,
    edge: Edge,
    tracer: Tracer,
    upstream: String,
}

impl ImageCache {
    pub fn new(
        dir: PathBuf,
        client: wreq::Client,
        pro: ProClient,
        edge: Edge,
        tracer: Tracer,
        upstream: String,
    ) -> Self {
        Self {
            dir,
            client,
            pro,
            edge,
            tracer,
            upstream,
        }
    }

    pub fn dir(&self) -> &Path {
        &self.dir
    }

    pub fn upstream(&self) -> &str {
        &self.upstream
    }

    pub async fn handle(&self, encoded: &str) -> ImageResult {
        let payload = match decode_payload(encoded) {
            Ok(p) => p,
            Err(r) => return r,
        };
        let target_url = match payload.first() {
            Some(s) if !s.is_empty() => s.as_str(),
            _ => return text_error(400, b"missing target"),
        };
        self.fetch(target_url, &payload[1..]).await
    }

    pub async fn fetch_default(&self, target_url: &str) -> ImageResult {
        self.fetch_through(target_url, std::slice::from_ref(&self.upstream))
            .await
    }

    pub async fn fetch(&self, target_url: &str, upstreams: &[String]) -> ImageResult {
        if upstreams.is_empty() {
            return text_error(400, b"missing upstream");
        }
        if !upstreams.iter().all(|upstream| is_image_upstream(upstream)) {
            return text_error(403, b"upstream not allowed");
        }
        self.fetch_through(target_url, upstreams).await
    }

    async fn fetch_through(&self, target_url: &str, upstreams: &[String]) -> ImageResult {
        if is_domain_whitelisted(extract_host(target_url)) {
            return text_error(403, b"whitelisted domain");
        }
        let hops = self.edge.expand_upstreams(upstreams);
        self.fetch_from_hops(target_url, &hops).await
    }

    pub(crate) async fn fetch_from_hops(&self, target_url: &str, hops: &[Hop]) -> ImageResult {
        let key = cache_key(target_url);
        let path = cache_path(&self.dir, &key);

        if let Ok(data) = fs::read(&path).await {
            if !data.is_empty() {
                tracing::debug!("[ImageCache] HIT  {target_url}");
                spawn_mark_used(path);
                let content_type = sniff_content_type(&data).to_string();
                return ImageResult {
                    status: 200,
                    content_type,
                    data,
                };
            }
            let _ = fs::remove_file(&path).await;
        }

        tracing::debug!("[ImageCache] MISS {target_url}");

        let encoded_for_header = BASE64.encode(target_url.as_bytes());
        let (status, data) = self
            .first_delivered(hops, &encoded_for_header, &HeaderMap::new())
            .await;

        let content_type = if status == 200 && !data.is_empty() {
            sniff_content_type(&data).to_string()
        } else {
            String::new()
        };

        if status == 200 && !data.is_empty() && content_type.starts_with("image/") {
            let root = self.dir.clone();
            let path_clone = path.clone();
            let data_clone = data.clone();
            tokio::spawn(async move {
                if let Err(e) = write_atomic(&root, &path_clone, &data_clone).await {
                    tracing::warn!("[ImageCache] write failed: {e}");
                }
            });
        }

        ImageResult {
            status,
            content_type,
            data,
        }
    }

    pub async fn relayed(&self, target_url: &str, headers: &HeaderMap) -> (u16, Vec<u8>) {
        let hops = self
            .edge
            .expand_upstreams(std::slice::from_ref(&self.upstream));
        let target = BASE64.encode(target_url.as_bytes());
        self.first_delivered(&hops, &target, headers).await
    }

    async fn first_delivered(
        &self,
        hops: &[Hop],
        target: &str,
        headers: &HeaderMap,
    ) -> (u16, Vec<u8>) {
        let mut attempts = FuturesUnordered::new();
        let mut status = 502;
        let mut next = 0;
        while next < hops.len() || !attempts.is_empty() {
            if attempts.is_empty() {
                attempts.push(self.fetch_hop(&hops[next], Role::of_index(next), target, headers));
                next += 1;
            }
            tokio::select! {
                Some(result) = attempts.next() => match result {
                    Ok(delivered) => return delivered,
                    Err(failed) => status = failed,
                },
                () = tokio::time::sleep(HEDGE_DELAY), if next < hops.len() => {
                    attempts.push(self.fetch_hop(&hops[next], Role::Hedge, target, headers));
                    next += 1;
                }
            }
        }
        (status, Vec::new())
    }

    async fn fetch_hop(
        &self,
        hop: &Hop,
        role: Role,
        target: &str,
        headers: &HeaderMap,
    ) -> Result<(u16, Vec<u8>), u16> {
        let (request, flight) = self
            .tracer
            .begin(&self.client, Method::GET, hop, role, SOURCE);
        let request = request.headers(headers.clone()).header("X-Target", target);
        let response = match self.pro.send(request, FOLLOW).await {
            Ok(response) => response,
            Err(error) => {
                flight.broke(&error);
                self.edge.note_hop(hop, false);
                return Err(502);
            }
        };
        let status = response.status().as_u16();
        if !self.edge.hop_ok(hop, &response) {
            flight.answered(status, 0);
            return Err(status);
        }
        let data = match response.bytes().await {
            Ok(data) => data,
            Err(error) => {
                flight.broke(&error);
                self.edge.note_hop(hop, false);
                return Err(502);
            }
        };
        flight.answered(status, data.len() as u64);
        self.edge.note_hop(hop, status < 500);
        if status >= 500 {
            return Err(status);
        }
        self.edge.note_hop_delivered(hop, data.len() as u64);
        Ok((status, data.to_vec()))
    }
}

fn text_error(status: u16, body: &[u8]) -> ImageResult {
    ImageResult {
        status,
        content_type: "text/plain".into(),
        data: body.to_vec(),
    }
}

fn decode_payload(encoded: &str) -> Result<Vec<String>, ImageResult> {
    let decoded = percent_decode_str(encoded)
        .decode_utf8()
        .unwrap_or_default();
    let bytes = BASE64
        .decode(decoded.as_bytes())
        .map_err(|_| text_error(400, b"invalid base64"))?;
    serde_json::from_slice(&bytes).map_err(|_| text_error(400, b"invalid payload"))
}
