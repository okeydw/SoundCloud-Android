use base64::{Engine as _, engine::general_purpose::STANDARD};
use sc_api::{Api, ApiError, Call, Endpoints, Session};
use sc_net::{Net, NetConfig};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::ffi::{CStr, CString, c_char};
use std::path::PathBuf;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Mutex, OnceLock};
use std::time::Duration;
use tokio::runtime::Runtime;
use tokio::sync::watch;

pub mod dsp;
mod pages;
pub use dsp::*;
#[cfg(test)]
mod transport_tests;
static CORE: OnceLock<Core> = OnceLock::new();
static INITIALIZING: Mutex<()> = Mutex::new(());

struct Core {
    runtime: Runtime,
    config: Config,
    client: Mutex<Option<Client>>,
    pending: Pending,
    pages: pages::Pages,
}

struct Client {
    session: Option<Session>,
    relays: Vec<String>,
    net: Net,
    api: Api,
}

#[derive(Default)]
struct Pending {
    next: AtomicU64,
    requests: Mutex<HashMap<u64, (watch::Sender<bool>, bool)>>,
}

impl Pending {
    fn prepare(&self) -> u64 {
        let id = self.next.fetch_add(1, Ordering::Relaxed) + 1;
        let (sender, _) = watch::channel(false);
        self.requests
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .insert(id, (sender, false));
        id
    }
    fn start(&self, id: u64) -> Option<watch::Receiver<bool>> {
        let mut requests = self.requests.lock().unwrap_or_else(|e| e.into_inner());
        let (sender, started) = requests.get_mut(&id)?;
        if *started {
            return None;
        }
        *started = true;
        Some(sender.subscribe())
    }
    fn cancel(&self, id: u64) {
        if let Some((sender, _)) = self
            .requests
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .remove(&id)
        {
            sender.send_replace(true);
        }
    }
}

struct RequestGuard<'a>(&'a Pending, u64);
impl Drop for RequestGuard<'_> {
    fn drop(&mut self) {
        self.0.cancel(self.1);
    }
}

#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
struct Config {
    data_dir: PathBuf,
    cache_dir: PathBuf,
    version: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Request {
    id: u64,
    path: String,
    method: String,
    session: Option<String>,
    premium: bool,
    relays: Vec<String>,
    timeout_ms: u64,
}

#[derive(Serialize)]
struct Response {
    status: u16,
    headers: Vec<(String, String)>,
    body: String,
    error: Option<String>,
}

impl Response {
    fn error(error: &str) -> Self {
        Self {
            status: 0,
            headers: vec![],
            body: String::new(),
            error: Some(error.into()),
        }
    }
}

fn initialize(input: &str) -> Result<(), String> {
    let _guard = INITIALIZING
        .lock()
        .map_err(|_| "initialization lock poisoned")?;
    if CORE.get().is_some() {
        return Ok(());
    }
    let config: Config = serde_json::from_str(input).map_err(|_| "invalid core configuration")?;
    if !config.data_dir.is_absolute() || !config.cache_dir.is_absolute() {
        return Err("Core directories must be absolute".into());
    }
    let runtime = tokio::runtime::Builder::new_multi_thread()
        .worker_threads(2)
        .enable_all()
        .build()
        .map_err(|_| "Core runtime unavailable")?;
    let pages = pages::Pages::open(
        &config.data_dir.join("library-v1"),
        runtime.handle().clone(),
    )?;
    CORE.set(Core {
        runtime,
        config,
        pages,
        client: Mutex::new(None),
        pending: Pending::default(),
    })
    .map_err(|_| "Core already initialized".to_string())
}

impl Core {
    fn api(&self, request: &Request) -> Result<Api, &'static str> {
        let session = request.session.as_ref().map(|token| Session {
            token: token.clone(),
            premium: request.premium,
        });
        let mut current = self.client.lock().map_err(|_| "client lock poisoned")?;
        if let Some(client) = current.as_mut()
            && client.relays == request.relays
        {
            if client.session == session {
                return Ok(client.api.clone());
            }
            let _entered = self.runtime.enter();
            let api = Api::new(client.net.clone(), Endpoints::default());
            api.set_session(session.clone());
            client.session = session;
            client.api = api.clone();
            return Ok(api);
        }
        let _entered = self.runtime.enter();
        let mut config =
            NetConfig::new(self.config.data_dir.join("network"), &self.config.cache_dir);
        config.user_agent = format!("SoundCloudMobile/{}", self.config.version);
        config.app_version = self.config.version.clone();
        config.client_prefix = "scm".into();
        config.edge.relays = request.relays.clone();
        let net = Net::new(config).map_err(|_| "Core transport unavailable")?;
        let api = Api::new(net.clone(), Endpoints::default());
        api.set_session(session.clone());
        *current = Some(Client {
            session,
            relays: request.relays.clone(),
            net,
            api: api.clone(),
        });
        Ok(api)
    }
}

