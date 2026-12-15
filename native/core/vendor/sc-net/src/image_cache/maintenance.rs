use std::io::ErrorKind;
use std::path::{Path, PathBuf};

use tokio::fs;

use crate::file_lru::{collect_files, is_temp_file, trim_to_limit};

async fn dir_size(path: &Path) -> u64 {
    let mut total = 0u64;
    let mut stack = vec![path.to_path_buf()];
    while let Some(p) = stack.pop() {
        let mut entries = match fs::read_dir(&p).await {
            Ok(e) => e,
            Err(_) => continue,
        };
        while let Ok(Some(entry)) = entries.next_entry().await {
            let Ok(ft) = entry.file_type().await else {
                continue;
            };
            if ft.is_dir() {
                stack.push(entry.path());
            } else if ft.is_file()
                && !is_temp_file(&entry.file_name())
                && let Ok(meta) = entry.metadata().await
            {
                total = total.saturating_add(meta.len());
            }
        }
    }
    total
}

fn clear_entries(dir: &Path, remove_self: bool) -> std::io::Result<()> {
    let entries = match std::fs::read_dir(dir) {
        Ok(entries) => entries,
        Err(e) if e.kind() == ErrorKind::NotFound => {
            return if remove_self {
                Ok(())
            } else {
                std::fs::create_dir_all(dir)
            };
        }
        Err(e) => return Err(e),
    };
    for entry in entries {
        let entry = match entry {
            Ok(entry) => entry,
            Err(e) if e.kind() == ErrorKind::NotFound => continue,
            Err(e) => return Err(e),
        };
        let path = entry.path();
        let ft = match entry.file_type() {
            Ok(ft) => ft,
            Err(e) if e.kind() == ErrorKind::NotFound => continue,
            Err(e) => return Err(e),
        };
        if ft.is_dir() {
            clear_entries(&path, true)?;
        } else if is_temp_file(&entry.file_name()) {
            let _ = std::fs::remove_file(&path);
        } else if let Err(e) = std::fs::remove_file(&path)
            && e.kind() != ErrorKind::NotFound
        {
            return Err(e);
        }
    }
    if remove_self
        && let Err(e) = std::fs::remove_dir(dir)
        && !matches!(e.kind(), ErrorKind::NotFound | ErrorKind::DirectoryNotEmpty)
    {
        return Err(e);
    }
    Ok(())
}

fn prune_empty_subdirs(dir: &Path) {
    let Ok(entries) = std::fs::read_dir(dir) else {
        return;
    };
    for entry in entries.flatten() {
        if entry.file_type().is_ok_and(|ft| ft.is_dir()) {
            let path = entry.path();
            prune_empty_subdirs(&path);
            let _ = std::fs::remove_dir(&path);
        }
    }
}

pub async fn cache_size(dirs: &[PathBuf]) -> u64 {
    let mut total = 0u64;
    for dir in dirs {
        total = total.saturating_add(dir_size(dir).await);
    }
    total
}

pub async fn clear_cache(dirs: &[PathBuf]) -> Result<(), String> {
    if dirs.is_empty() {
        return Err("image cache not ready".into());
    }
    let dirs = dirs.to_vec();
    tokio::task::spawn_blocking(move || {
        for dir in &dirs {
            clear_entries(dir, false).map_err(|e| e.to_string())?;
        }
        Ok(())
    })
    .await
    .map_err(|e| e.to_string())?
}

pub async fn enforce_limit(dirs: Vec<PathBuf>, limit_mb: u64) -> Result<u64, String> {
    if limit_mb == 0 {
        return Ok(0);
    }
    tokio::task::spawn_blocking(move || {
        let roots: Vec<&Path> = dirs.iter().map(PathBuf::as_path).collect();
        let freed = trim_to_limit(collect_files(&roots), limit_mb.saturating_mul(1024 * 1024));
        for root in &roots {
            prune_empty_subdirs(root);
        }
        if freed > 0 {
            tracing::info!("[ImageCache] trimmed {} MB", freed / (1024 * 1024));
        }
        freed
    })
    .await
    .map_err(|e| e.to_string())
}
