use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Duration;

use thiserror::Error;
use tokio::runtime::Handle;
use tokio::sync::broadcast;
use tokio::task::AbortHandle;
use wreq::Response;
use wreq::header::HeaderMap;

use crate::attempt::AttemptRing;
use crate::audio_route;
use crate::dns::{self, Fallback, doh::DohClient};
use crate::edge::{self, Edge, EdgeConfig, Hop, Key, Tier};
use crate::events::NetEvent;
use crate::fetch::{self, FetchRequest, FetchResponse, IDLE_PER_HOST, NetKind};
use crate::health::{self, HealthHandle, HealthParams};
use crate::image_cache::{DEFAULT_UPSTREAM, ImageCache, ImageResult, maintenance};
use crate::pace::{Pace, PaceTracker};
use crate::pro::ProClient;
use crate::proxy::{AssetProxy, ProxyResult};
use crate::relay_speed::RelaySpeed;
use crate::system_proxy::{self, SystemProxy};
use crate::trace::TraceState;
use crate::traced::Tracer;

const MEDIA_CONNECT_TIMEOUT: Duration = Duration::from_secs(8);
const MEDIA_READ_TIMEOUT: Duration = Duration::from_secs(30);
const EVENT_CAPACITY: usize = 64;

#[derive(Debug, Error)]
pub enum NetError {
    #[error("failed to build http client: {0}")]
    Client(#[from] wreq::Error),
}

#[derive(Clone, Default)]
pub struct EdgeInit {
    pub relays: Vec<String>,
    pub calls: Vec<(String, f64)>,
    pub pros: Vec<String>,
}

#[derive(Clone)]
pub struct NetConfig {
    pub data_dir: PathBuf,
    pub assets_dir: PathBuf,
    pub images_dir: PathBuf,
    pub images_upstream: String,
    pub client_prefix: String,
    pub user_agent: String,
    pub app_version: String,
    pub fingerprint: Option<String>,
    pub edge: EdgeInit,
    pub system_proxy: Option<Arc<dyn SystemProxy>>,
    pub dns_not_found_texts: Vec<String>,
}

impl NetConfig {
    pub fn new(data_dir: impl Into<PathBuf>, cache_dir: impl Into<PathBuf>) -> Self {
        let data_dir = data_dir.into();
        let cache_dir = cache_dir.into();
        Self {
            images_dir: data_dir.join("images"),
            images_upstream: DEFAULT_UPSTREAM.to_string(),
            assets_dir: cache_dir.join("assets"),
            data_dir,
            client_prefix: "sc".to_string(),
            user_agent: "SoundCloudDesktop/0.0.0".to_string(),
            app_version: "0.0.0".to_string(),
            fingerprint: None,
            edge: EdgeInit::default(),
            system_proxy: None,
            dns_not_found_texts: Vec::new(),
        }
    }
}

type InflightMap = Arc<Mutex<HashMap<u32, (u64, AbortHandle)>>>;

struct InflightGuard {
    map: InflightMap,
    id: u32,
    seq: u64,
    abort: AbortHandle,
}

impl Drop for InflightGuard {
    fn drop(&mut self) {
        self.abort.abort();
        let mut map = self.map.lock().unwrap_or_else(|poison| poison.into_inner());
        if map.get(&self.id).is_some_and(|(seq, _)| *seq == self.seq) {
            map.remove(&self.id);
        }
    }
}

struct NetInner {
    data_dir: PathBuf,
    client_prefix: String,
    app_version: String,
    user_agent: String,
    fingerprint: Option<String>,
    edge: Edge,
    dns: Fallback,
    doh: DohClient,
    pace: PaceTracker,
    attempts: AttemptRing,
    trace: TraceState,
    tracer: Tracer,
    pro: ProClient,
    relay_speed: RelaySpeed,
    proxy: AssetProxy,
    images: ImageCache,
    events: broadcast::Sender<NetEvent>,
    system_proxy: Option<Arc<dyn SystemProxy>>,
    quick: wreq::Client,
    patient: wreq::Client,
    one_shot: wreq::Client,
    media: wreq::Client,
    health_delivery: wreq::Client,
    health_probe: wreq::Client,
    inflight: InflightMap,
    next_seq: AtomicU64,
    cache_lock: tokio::sync::Mutex<()>,
}

#[derive(Clone)]
pub struct Net(Arc<NetInner>);

impl Net {
    pub fn new(config: NetConfig) -> Result<Self, NetError> {
        let _ = std::fs::create_dir_all(&config.data_dir);
        let _ = std::fs::create_dir_all(&config.assets_dir);
        let _ = std::fs::create_dir_all(&config.images_dir);

        let (events, _) = broadcast::channel(EVENT_CAPACITY);
        let edge = Edge::new(Some(config.data_dir.clone()), events.clone());
        if !config.edge.relays.is_empty() || !config.edge.calls.is_empty() {
            edge.set_pool(config.edge.relays, config.edge.calls);
        }
        if !config.edge.pros.is_empty() {
            edge.set_pros(config.edge.pros);
        }

        let doh = DohClient::new(config.fingerprint.clone());
        let dns = dns::build_with_doh(
            edge.clone(),
            Handle::try_current().ok(),
            doh.clone(),
            config.dns_not_found_texts,
        );
        edge.attach_direct_fail_hook(dns.suspect_hook());

        let pace = PaceTracker::new();
        let attempts = AttemptRing::new();
        let trace = TraceState::new();
        let tracer = Tracer::new(
            edge.clone(),
            attempts.clone(),
            trace.clone(),
            config.app_version.clone(),
        );

        let fp = config.fingerprint.as_deref();
        let proxy_ref = config.system_proxy.as_ref();
        let quick = build_fetch_client(fp, Pace::Quick, IDLE_PER_HOST, &dns, proxy_ref)?;
        let patient = build_fetch_client(fp, Pace::Patient, IDLE_PER_HOST, &dns, proxy_ref)?;
        let one_shot = build_fetch_client(fp, Pace::Patient, 0, &dns, proxy_ref)?;
        let media = build_media_client(fp, &dns, proxy_ref)?;
        let pro = ProClient::build(edge.clone(), &dns, proxy_ref, fp)?;
        let health_delivery = health::builder(&dns, &config.user_agent).build()?;
        let health_probe = health::probe_builder(&dns, &config.user_agent).build()?;
        let relay_speed = RelaySpeed::new(edge.clone(), Some(health_probe.clone()));
        let asset_proxy = AssetProxy::new(
            config.assets_dir,
            media.clone(),
            pro.clone(),
            edge.clone(),
            tracer.clone(),
        );
        let images = ImageCache::new(
            config.images_dir,
            media.clone(),
            pro.clone(),
            edge.clone(),
            tracer.clone(),
            config.images_upstream,
        );

        Ok(Self(Arc::new(NetInner {
            data_dir: config.data_dir,
            client_prefix: config.client_prefix,
            app_version: config.app_version,
            user_agent: config.user_agent,
            fingerprint: config.fingerprint,
            edge,
            dns,
            doh,
            pace,
            attempts,
            trace,
            tracer,
            pro,
            relay_speed,
            proxy: asset_proxy,
            images,
            events,
            system_proxy: config.system_proxy,
            quick,
            patient,
            one_shot,
            media,
            health_delivery,
            health_probe,
            inflight: Arc::new(Mutex::new(HashMap::new())),
            next_seq: AtomicU64::new(1),
            cache_lock: tokio::sync::Mutex::new(()),
        })))
    }