fn validate(request: &Request) -> Result<(), &'static str> {
    if !request.path.starts_with('/')
        || request.path.starts_with("//")
        || request.path.contains('\\')
        || request.path.contains('#')
        || request.path.chars().any(char::is_control)
    {
        return Err("invalid API path");
    }
    if !matches!(request.method.as_str(), "GET" | "HEAD") {
        return Err("unsupported API method");
    }
    if request.timeout_ms == 0 || request.timeout_ms > 90_000 {
        return Err("invalid timeout");
    }
    if request
        .session
        .as_ref()
        .is_some_and(|s| s.is_empty() || s.chars().any(char::is_control))
    {
        return Err("invalid session");
    }
    Ok(())
}

fn normalize_relays(relays: &mut Vec<String>) {
    let mut seen = std::collections::HashSet::new();
    relays.retain(|name| {
        name.strip_prefix('r').is_some_and(|digits| {
            (1..=2).contains(&digits.len()) && digits.bytes().all(|c| c.is_ascii_digit())
        }) && seen.insert(name.clone())
    });
}

fn execute(input: &str) -> Response {
    let Some(core) = CORE.get() else {
        return Response::error("Core unavailable");
    };
    let mut request: Request = match serde_json::from_str(input) {
        Ok(request) => request,
        Err(_) => return Response::error("invalid API request"),
    };
    let Some(mut cancelled) = core.pending.start(request.id) else {
        return Response::error("cancelled");
    };
    let _guard = RequestGuard(&core.pending, request.id);
    if let Err(error) = validate(&request) {
        return Response::error(error);
    }
    normalize_relays(&mut request.relays);
    let api = match core.api(&request) {
        Ok(api) => api,
        Err(error) => return Response::error(error),
    };
    core.runtime.block_on(async {
        let mut call = Call::new(request.method.parse().expect("validated method"), request.path);
        call.quiet = true;
        let timeout = Duration::from_millis(request.timeout_ms);
        call.timeout = Some(timeout);
        tokio::select! {
            biased;
            _ = cancelled.changed() => Response::error("cancelled"),
            result = tokio::time::timeout(timeout, api.bytes(call)) => match result {
                Ok(Ok(reply)) => Response { status: reply.status, headers: reply.headers, body: STANDARD.encode(reply.body), error: None },
                Ok(Err(ApiError::Status { status, body, retry_after })) => Response {
                    status,
                    headers: retry_after.map(|seconds| vec![("retry-after".into(), seconds.to_string())]).unwrap_or_default(),
                    body: STANDARD.encode(body), error: None,
                },
                Ok(Err(ApiError::Net { kind, .. })) => Response::error(&format!("Core API transport failed: {kind:?}")),
                Ok(Err(ApiError::Decode(_))) => Response::error("Core API response could not be decoded"),
                Err(_) => Response::error("Core API request timed out"),
            }
        }
    })
}

fn cache(input: &str) -> String {
    let result = CORE
        .get()
        .ok_or_else(|| "Core unavailable".to_string())
        .and_then(|core| core.pages.command(input, &core.runtime));
    match result {
        Ok(value) => serde_json::json!({"value": value}).to_string(),
        Err(error) => serde_json::json!({"error": error}).to_string(),
    }
}

