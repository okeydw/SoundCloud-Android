use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};

use base64::{Engine as _, engine::general_purpose::STANDARD as BASE64};
use percent_encoding::percent_decode_str;
use sha2::{Digest, Sha256};
use tokio::fs;
use wreq::Method;

use crate::attempt::Role;
use crate::constants::{is_domain_whitelisted, is_image_upstream};
use crate::edge::{Edge, Hop};
use crate::image_cache;
use crate::pro::ProClient;
use crate::traced::Tracer;

const SOURCE: &str = "proxy";
const FOLLOW: bool = false;

static NEXT_TMP: AtomicU64 = AtomicU64::new(1);

pub struct ProxyResult {
    pub status: u16,
    pub content_type: String,
    pub data: Vec<u8>,
}

#[derive(Clone)]
pub struct AssetProxy {
    assets_dir: PathBuf,
    client: wreq::Client,
    pro: ProClient,
    edge: Edge,
    tracer: Tracer,
}

impl AssetProxy {
    pub fn new(
        assets_dir: PathBuf,
        client: wreq::Client,
        pro: ProClient,
        edge: Edge,
        tracer: Tracer,
    ) -> Self {
        Self {
            assets_dir,
            client,
            pro,
            edge,
            tracer,
        }
    }

    pub fn assets_dir(&self) -> &Path {
        &self.assets_dir
    }

    pub async fn fetch_encoded(&self, encoded: &str) -> ProxyResult {
        let decoded = percent_decode_str(encoded)
            .decode_utf8()
            .unwrap_or_default();
        let payload_bytes = match BASE64.decode(decoded.as_bytes()) {
            Ok(bytes) => bytes,
            Err(_) => return text_error(400, b"invalid base64"),
        };
        let payload: Vec<String> = match serde_json::from_slice(&payload_bytes) {
            Ok(v) => v,
            Err(_) => return text_error(400, b"invalid payload"),
        };
        let target_url = match payload.first() {
            Some(s) if !s.is_empty() => s.as_str(),
            _ => return text_error(400, b"missing target"),
        };
        self.fetch_target(target_url, &payload[1..]).await
    }

    pub async fn fetch_target(&self, target_url: &str, upstreams: &[String]) -> ProxyResult {
        if upstreams.is_empty() {
            return text_error(400, b"missing upstream");
        }
        if !upstreams.iter().all(|upstream| is_image_upstream(upstream)) {
            return text_error(403, b"upstream not allowed");
        }
        if is_domain_whitelisted(extract_host(target_url)) {
            return text_error(403, b"whitelisted domain");
        }
        let hops = self.edge.expand_upstreams(upstreams);
        self.fetch_from_hops(target_url, hops).await
    }

    pub(crate) async fn fetch_from_hops(&self, target_url: &str, hops: Vec<Hop>) -> ProxyResult {
        let cache_path = self.assets_dir.join(cache_key(target_url));

        if let Ok(data) = fs::read(&cache_path).await {
            if !data.is_empty() {
                tracing::debug!("[Proxy] cache HIT {target_url}");
                image_cache::spawn_mark_used(cache_path);
                let content_type = sniff_content_type(&data).to_string();
                return ProxyResult {
                    status: 200,
                    content_type,
                    data,
                };
            }
            let _ = fs::remove_file(&cache_path).await;
        }

        tracing::debug!("[Proxy] {target_url} -> upstream");

        let encoded_for_header = BASE64.encode(target_url.as_bytes());
        let mut status = 502u16;
        let mut data: Vec<u8> = Vec::new();

        for (index, hop) in hops.into_iter().enumerate() {
            let role = Role::of_index(index);
            let (builder, flight) =
                self.tracer
                    .begin(&self.client, Method::GET, &hop, role, SOURCE);
            let builder = builder.header("X-Target", &encoded_for_header);
            let resp = match self.pro.send(builder, FOLLOW).await {
                Ok(r) => r,
                Err(error) => {
                    flight.broke(&error);
                    self.edge.note_hop(&hop, false);
                    continue;
                }
            };

            status = resp.status().as_u16();
            if !self.edge.hop_ok(&hop, &resp) {
                flight.answered(status, 0);
                continue;
            }
            match resp.bytes().await {
                Ok(b) => data = b.to_vec(),
                Err(error) => {
                    flight.broke(&error);
                    self.edge.note_hop(&hop, false);
                    continue;
                }
            }

            flight.answered(status, data.len() as u64);
            self.edge.note_hop(&hop, status < 500);
            if status < 500 {
                self.edge.note_hop_delivered(&hop, data.len() as u64);
                break;
            }
        }

        let content_type = if status == 200 && !data.is_empty() {
            sniff_content_type(&data).to_string()
        } else {
            String::new()
        };

        if status == 200 && !data.is_empty() && content_type.starts_with("image/") {
            let data_clone = data.clone();
            let path = cache_path.clone();
            tokio::spawn(async move {
                write_cached_asset(path, data_clone).await;
            });
        }

        ProxyResult {
            status,
            content_type,
            data,
        }
    }
}