    pub async fn fetch(&self, request: FetchRequest) -> FetchResponse {
        if request.route.is_some() || edge::carried(&request.url).is_some() {
            return self.fetch_hop(request).await;
        }
        match edge::key_of(&request.url) {
            Key::Foreign => self.fetch_hop(request).await,
            Key::Unknown(_) | Key::Service(_) => {
                let hops = self.0.edge.plan(&request.url);
                self.run_hops(hops, request).await
            }
        }
    }

    pub async fn fetch_framed(&self, request: FetchRequest) -> Vec<u8> {
        self.fetch(request).await.to_frame()
    }

    pub async fn fetch_hop(&self, request: FetchRequest) -> FetchResponse {
        let id = request.id;
        let pooled = self.client().clone();
        let fresh = self.0.one_shot.clone();
        let pro = self.0.pro.clone();
        let tracer = self.0.tracer.clone();
        let dns = self.0.dns.clone();
        let pace = self.0.pace.clone();
        self.run_cancellable(id, async move {
            let (head, body) =
                fetch::perform(&pooled, &fresh, &pro, &tracer, &dns, &pace, request).await;
            FetchResponse { head, body }
        })
        .await
    }

    pub(crate) async fn run_hops(&self, hops: Vec<Hop>, request: FetchRequest) -> FetchResponse {
        let id = request.id;
        let quick = self.0.quick.clone();
        let patient = self.0.patient.clone();
        let fresh = self.0.one_shot.clone();
        let pro = self.0.pro.clone();
        let edge = self.0.edge.clone();
        let tracer = self.0.tracer.clone();
        let dns = self.0.dns.clone();
        let pace = self.0.pace.clone();
        self.run_cancellable(id, async move {
            fetch::perform_routed(
                &quick, &patient, &fresh, &pro, &edge, &tracer, &dns, &pace, hops, request,
            )
            .await
        })
        .await
    }

