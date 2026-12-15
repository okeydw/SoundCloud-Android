mod delivery;
mod discovery;
mod lag;
pub mod link;
mod model;
mod net_watch;
pub mod probe;
mod rounds;

use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::time::{Duration, Instant, SystemTime};

use serde::{Deserialize, Serialize};
use tokio::runtime::Handle;
use tokio::sync::{Notify, broadcast};
use tokio::task::AbortHandle;
use uuid::Uuid;
use wreq::tls::TlsOptions;

use self::delivery::Delivery;
use self::lag::Lag;
use self::model::Topology;
use self::probe::{EndToEnd, Pool};
use crate::dns::{self, Fallback};
use crate::edge::{Edge, overslept};
use crate::events::{HealthSummary, NetEvent};
use crate::pro::ProClient;
use crate::system_proxy::SystemProxy;

const IDENTITY_FILE: &str = "health_identity.json";

#[derive(Deserialize, Serialize)]
struct Identity {
    client_id: String,
}

pub struct HealthHandle {
    agent: AbortHandle,
    watcher: AbortHandle,
    nudge: Arc<Notify>,
}

impl HealthHandle {
    pub fn nudge(&self) {
        self.nudge.notify_one();
    }

    pub fn stop(&self) {
        self.watcher.abort();
        self.agent.abort();
    }
}

pub struct HealthParams {
    pub data_dir: PathBuf,
    pub client_prefix: String,
    pub app_version: String,
    pub user_agent: String,
    pub edge: Edge,
    pub dns: Fallback,
    pub pro: ProClient,
    pub system_proxy: Option<Arc<dyn SystemProxy>>,
    pub events: broadcast::Sender<NetEvent>,
    pub delivery_client: wreq::Client,
    pub probe_client: wreq::Client,
}

struct Agent {
    app_version: String,
    client_id: String,
    edge: Edge,
    dns: Fallback,
    pro: ProClient,
    system_proxy: Option<Arc<dyn SystemProxy>>,
    events: broadcast::Sender<NetEvent>,
    delivery: Delivery,
    probe_client: wreq::Client,
    nudge: Arc<Notify>,
}

pub fn start(params: HealthParams, runtime: &Handle) -> HealthHandle {
    let client_id = load_or_create_identity(&params.data_dir, &params.client_prefix);
    let nudge = Arc::new(Notify::new());
    let watcher_nudge = nudge.clone();
    let watcher = runtime
        .spawn(net_watch::run(watcher_nudge, params.edge.clone()))
        .abort_handle();
    let delivery = Delivery::new(
        params.delivery_client,
        params.edge.clone(),
        params.pro.clone(),
    );
    let agent = Agent {
        app_version: params.app_version,
        client_id,
        edge: params.edge,
        dns: params.dns,
        pro: params.pro,
        system_proxy: params.system_proxy,
        events: params.events,
        delivery,
        probe_client: params.probe_client,
        nudge: nudge.clone(),
    };
    let handle = runtime.spawn(agent.run()).abort_handle();
    HealthHandle {
        agent: handle,
        watcher,
        nudge,
    }
}

pub fn builder(dns: &Fallback, user_agent: &str) -> wreq::ClientBuilder {
    dns::install(wreq::Client::builder(), dns)
        .no_proxy()
        .user_agent(user_agent)
        .connect_timeout(Duration::from_secs(3))
        .tls_options(TlsOptions::builder().pre_shared_key(true).build())
}

pub fn probe_builder(dns: &Fallback, user_agent: &str) -> wreq::ClientBuilder {
    builder(dns, user_agent).pool_max_idle_per_host(0)
}

