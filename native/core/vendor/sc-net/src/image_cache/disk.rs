use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::{Duration, SystemTime};

use sha2::{Digest, Sha256};
use tokio::fs::{self, File};
use tokio::io::AsyncWriteExt;

use crate::file_lru::{last_used, mark_used};

const MARK_USED_INTERVAL: Duration = Duration::from_secs(60 * 60);

static NEXT_TMP: AtomicU64 = AtomicU64::new(1);

pub(crate) fn spawn_mark_used(path: PathBuf) {
    tokio::task::spawn_blocking(move || {
        if !used_recently(&path) {
            mark_used(&path);
        }
    });
}

pub(super) fn cache_key(url: &str) -> String {
    hex::encode(Sha256::digest(url.as_bytes()))
}

pub(super) fn cache_path(dir: &Path, key: &str) -> PathBuf {
    dir.join(&key[..2]).join(key)
}

fn used_recently(path: &Path) -> bool {
    std::fs::metadata(path)
        .ok()
        .and_then(|meta| SystemTime::now().duration_since(last_used(&meta)).ok())
        .is_some_and(|age| age < MARK_USED_INTERVAL)
}

async fn ensure_leaf_dir(dir: &Path) -> std::io::Result<bool> {
    if fs::metadata(dir).await.is_ok_and(|meta| meta.is_dir()) {
        return Ok(true);
    }
    let Some(parent) = dir.parent() else {
        return Ok(false);
    };
    if !fs::metadata(parent).await.is_ok_and(|meta| meta.is_dir()) {
        return Ok(false);
    }
    match fs::create_dir(dir).await {
        Ok(()) => Ok(true),
        Err(error) if error.kind() == std::io::ErrorKind::AlreadyExists => Ok(true),
        Err(error) => Err(error),
    }
}

pub(super) async fn write_atomic(root: &Path, path: &Path, data: &[u8]) -> std::io::Result<()> {
    if !ensure_leaf_dir(root).await? {
        return Ok(());
    }
    if let Some(parent) = path.parent()
        && parent != root
        && let Err(error) = fs::create_dir(parent).await
        && error.kind() != std::io::ErrorKind::AlreadyExists
    {
        return Err(error);
    }
    let seq = NEXT_TMP.fetch_add(1, Ordering::Relaxed);
    let tmp = path.with_extension(format!("tmp-{}-{seq}", std::process::id()));
    {
        let mut f = File::create(&tmp).await?;
        f.write_all(data).await?;
        f.sync_all().await?;
    }
    if let Err(e) = fs::rename(&tmp, path).await {
        let _ = fs::remove_file(&tmp).await;
        return Err(e);
    }
    Ok(())
}
