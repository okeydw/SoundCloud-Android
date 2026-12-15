use std::sync::Arc;
use std::time::{Duration, Instant};

use bytes::{Bytes, BytesMut};
use futures_util::stream::{self, BoxStream, StreamExt};
use http::Version;
use tokio::sync::mpsc;

use super::piece_size::PieceSize;

const PARALLEL: usize = 8;
const ATTEMPTS: usize = 5;
const WAITING_TIMEOUT: Duration = Duration::from_secs(12);
const READY_TIMEOUT: Duration = Duration::from_secs(5);
const CLOSE_TIMEOUT: Duration = Duration::from_secs(5);
const QUIET_LIMIT: Duration = Duration::from_secs(60);
const END: &str = "x-pro-end";
const TOTAL: &str = "x-pro-total";

struct Piece {
    bytes: Bytes,
    end: bool,
    total: Option<u64>,
}

enum Failed {
    Link(String),
    Gone(String),
}

#[derive(Clone)]
struct Taker {
    client: wreq::Client,
    piece_size: Arc<PieceSize>,
    answer: Arc<str>,
}

pub fn stream(
    client: wreq::Client,
    piece_size: Arc<PieceSize>,
    answer: String,
    known_total: Option<u64>,
) -> BoxStream<'static, Result<Bytes, String>> {
    let (out, mut pieces) = mpsc::channel(PARALLEL);
    let taker = Taker {
        client,
        piece_size,
        answer: answer.into(),
    };
    tokio::spawn(async move {
        if let Err(error) = taker.deliver(known_total, &out).await {
            out.send(Err(error)).await.ok();
        }
        taker.close().await;
    });
    stream::poll_fn(move |cx| pieces.poll_recv(cx)).boxed()
}

impl Taker {
    async fn deliver(
        &self,
        known_total: Option<u64>,
        out: &mpsc::Sender<Result<Bytes, String>>,
    ) -> Result<(), String> {
        let (at, total) = match known_total {
            Some(total) => (0, total),
            None => match self.as_it_comes(out).await? {
                Some(sized) => sized,
                None => return Ok(()),
            },
        };
        let spans = stream::unfold((self.clone(), at), move |(taker, from)| async move {
            if from >= total {
                return None;
            }
            let len = (taker.piece_size.get() as u64).min(total - from);
            let next = taker.clone();
            let span = async move { next.span(from, len, READY_TIMEOUT).await };
            Some((span, (taker, from + len)))
        });
        let mut ordered = std::pin::pin!(spans.buffered(PARALLEL));
        while let Some(piece) = ordered.next().await {
            if out.send(Ok(piece?.bytes)).await.is_err() {
                return Ok(());
            }
        }
        Ok(())
    }

    async fn as_it_comes(
        &self,
        out: &mpsc::Sender<Result<Bytes, String>>,
    ) -> Result<Option<(u64, u64)>, String> {
        let mut at = 0;
        let mut quiet_since = Instant::now();
        loop {
            let piece = self
                .piece(at, self.piece_size.get(), WAITING_TIMEOUT)
                .await?;
            at += piece.bytes.len() as u64;
            if !piece.bytes.is_empty() {
                quiet_since = Instant::now();
                if out.send(Ok(piece.bytes)).await.is_err() {
                    return Ok(None);
                }
            }
            if piece.end {
                return Ok(None);
            }
            if let Some(total) = piece.total {
                return Ok(Some((at, total)));
            }
            if quiet_since.elapsed() >= QUIET_LIMIT {
                return Err("pro: the origin went quiet".to_string());
            }
        }
    }

    async fn span(&self, from: u64, len: u64, timeout: Duration) -> Result<Piece, String> {
        let mut bytes = BytesMut::new();
        let mut quiet_since = Instant::now();
        loop {
            let left = len - bytes.len() as u64;
            let at = from + bytes.len() as u64;
            let piece = self.piece(at, left as usize, timeout).await?;
            if !piece.bytes.is_empty() {
                quiet_since = Instant::now();
            }
            bytes.extend_from_slice(&piece.bytes);
            if piece.end || bytes.len() as u64 == len {
                return Ok(Piece {
                    bytes: bytes.freeze(),
                    ..piece
                });
            }
            if quiet_since.elapsed() >= QUIET_LIMIT {
                return Err("pro: the origin went quiet".to_string());
            }
        }
    }

    async fn piece(&self, from: u64, most: usize, timeout: Duration) -> Result<Piece, String> {
        let mut last = String::new();
        for attempt in 0..ATTEMPTS {
            let size = most.min(self.piece_size.get());
            match self.once(from, size, timeout).await {
                Ok(piece) => {
                    if piece.bytes.len() == size {
                        self.piece_size.landed(size);
                    }
                    return Ok(piece);
                }
                Err(Failed::Gone(why)) => return Err(why),
                Err(Failed::Link(why)) => {
                    if attempt > 0 {
                        self.piece_size.failed(size);
                    }
                    last = why;
                }
            }
        }
        Err(format!("pro: a piece did not come through: {last}"))
    }

    async fn once(&self, from: u64, max: usize, timeout: Duration) -> Result<Piece, Failed> {
        let link = |error: wreq::Error| Failed::Link(error.to_string());
        let response = self
            .client
            .get(format!("{}?from={from}&max={max}", self.answer))
            .version(Version::HTTP_11)
            .timeout(timeout)
            .send()
            .await
            .map_err(link)?;
        if !response.status().is_success() {
            return Err(Failed::Gone(format!(
                "pro: a piece answered {}",
                response.status()
            )));
        }
        let header = |name: &str| {
            response
                .headers()
                .get(name)
                .and_then(|value| value.to_str().ok())
                .map(str::to_string)
        };
        let end = header(END).as_deref() == Some("1");
        let total = header(TOTAL).and_then(|total| total.parse().ok());
        let bytes = response.bytes().await.map_err(link)?;
        Ok(Piece { bytes, end, total })
    }

    async fn close(&self) {
        self.client
            .delete(&*self.answer)
            .version(Version::HTTP_11)
            .timeout(CLOSE_TIMEOUT)
            .send()
            .await
            .ok();
    }
}