pub fn sniff_content_type(data: &[u8]) -> &'static str {
    if data.len() >= 3 && data[..3] == [0xFF, 0xD8, 0xFF] {
        "image/jpeg"
    } else if data.len() >= 8 && data[..8] == [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A] {
        "image/png"
    } else if data.len() >= 12 && &data[..4] == b"RIFF" && &data[8..12] == b"WEBP" {
        "image/webp"
    } else if data.len() >= 6 && (&data[..6] == b"GIF87a" || &data[..6] == b"GIF89a") {
        "image/gif"
    } else if data.len() >= 12
        && &data[4..8] == b"ftyp"
        && (&data[8..12] == b"avif" || &data[8..12] == b"avis")
    {
        "image/avif"
    } else if data.len() >= 4 && data[..4] == [0x00, 0x00, 0x01, 0x00] {
        "image/x-icon"
    } else if data.len() >= 5 && (&data[..5] == b"<?xml" || &data[..4] == b"<svg") {
        "image/svg+xml"
    } else {
        "application/octet-stream"
    }
}

pub fn cache_control_for(status: u16) -> &'static str {
    if status == 200 {
        "public, max-age=31536000, immutable"
    } else {
        "no-store"
    }
}

pub(crate) fn extract_host(url: &str) -> &str {
    url.split("://")
        .nth(1)
        .and_then(|rest| rest.split('/').next())
        .and_then(|authority| authority.split(':').next())
        .unwrap_or("")
}

fn cache_key(url: &str) -> String {
    hex::encode(Sha256::digest(url.as_bytes()))
}

fn text_error(status: u16, body: &[u8]) -> ProxyResult {
    ProxyResult {
        status,
        content_type: "text/plain".into(),
        data: body.to_vec(),
    }
}

async fn write_cached_asset(cache_path: PathBuf, data: Vec<u8>) {
    let Some(parent) = cache_path.parent() else {
        return;
    };
    if !fs::metadata(parent).await.is_ok_and(|meta| meta.is_dir()) {
        let Some(root) = parent.parent() else {
            return;
        };
        if !fs::metadata(root).await.is_ok_and(|meta| meta.is_dir()) {
            return;
        }
        if let Err(error) = fs::create_dir(parent).await
            && error.kind() != std::io::ErrorKind::AlreadyExists
        {
            return;
        }
    }
    let seq = NEXT_TMP.fetch_add(1, Ordering::Relaxed);
    let tmp = PathBuf::from(format!(
        "{}.tmp-{}-{seq}",
        cache_path.display(),
        std::process::id()
    ));
    if fs::write(&tmp, &data).await.is_err() {
        let _ = fs::remove_file(&tmp).await;
        return;
    }
    if fs::rename(&tmp, &cache_path).await.is_err() {
        let _ = fs::remove_file(&tmp).await;
    }
}
