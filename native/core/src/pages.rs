use sc_store::{Doc, Kv};
use serde::Deserialize;
use serde_json::Value;
use sha2::{Digest, Sha256};
use std::path::{Path, PathBuf};
use std::sync::Mutex;
use tokio::runtime::{Handle, Runtime};

pub struct Pages {
    legacy: Option<Kv>,
    directory: PathBuf,
    lock: Mutex<()>,
}

#[derive(Deserialize)]
struct Command {
    operation: String,
    session: Option<String>,
    key: Option<String>,
    value: Option<Value>,
}

fn page(value: &Value) -> bool {
    value.get("more").is_some_and(Value::is_boolean)
        && value
            .get("tracks")
            .and_then(Value::as_array)
            .is_some_and(|tracks| {
                tracks.iter().all(|track| {
                    track
                        .get("urn")
                        .and_then(Value::as_str)
                        .is_some_and(|urn| !urn.is_empty())
                })
            })
}

impl Pages {
    pub fn open(root: &Path, runtime: Handle) -> Result<Self, String> {
        let path = root.join("pages.json");
        if let Ok(bytes) = std::fs::read(&path)
            && let Ok(value) = serde_json::from_slice::<Value>(&bytes)
            && value
                .get("version")
                .and_then(Value::as_u64)
                .is_some_and(|version| version > 1)
        {
            return Err("newer library cache format".into());
        }
        let legacy = if path.try_exists().map_err(|_| "library cache unavailable")? {
            Some(Kv::open(root, "pages", runtime).map_err(|_| "library cache unavailable")?)
        } else {
            None
        };
        Ok(Self {
            legacy,
            directory: root.join("entries-v1"),
            lock: Mutex::new(()),
        })
    }
    pub fn command(&self, input: &str, runtime: &Runtime) -> Result<Value, String> {
        let command: Command = serde_json::from_str(input).map_err(|_| "invalid cache command")?;
        let _guard = self.lock.lock().map_err(|_| "cache lock poisoned")?;
        if command.operation == "clear" {
            if let Some(legacy) = &self.legacy {
                legacy.clear();
                runtime
                    .block_on(legacy.flush())
                    .map_err(|_| "cache clear failed")?;
            }
            if let Err(error) = std::fs::remove_dir_all(&self.directory)
                && error.kind() != std::io::ErrorKind::NotFound
            {
                return Err("cache clear failed".into());
            }
            return Ok(Value::Null);
        }
        let session = command
            .session
            .filter(|s| !s.is_empty())
            .ok_or("missing cache account")?;
        let name = command.key.ok_or("missing cache key")?;
        let suffix = name
            .strip_prefix("library_LIKES_")
            .or_else(|| name.strip_prefix("library_HISTORY_"));
        if suffix
            .filter(|n| !n.is_empty() && n.bytes().all(|b| b.is_ascii_digit()))
            .and_then(|n| n.parse::<u32>().ok())
            .is_none()
        {
            return Err("invalid cache key".into());
        }
        let scope = format!("{:x}", Sha256::digest(session.as_bytes()));
        let directory = self.directory.join(&scope);
        match command.operation.as_str() {
            "read" => {
                if directory
                    .join(format!("{name}.json"))
                    .try_exists()
                    .map_err(|_| "cache read failed")?
                {
                    let doc = Doc::<Value>::open(&directory, &name, runtime.handle().clone())
                        .map_err(|_| "cache read failed")?;
                    let value = doc.get();
                    if page(&value) {
                        return Ok(value);
                    }
                }
                Ok(self
                    .legacy
                    .as_ref()
                    .and_then(|store| store.get(&format!("{scope}:{name}")))
                    .filter(page)
                    .unwrap_or(Value::Null))
            }
            "write" => {
                let value = command.value.filter(page).ok_or("invalid library page")?;
                let doc = Doc::open(directory, &name, runtime.handle().clone())
                    .map_err(|_| "cache write failed")?;
                doc.set(value);
                runtime
                    .block_on(doc.flush())
                    .map_err(|_| "cache commit failed")?;
                Ok(Value::Null)
            }
            _ => Err("invalid cache operation".into()),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;
    fn command(operation: &str, session: &str, value: Value) -> String {
        json!({"operation":operation, "session":session, "key":"library_LIKES_0", "value":value})
            .to_string()
    }
    #[test]
    fn migration_preserves_order_metadata_and_survives_restart() {
        let dir = tempfile::tempdir().unwrap();
        let runtime = Runtime::new().unwrap();
        let original = json!({"tracks":[{"urn":"soundcloud:tracks:9","title":"Первый","videos":[{"url":"clip"}]},{"urn":"youtube:abc","extra":42}],"more":true});
        std::fs::write(dir.path().join("legacy.json"), original.to_string()).unwrap();
        let pages = Pages::open(&dir.path().join("core"), runtime.handle().clone()).unwrap();
        assert_eq!(
            pages
                .command(&command("write", "account-a", original.clone()), &runtime)
                .unwrap(),
            Value::Null
        );
        drop(pages);
        let reopened = Pages::open(&dir.path().join("core"), runtime.handle().clone()).unwrap();
        assert_eq!(
            reopened
                .command(&command("read", "account-a", Value::Null), &runtime)
                .unwrap(),
            original
        );
        assert_eq!(
            std::fs::read_to_string(dir.path().join("legacy.json")).unwrap(),
            original.to_string()
        );
        assert!(
            reopened
                .command(&command("read", "account-b", Value::Null), &runtime)
                .unwrap()
                .is_null()
        );
        assert!(!dir.path().join("core/pages.json").exists());
        let scope = format!("{:x}", Sha256::digest("account-a"));
        assert!(
            dir.path()
                .join("core/entries-v1")
                .join(scope)
                .join("library_LIKES_0.json")
                .is_file()
        );
    }
    #[test]
    fn writes_leave_existing_aggregate_intact_and_reject_bad_pages() {
        let dir = tempfile::tempdir().unwrap();
        let runtime = Runtime::new().unwrap();
        let scope = format!("{:x}", Sha256::digest("a"));
        let key = format!("{scope}:library_LIKES_0");
        let old_page = json!({"tracks":[{"urn":"old"}],"more":true});
        let aggregate = json!({"version":1,"value":{key:old_page}}).to_string();
        let path = dir.path().join("pages.json");
        std::fs::write(&path, &aggregate).unwrap();
        let pages = Pages::open(dir.path(), runtime.handle().clone()).unwrap();
        assert_eq!(
            pages
                .command(&command("read", "a", Value::Null), &runtime)
                .unwrap(),
            old_page
        );
        let current = json!({"tracks":[{"urn":"new"}],"more":false});
        pages
            .command(&command("write", "a", current.clone()), &runtime)
            .unwrap();
        assert_eq!(std::fs::read_to_string(&path).unwrap(), aggregate);
        assert!(
            pages
                .command(
                    &command("write", "a", json!({"tracks":[{}],"more":false})),
                    &runtime
                )
                .is_err()
        );
        assert_eq!(
            pages
                .command(&command("read", "a", Value::Null), &runtime)
                .unwrap(),
            current
        );
    }
    #[test]
    fn truncated_cache_can_be_reimported_and_clear_persists() {
        let dir = tempfile::tempdir().unwrap();
        std::fs::write(dir.path().join("pages.json"), b"{\"version\":1,").unwrap();
        let runtime = Runtime::new().unwrap();
        let pages = Pages::open(dir.path(), runtime.handle().clone()).unwrap();
        let value = json!({"tracks":[{"urn":"kept"}],"more":false});
        pages
            .command(&command("write", "a", value.clone()), &runtime)
            .unwrap();
        assert_eq!(
            pages
                .command(&command("read", "a", Value::Null), &runtime)
                .unwrap(),
            value
        );
        pages
            .command("{\"operation\":\"clear\"}", &runtime)
            .unwrap();
        drop(pages);
        let pages = Pages::open(dir.path(), runtime.handle().clone()).unwrap();
        assert!(
            pages
                .command(
                    &json!({"operation":"read", "session":"a", "key":"library_LIKES_+0"}).to_string(),
                    &runtime
                )
                .is_err()
        );
        assert!(
            pages
                .command(&command("read", "a", Value::Null), &runtime)
                .unwrap()
                .is_null()
        );
    }
    #[test]
    fn newer_format_is_not_overwritten_on_downgrade() {
        let dir = tempfile::tempdir().unwrap();
        let runtime = Runtime::new().unwrap();
        let bytes = b"{\"version\":2,\"value\":{\"future\":true}}";
        std::fs::write(dir.path().join("pages.json"), bytes).unwrap();
        assert!(Pages::open(dir.path(), runtime.handle().clone()).is_err());
        assert_eq!(std::fs::read(dir.path().join("pages.json")).unwrap(), bytes);
    }
}