fn guarded(work: impl FnOnce() -> String + std::panic::UnwindSafe) -> *mut c_char {
    let result = std::panic::catch_unwind(work)
        .unwrap_or_else(|_| "{\"error\":\"Core operation panicked\"}".into());
    CString::new(result).unwrap_or_default().into_raw()
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn scd_core_init(input: *const c_char) -> *mut c_char {
    guarded(|| {
        if input.is_null() {
            return "{\"error\":\"null configuration\"}".into();
        }
        match initialize(&unsafe { CStr::from_ptr(input) }.to_string_lossy()) {
            Ok(()) => "{}".into(),
            Err(error) => serde_json::json!({"error": error}).to_string(),
        }
    })
}

#[unsafe(no_mangle)]
pub extern "C" fn scd_core_prepare() -> u64 {
    std::panic::catch_unwind(|| CORE.get().map_or(0, |core| core.pending.prepare())).unwrap_or(0)
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn scd_core_execute(input: *const c_char) -> *mut c_char {
    guarded(|| {
        if input.is_null() {
            return serde_json::to_string(&Response::error("null request")).unwrap();
        }
        serde_json::to_string(&execute(
            &unsafe { CStr::from_ptr(input) }.to_string_lossy(),
        ))
        .unwrap()
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn scd_core_cache(input: *const c_char) -> *mut c_char {
    guarded(|| {
        if input.is_null() {
            return "{\"error\":\"null cache request\"}".into();
        }
        cache(&unsafe { CStr::from_ptr(input) }.to_string_lossy())
    })
}

#[unsafe(no_mangle)]
pub extern "C" fn scd_core_cancel(id: u64) {
    let _ = std::panic::catch_unwind(|| {
        if let Some(core) = CORE.get() {
            core.pending.cancel(id);
        }
    });
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn scd_core_free(value: *mut c_char) {
    if !value.is_null() {
        drop(unsafe { CString::from_raw(value) });
    }
}

#[cfg(target_os = "android")]
mod android;

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn topology_keeps_new_relays_and_ignores_invalid_entries() {
        let mut nodes: Vec<_> = (1..=24).map(|id| format!("r{id}")).collect();
        let expected = nodes.clone();
        nodes.extend(["r1", "r100", "relay.example", "r+3"].map(String::from));
        normalize_relays(&mut nodes);
        assert_eq!(nodes, expected);
        let mut invalid = vec!["bad".to_string()];
        normalize_relays(&mut invalid);
        assert!(invalid.is_empty());
    }
    #[test]
    fn cancellation_before_worker_starts_is_not_lost() {
        let pending = Pending::default();
        let id = pending.prepare();
        pending.cancel(id);
        assert!(pending.start(id).is_none());
        assert!(pending.requests.lock().unwrap().is_empty());
    }
    #[test]
    fn cancellation_is_isolated_and_cannot_restart_a_request() {
        let pending = Pending::default();
        let first = pending.prepare();
        let second = pending.prepare();
        let mut receiver = pending.start(first).unwrap();
        assert!(pending.start(first).is_none());
        pending.cancel(first);
        assert!(*receiver.borrow_and_update());
        assert!(!*pending.start(second).unwrap().borrow());
    }
    #[test]
    fn invalid_paths_and_mutations_never_reach_network() {
        let mut request = Request {
            id: 1,
            path: "/me".into(),
            method: "GET".into(),
            session: None,
            premium: false,
            relays: vec!["r1".into()],
            timeout_ms: 1000,
        };
        assert!(validate(&request).is_ok());
        for path in [
            "https://example.com",
            "//example.com",
            "/\\example.com",
            "/me\r\nx: y",
        ] {
            request.path = path.into();
            assert!(validate(&request).is_err());
        }
        request.path = "/me".into();
        request.method = "POST".into();
        assert!(validate(&request).is_err());
    }
}