    async fn run_cancellable<F>(&self, id: u32, work: F) -> FetchResponse
    where
        F: std::future::Future<Output = FetchResponse> + Send + 'static,
    {
        let task = tokio::spawn(work);
        let abort = task.abort_handle();
        let seq = self.0.next_seq.fetch_add(1, Ordering::Relaxed);
        {
            let mut map = self
                .0
                .inflight
                .lock()
                .unwrap_or_else(|poison| poison.into_inner());
            map.insert(id, (seq, abort.clone()));
        }
        let guard = InflightGuard {
            map: self.0.inflight.clone(),
            id,
            seq,
            abort,
        };
        let done = task.await;
        drop(guard);
        done.unwrap_or_else(|_| FetchResponse::failed(NetKind::Aborted, "aborted"))
    }

    pub fn cancel(&self, id: u32) {
        let entry = self
            .0
            .inflight
            .lock()
            .unwrap_or_else(|poison| poison.into_inner())
            .remove(&id);
        if let Some((_, handle)) = entry {
            handle.abort();
        }
    }

    pub async fn fetch_image(&self, target_url: &str) -> ImageResult {
        self.0.images.fetch_default(target_url).await
    }

    pub async fn fetch_image_via(&self, target_url: &str, upstreams: &[String]) -> ImageResult {
        self.0.images.fetch(target_url, upstreams).await
    }

    pub async fn fetch_image_encoded(&self, encoded: &str) -> ImageResult {
        self.0.images.handle(encoded).await
    }

    pub async fn fetch_asset(&self, target_url: &str, upstreams: &[String]) -> ProxyResult {
        self.0.proxy.fetch_target(target_url, upstreams).await
    }

    pub async fn fetch_asset_encoded(&self, encoded: &str) -> ProxyResult {
        self.0.proxy.fetch_encoded(encoded).await
    }

    pub async fn relayed_image(&self, target_url: &str, headers: &HeaderMap) -> (u16, Vec<u8>) {
        self.0.images.relayed(target_url, headers).await
    }

    pub async fn cache_size(&self) -> u64 {
        let dirs = self.cache_dirs();
        maintenance::cache_size(&dirs).await
    }

    pub async fn clear_cache(&self) -> Result<(), String> {
        let _guard = self.0.cache_lock.lock().await;
        let dirs = self.cache_dirs();
        maintenance::clear_cache(&dirs).await
    }

    pub async fn enforce_cache_limit(&self, limit_mb: u64) -> Result<u64, String> {
        if limit_mb == 0 {
            return Ok(0);
        }
        let _guard = self.0.cache_lock.lock().await;
        maintenance::enforce_limit(self.cache_dirs(), limit_mb).await
    }

    fn cache_dirs(&self) -> Vec<PathBuf> {
        vec![
            self.0.images.dir().to_path_buf(),
            self.0.proxy.assets_dir().to_path_buf(),
        ]
    }

    pub async fn audio_get_without_redirects(
        &self,
        url: &str,
        session_id: Option<&str>,
    ) -> Result<(Response, Hop), String> {
        audio_route::get_without_redirects(
            &self.0.media,
            &self.0.pro,
            &self.0.edge,
            &self.0.tracer,
            &self.0.relay_speed,
            url,
            session_id,
        )
        .await
    }

    pub async fn audio_get_in_order(
        &self,
        url: &str,
        session_id: Option<&str>,
    ) -> Result<(Response, Hop), String> {
        audio_route::get_in_order(
            &self.0.media,
            &self.0.pro,
            &self.0.edge,
            &self.0.tracer,
            &self.0.relay_speed,
            url,
            session_id,
        )
        .await
    }

    pub async fn audio_first_answer(
        &self,
        hops: &[Hop],
        session_id: Option<&str>,
    ) -> Result<(Response, usize), String> {
        audio_route::first_answer(
            &self.0.media,
            &self.0.pro,
            &self.0.edge,
            &self.0.tracer,
            &self.0.relay_speed,
            hops,
            session_id,
        )
        .await
    }

