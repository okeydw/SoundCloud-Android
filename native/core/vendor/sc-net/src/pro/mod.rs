mod carry;
mod open;
mod part_size;
mod piece_size;
mod pieces;
mod put;
mod stage;
mod staged;

use std::sync::Arc;
use std::time::{Duration, Instant};

use bytes::Bytes;
use futures_util::StreamExt;
use futures_util::stream::BoxStream;
use http::Version;
use tokio::sync::watch;
use wreq::redirect::Policy;

pub use put::{Filled, StagedFailure, Staging};

use crate::dns::Fallback;
use crate::edge::Edge;
use crate::fetch;
use crate::pace::Pace;
use crate::system_proxy::{self, SystemProxy};
use open::Unopened;
use part_size::PartSize;
use piece_size::PieceSize;

pub const MOST_BODY: usize = 1024 * 1024;
const STAGED_OVER: usize = 8 * 1024;
const CONNECT_TIMEOUT: Duration = Duration::from_secs(10);
const HEALTH_TIMEOUT: Duration = Duration::from_secs(5);
const PROBE_TIMEOUT: Duration = Duration::from_secs(30);
const PROBE_BYTES: usize = 64 * 1024;
const PROBE_ORIGIN: &str = "https://api.scnative.dev/probe";
const SIZED: [u16; 2] = [200, 206];

#[derive(Clone)]
pub struct Asked {
    pub method: String,
    pub url: String,
    pub headers: Vec<(String, String)>,
    pub body: Option<Vec<u8>>,
}

pub struct Answer {
    pub status: u16,
    pub headers: Vec<(String, String)>,
    pub body: BoxStream<'static, Result<Bytes, String>>,
}

pub struct Probed {
    pub ok: bool,
    pub bytes: usize,
    pub ms: u32,
}

#[derive(Clone)]
pub struct ProClient {
    client: wreq::Client,
    edge: Edge,
    part_size: Arc<PartSize>,
    piece_size: Arc<PieceSize>,
}

impl ProClient {
    pub fn build(
        edge: Edge,
        dns: &Fallback,
        proxy: Option<&Arc<dyn SystemProxy>>,
        fingerprint: Option<&str>,
    ) -> Result<Self, wreq::Error> {
        let (_, emulation) = sc_fingerprint::emulation(fingerprint);
        let builder = sc_fingerprint::from_emulation(fetch::pinging(emulation, Pace::Patient));
        let client = system_proxy::follow(builder, dns, proxy)
            .redirect(Policy::none())
            .pool_max_idle_per_host(0)
            .connect_timeout(CONNECT_TIMEOUT)
            .build()?;
        Ok(Self::from_client(client, edge))
    }

    pub fn from_client(client: wreq::Client, edge: Edge) -> Self {
        Self {
            client,
            edge,
            part_size: Arc::new(PartSize::new()),
            piece_size: Arc::new(PieceSize::new()),
        }
    }

    pub async fn fetch(&self, node: &str, asked: Asked) -> Result<Answer, String> {
        let opened = match asked.body.as_deref() {
            Some(body) if body.len() > STAGED_OVER => {
                staged::open(
                    self.client.clone(),
                    self.part_size.clone(),
                    node,
                    &asked,
                    body,
                )
                .await?
            }
            _ => open::plain(&self.client, node, &asked)
                .await
                .map_err(Unopened::explained)?,
        };

        let sized = asked.method.eq_ignore_ascii_case("GET") && SIZED.contains(&opened.status);
        let total = sized.then(|| content_length(&opened.headers)).flatten();
        let body = pieces::stream(
            self.client.clone(),
            self.piece_size.clone(),
            format!("{node}/take/{}", opened.id),
            total,
        );
        Ok(Answer {
            status: opened.status,
            headers: opened.headers,
            body,
        })
    }

    pub async fn whole(&self, host: &str, asked: Asked) -> Result<(u16, Vec<u8>), String> {
        let mut answer = self.fetch(&format!("https://{host}"), asked).await?;
        let mut body = Vec::new();
        while let Some(piece) = answer.body.next().await {
            body.extend_from_slice(&piece?);
        }
        Ok((answer.status, body))
    }

    pub async fn carries(&self, host: &str) -> Probed {
        self.carries_sized(host, PROBE_BYTES).await
    }

    pub async fn carries_sized(&self, host: &str, size: usize) -> Probed {
        let started = Instant::now();
        let asked = Asked {
            method: "GET".to_string(),
            url: format!("{PROBE_ORIGIN}?bytes={size}"),
            headers: Vec::new(),
            body: None,
        };
        let bytes = match tokio::time::timeout(PROBE_TIMEOUT, self.whole(host, asked)).await {
            Ok(Ok((200, body))) => body.len(),
            _ => 0,
        };
        Probed {
            ok: bytes == size,
            bytes,
            ms: started.elapsed().as_millis().min(u32::MAX as u128) as u32,
        }
    }

    pub async fn answers(&self, host: &str) -> Probed {
        let started = Instant::now();
        let health = self
            .client
            .get(format!("https://{host}/health"))
            .version(Version::HTTP_11)
            .timeout(HEALTH_TIMEOUT)
            .send()
            .await
            .is_ok_and(|answer| answer.status().is_success());
        Probed {
            ok: health,
            bytes: 0,
            ms: started.elapsed().as_millis().min(u32::MAX as u128) as u32,
        }
    }

    pub async fn reachable(&self) -> bool {
        for host in self.edge.pro_hosts() {
            if self.answers(&host).await.ok {
                return true;
            }
        }
        false
    }

    pub async fn fill_stage(
        &self,
        node: &str,
        body: &[u8],
        resume: Option<&str>,
        progress: &watch::Sender<Staging>,
    ) -> Result<Filled, StagedFailure> {
        put::fill_stage(&self.client, &self.part_size, node, body, resume, progress).await
    }

    pub async fn open_filled(
        &self,
        node: &str,
        asked: &Asked,
        body: &[u8],
        filled: &Filled,
        progress: &watch::Sender<Staging>,
    ) -> Result<u16, StagedFailure> {
        put::open_filled(
            &self.client,
            &self.part_size,
            node,
            asked,
            body,
            filled,
            progress,
        )
        .await
    }

    #[cfg(test)]
    pub(crate) fn piece_size(&self) -> usize {
        self.piece_size.get()
    }
}

fn content_length(headers: &[(String, String)]) -> Option<u64> {
    headers
        .iter()
        .find(|(name, _)| name.eq_ignore_ascii_case("content-length"))
        .and_then(|(_, value)| value.trim().parse().ok())
}

#[cfg(test)]
mod carry_tests;
#[cfg(any(test, feature = "test-support"))]
pub mod fake_relay;
#[cfg(any(test, feature = "test-support"))]
pub mod faulty_link;
#[cfg(test)]
mod pieces_tests;
#[cfg(test)]
mod put_tests;
#[cfg(test)]
mod routed_tests;
#[cfg(test)]
mod stage_tests;
#[cfg(test)]
mod tests;