impl Agent {
    async fn run(self) {
        let mut topology = Topology::bootstrap();
        let mut round = 0usize;
        let mut last_paths = Vec::new();
        let mut last_lost = Vec::new();
        let mut end_to_end = EndToEnd::new();
        let mut lag = Lag::default();
        let mut interval = Duration::ZERO;
        let mut round_ended = SystemTime::now();
        loop {
            let started = Instant::now();
            if overslept(round_ended, SystemTime::now(), interval) {
                tracing::info!("[Health] woke from sleep, this round does not escalate");
                self.edge.settle_network();
                lag.reset();
            }
            round = round.wrapping_add(1);
            let pool = Pool {
                relays: discovery::relays(&self.dns, &topology.relays).await,
                calls: discovery::calls(&self.dns, &topology.call_nodes()).await,
            };
            self.edge.set_pool(
                probe::reaching_main_first(
                    probe::usable_first(&pool.relays, &last_paths, &end_to_end),
                    &last_lost,
                ),
                topology.weighted_calls(&pool.calls),
            );
            self.edge.announce();
            if let Some(fresh) = self.delivery.fetch_topology().await {
                topology = fresh;
            }

            let pros = discovery::pros(&self.dns, &topology.pros).await;
            self.edge.set_pros(pros.clone());
            let (mut paths, lost, probed) = tokio::join!(
                probe::probe_paths(&self.probe_client, &pool, round),
                probe::main_lost(&self.probe_client, &pool.relays),
                probe::probe_end_to_end(&self.probe_client, &pool.relays, round)
            );
            if let Some((node, usable)) = probed {
                end_to_end.insert(node, usable);
            }
            self.edge.set_pool(
                probe::reaching_main_first(
                    probe::usable_first(&pool.relays, &paths, &end_to_end),
                    &lost,
                ),
                Vec::new(),
            );
            let relays_lag = probe::relays_lag(&pool.relays, &paths);
            let pro_paths = probe::probe_pros(&self.pro, &pros, relays_lag).await;
            self.edge
                .set_pros(probe::usable_first(&pros, &pro_paths, &EndToEnd::new()));
            let escalate = lag.round(relays_lag, self.edge.settling());
            if escalate && pro_paths.iter().any(|sample| sample.ok) {
                self.edge
                    .escalate_relayed("health: relays lag on two rounds, pro probes answer");
            }
            paths.extend(pro_paths);
            let early = self
                .delivery
                .report(&topology, &self.client_id, &self.app_version, &paths)
                .await;

            let services = probe::probe_services(
                &self.probe_client,
                &self.edge,
                self.system_proxy.as_ref(),
                &topology,
                &pool,
            )
            .await;
            self.edge.announce();
            let late = self
                .delivery
                .report(&topology, &self.client_id, &self.app_version, &services)
                .await;

            let delivered = early || late;
            let ok = services.iter().filter(|sample| sample.ok).count();
            if !services.is_empty() && ok == 0 {
                let _ = self.events.send(NetEvent::AutoCheckRequested {
                    reason: "health".to_string(),
                });
            }
            let e2e = probe::end_to_end_line(&end_to_end);
            let elapsed_ms = started.elapsed().as_millis() as u64;
            let relays_down = probe::relays_down(&pool.relays, &paths);
            let summary = HealthSummary {
                topology_version: topology.version,
                relays: pool.relays.len(),
                calls: pool.calls.len(),
                samples: paths.len() + services.len(),
                reachable: ok,
                relays_down,
                relays_lag,
                end_to_end: e2e.clone(),
                delivered,
                elapsed_ms,
            };
            let _ = self.events.send(NetEvent::HealthRound(summary));
            if delivered {
                tracing::info!(
                    "[Health] topology={} relays={} calls={} samples={} reachable={} e2e={} delivered={} elapsed={}ms",
                    topology.version,
                    pool.relays.len(),
                    pool.calls.len(),
                    paths.len() + services.len(),
                    ok,
                    e2e,
                    delivered,
                    elapsed_ms
                );
            } else {
                tracing::warn!(
                    "[Health] topology={} relays={} calls={} samples={} reachable={} e2e={} delivered={} elapsed={}ms",
                    topology.version,
                    pool.relays.len(),
                    pool.calls.len(),
                    paths.len() + services.len(),
                    ok,
                    e2e,
                    delivered,
                    elapsed_ms
                );
            }
            last_paths = paths;
            last_lost = lost;

            interval = Duration::from_secs(topology.probe_interval_secs.max(30));
            round_ended = SystemTime::now();
            rounds::wait(&self.nudge, interval, relays_down).await;
        }
    }
}

fn load_or_create_identity(data_dir: &Path, client_prefix: &str) -> String {
    let path = data_dir.join(IDENTITY_FILE);
    if let Ok(raw) = std::fs::read(&path)
        && let Ok(identity) = serde_json::from_slice::<Identity>(&raw)
    {
        let id = identity.client_id.trim();
        if !id.is_empty() && id.len() <= 64 {
            return id.to_string();
        }
    }

    let prefix = client_prefix.trim();
    let client_id = if prefix.is_empty() {
        Uuid::new_v4().to_string()
    } else {
        format!("{prefix}-{}", Uuid::new_v4())
    };
    if let Ok(raw) = serde_json::to_vec(&Identity {
        client_id: client_id.clone(),
    }) {
        let _ = std::fs::create_dir_all(data_dir);
        let temp = path.with_extension("tmp");
        if std::fs::write(&temp, raw).is_ok() && std::fs::rename(&temp, &path).is_err() {
            let _ = std::fs::remove_file(temp);
        }
    }
    client_id
}