    pub fn start_health(&self) -> HealthHandle {
        self.start_health_on(&Handle::current())
    }

    pub fn start_health_on(&self, runtime: &Handle) -> HealthHandle {
        health::start(
            HealthParams {
                data_dir: self.0.data_dir.clone(),
                client_prefix: self.0.client_prefix.clone(),
                app_version: self.0.app_version.clone(),
                user_agent: self.0.user_agent.clone(),
                edge: self.0.edge.clone(),
                dns: self.0.dns.clone(),
                pro: self.0.pro.clone(),
                system_proxy: self.0.system_proxy.clone(),
                events: self.0.events.clone(),
                delivery_client: self.0.health_delivery.clone(),
                probe_client: self.0.health_probe.clone(),
            },
            runtime,
        )
    }

    pub fn subscribe(&self) -> broadcast::Receiver<NetEvent> {
        self.0.events.subscribe()
    }

    pub fn request_auto_check(&self, reason: &str) {
        let _ = self.0.events.send(NetEvent::AutoCheckRequested {
            reason: reason.to_string(),
        });
    }

    pub fn edge_config(&self) -> EdgeConfig {
        self.0.edge.config()
    }

    pub fn edge_note(&self, origin: &str, tier: Tier, ok: bool) {
        self.0.edge.edge_note(origin, tier, ok);
    }

    pub fn edge(&self) -> &Edge {
        &self.0.edge
    }

    pub fn dns(&self) -> &Fallback {
        &self.0.dns
    }

    pub fn pro(&self) -> &ProClient {
        &self.0.pro
    }

    pub fn relay_speed(&self) -> &RelaySpeed {
        &self.0.relay_speed
    }

    pub fn tracer(&self) -> &Tracer {
        &self.0.tracer
    }

    pub fn attempts(&self) -> &AttemptRing {
        &self.0.attempts
    }

    pub fn trace_state(&self) -> &TraceState {
        &self.0.trace
    }

    pub fn images(&self) -> &ImageCache {
        &self.0.images
    }

    pub fn asset_proxy(&self) -> &AssetProxy {
        &self.0.proxy
    }

    pub fn client(&self) -> &wreq::Client {
        match self.0.pace.now() {
            Pace::Quick => &self.0.quick,
            Pace::Patient => &self.0.patient,
        }
    }

    pub fn media_client(&self) -> &wreq::Client {
        &self.0.media
    }

    pub fn doh(&self) -> &DohClient {
        &self.0.doh
    }

    pub fn system_proxy(&self) -> Option<&Arc<dyn SystemProxy>> {
        self.0.system_proxy.as_ref()
    }

    pub fn is_proxied(&self, url: &str) -> bool {
        self.0
            .system_proxy
            .as_ref()
            .is_some_and(|proxy| proxy.is_proxied(url))
    }

    pub fn data_dir(&self) -> &std::path::Path {
        &self.0.data_dir
    }

    pub fn app_version(&self) -> &str {
        &self.0.app_version
    }

    pub fn fingerprint(&self) -> Option<&str> {
        self.0.fingerprint.as_deref()
    }
}

fn build_fetch_client(
    fingerprint: Option<&str>,
    pace: Pace,
    idle: usize,
    dns: &Fallback,
    proxy: Option<&Arc<dyn SystemProxy>>,
) -> Result<wreq::Client, wreq::Error> {
    let (_, emulation) = sc_fingerprint::emulation(fingerprint);
    let builder = sc_fingerprint::from_emulation(fetch::pinging(emulation, pace));
    fetch::configured(system_proxy::follow(builder, dns, proxy))
        .pool_max_idle_per_host(idle)
        .build()
}

fn build_media_client(
    fingerprint: Option<&str>,
    dns: &Fallback,
    proxy: Option<&Arc<dyn SystemProxy>>,
) -> Result<wreq::Client, wreq::Error> {
    let (_, emulation) = sc_fingerprint::emulation(fingerprint);
    let builder = sc_fingerprint::from_emulation(fetch::pinging(emulation, Pace::Patient));
    system_proxy::follow(builder, dns, proxy)
        .connect_timeout(MEDIA_CONNECT_TIMEOUT)
        .read_timeout(MEDIA_READ_TIMEOUT)
        .build()
}

#[cfg(test)]
#[path = "net_tests.rs"]
mod tests;
