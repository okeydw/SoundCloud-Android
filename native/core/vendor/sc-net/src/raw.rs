use std::fmt;
use std::sync::Arc;
use std::sync::atomic::{AtomicU32, Ordering};
use std::time::Duration;

use base64::Engine;
use base64::engine::general_purpose::STANDARD as BASE64;
use sha2::{Digest, Sha256};

use crate::fetch::{FetchRequest, Head};
use crate::net::Net;

pub const MIRROR_TIMEOUT: Duration = Duration::from_secs(20);
pub const DIRECT_TIMEOUT: Duration = Duration::from_secs(10);

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum RawFetchError {
    Http(u16),
    TooLarge,
    HashMismatch,
    Network(String),
}

impl fmt::Display for RawFetchError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::Http(status) => write!(f, "HTTP {status}"),
            Self::TooLarge => f.write_str("response too large"),
            Self::HashMismatch => f.write_str("hash mismatch"),
            Self::Network(message) => f.write_str(message),
        }
    }
}

impl std::error::Error for RawFetchError {}

#[derive(Clone)]
pub struct RawFetcher {
    net: Net,
    raw_base: String,
    next_id: Arc<AtomicU32>,
}

impl RawFetcher {
    pub fn new(net: Net, raw_base: impl Into<String>) -> Self {
        Self {
            net,
            raw_base: raw_base.into().trim_end_matches('/').to_owned(),
            next_id: Arc::new(AtomicU32::new(1)),
        }
    }

    pub fn raw_base(&self) -> &str {
        &self.raw_base
    }

    pub fn mirror_url(&self, url: &str) -> Option<String> {
        if self.raw_base.is_empty() {
            return None;
        }
        let under_base = url == self.raw_base
            || url
                .strip_prefix(&self.raw_base)
                .is_some_and(|rest| rest.starts_with('/'));
        if !under_base {
            return None;
        }
        let upstream = self.net.images().upstream().trim_end_matches('/');
        if upstream.is_empty() {
            return None;
        }
        Some(format!(
            "{upstream}/x-target/{}",
            BASE64.encode(url.as_bytes())
        ))
    }

    pub async fn fetch(
        &self,
        url: &str,
        max_bytes: usize,
        sha256: Option<&str>,
    ) -> Result<Vec<u8>, RawFetchError> {
        if let Some(mirrored) = self.mirror_url(url) {
            let mirror_id = self.next_id.fetch_add(1, Ordering::Relaxed);
            let fetched = Self::fetch_one(
                self.net.clone(),
                mirror_id,
                mirrored,
                max_bytes,
                MIRROR_TIMEOUT,
            )
            .await;
            if let Ok(bytes) = fetched.and_then(|bytes| checked(bytes, sha256)) {
                return Ok(bytes);
            }
        }
        let direct_id = self.next_id.fetch_add(1, Ordering::Relaxed);
        let bytes = Self::fetch_one(
            self.net.clone(),
            direct_id,
            url.to_owned(),
            max_bytes,
            DIRECT_TIMEOUT,
        )
        .await?;
        checked(bytes, sha256)
    }

    async fn fetch_one(
        net: Net,
        id: u32,
        url: String,
        max_bytes: usize,
        timeout: Duration,
    ) -> Result<Vec<u8>, RawFetchError> {
        let request = FetchRequest {
            id,
            url,
            method: "GET".to_owned(),
            headers: Vec::new(),
            body: None,
            timeout_ms: Some(timeout.as_millis() as u64),
            route: None,
            long_poll: false,
            trace: None,
        };
        let response = net.fetch(request).await;
        match response.head {
            Head::Answer {
                status, headers, ..
            } => {
                if !(200..300).contains(&status) {
                    return Err(RawFetchError::Http(status));
                }
                let advertised = headers
                    .iter()
                    .find(|(name, _)| name.eq_ignore_ascii_case("content-length"))
                    .and_then(|(_, value)| value.trim().parse::<usize>().ok());
                if advertised.is_some_and(|len| len > max_bytes) || response.body.len() > max_bytes
                {
                    return Err(RawFetchError::TooLarge);
                }
                Ok(response.body)
            }
            Head::Failed { error } => Err(RawFetchError::Network(error.message)),
        }
    }
}

pub fn checked(bytes: Vec<u8>, sha256: Option<&str>) -> Result<Vec<u8>, RawFetchError> {
    match sha256 {
        Some(expected) if hex::encode(Sha256::digest(&bytes)) != expected => {
            Err(RawFetchError::HashMismatch)
        }
        _ => Ok(bytes),
    }
}