#[cfg(test)]
mod tests {
    use std::sync::{Arc, Mutex};

    use rustls::HandshakeKind;
    use tokio::io::{AsyncReadExt, AsyncWriteExt};
    use tokio::net::TcpListener;

    use super::{builder, load_or_create_identity, probe_builder};
    use crate::dns;
    use crate::edge::Edge;
    use crate::test_server::acceptor;

    fn test_dns() -> dns::Fallback {
        dns::build(Edge::default(), None, None, Vec::new())
    }

    async fn tls_server() -> (String, Arc<Mutex<Vec<HandshakeKind>>>) {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let handshakes = Arc::new(Mutex::new(Vec::new()));
        let seen = handshakes.clone();
        let acceptor = acceptor(&[b"http/1.1"]);
        tokio::spawn(async move {
            while let Ok((socket, _)) = listener.accept().await {
                let Ok(mut stream) = acceptor.accept(socket).await else {
                    continue;
                };
                if let Some(kind) = stream.get_ref().1.handshake_kind() {
                    seen.lock().unwrap().push(kind);
                }
                tokio::spawn(async move {
                    let mut request = [0u8; 1024];
                    while stream.read(&mut request).await.is_ok_and(|read| read > 0) {
                        let answer = b"HTTP/1.1 200 OK\r\ncontent-length: 2\r\n\r\nok";
                        if stream.write_all(answer).await.is_err() {
                            return;
                        }
                    }
                });
            }
        });
        (format!("https://{addr}/probe"), handshakes)
    }

    async fn probe_three_times(client: &wreq::Client, url: &str) {
        for _ in 0..3 {
            let body = client.get(url).send().await.unwrap().text().await.unwrap();
            assert_eq!(body, "ok");
        }
    }

    #[tokio::test]
    async fn every_probe_opens_its_own_connection_and_resumes_tls() {
        let (url, handshakes) = tls_server().await;
        let client = probe_builder(&test_dns(), "test")
            .tls_cert_verification(false)
            .build()
            .unwrap();
        probe_three_times(&client, &url).await;
        assert_eq!(
            *handshakes.lock().unwrap(),
            [
                HandshakeKind::Full,
                HandshakeKind::Resumed,
                HandshakeKind::Resumed
            ]
        );
    }

    #[tokio::test]
    async fn the_delivery_client_keeps_one_connection() {
        let (url, handshakes) = tls_server().await;
        let client = builder(&test_dns(), "test")
            .tls_cert_verification(false)
            .build()
            .unwrap();
        probe_three_times(&client, &url).await;
        assert_eq!(*handshakes.lock().unwrap(), [HandshakeKind::Full]);
    }

    #[tokio::test]
    async fn without_the_session_cache_every_probe_pays_a_full_handshake() {
        let (url, handshakes) = tls_server().await;
        let client = wreq::Client::builder()
            .no_proxy()
            .pool_max_idle_per_host(0)
            .tls_cert_verification(false)
            .build()
            .unwrap();
        probe_three_times(&client, &url).await;
        assert_eq!(
            *handshakes.lock().unwrap(),
            [
                HandshakeKind::Full,
                HandshakeKind::Full,
                HandshakeKind::Full
            ]
        );
    }

    #[test]
    fn identity_is_stable_and_anonymous() {
        let dir = std::env::temp_dir().join(format!("sc-health-test-{}", uuid::Uuid::new_v4()));
        std::fs::create_dir_all(&dir).unwrap();
        let first = load_or_create_identity(&dir, "ios");
        let second = load_or_create_identity(&dir, "tauri");
        assert_eq!(first, second);
        assert!(first.starts_with("ios-"));
        assert!(first.len() <= 64);
        std::fs::remove_dir_all(dir).unwrap();

        let desktop_dir =
            std::env::temp_dir().join(format!("sc-health-test-{}", uuid::Uuid::new_v4()));
        std::fs::create_dir_all(&desktop_dir).unwrap();
        let desktop = load_or_create_identity(&desktop_dir, "tauri");
        assert!(desktop.starts_with("tauri-"));
        assert!(desktop.len() <= 64);
        std::fs::remove_dir_all(desktop_dir).unwrap();
    }
}
