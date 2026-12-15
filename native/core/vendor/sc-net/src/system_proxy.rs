use std::sync::{Arc, OnceLock};
use std::task::{Context, Poll};

use futures_util::future::{Either, Ready, ready};
use http::{Request, Uri};
use tower::{Layer, Service};
use wreq::Body;

use crate::dns::Fallback;

pub trait SystemProxy: Send + Sync {
    fn proxy_for(&self, uri: &Uri) -> Option<wreq::Proxy>;

    fn env_proxy_set(&self) -> bool {
        false
    }

    fn is_proxied(&self, url: &str) -> bool {
        url.parse::<Uri>()
            .ok()
            .and_then(|uri| self.proxy_for(&uri))
            .is_some()
    }
}

#[derive(Clone)]
pub struct ProxyLayer {
    proxy: Arc<dyn SystemProxy>,
}

#[derive(Clone)]
pub struct ProxyService<S> {
    inner: S,
    proxy: Arc<dyn SystemProxy>,
}

impl ProxyLayer {
    pub fn new(proxy: Arc<dyn SystemProxy>) -> Self {
        Self { proxy }
    }
}

pub fn follow(
    builder: wreq::ClientBuilder,
    dns: &Fallback,
    proxy: Option<&Arc<dyn SystemProxy>>,
) -> wreq::ClientBuilder {
    let builder = builder.dns_resolver(Arc::new(dns.clone()));
    let Some(proxy) = proxy else {
        return builder;
    };
    if proxy.env_proxy_set() {
        return builder;
    }
    builder.no_proxy().layer(ProxyLayer::new(proxy.clone()))
}

impl<S> Layer<S> for ProxyLayer {
    type Service = ProxyService<S>;

    fn layer(&self, inner: S) -> ProxyService<S> {
        ProxyService {
            inner,
            proxy: self.proxy.clone(),
        }
    }
}

impl<S> Service<Request<Body>> for ProxyService<S>
where
    S: Service<Request<Body>>,
    S::Error: From<wreq::Error>,
{
    type Response = S::Response;
    type Error = S::Error;
    type Future = Either<S::Future, Ready<Result<S::Response, S::Error>>>;

    fn poll_ready(&mut self, cx: &mut Context<'_>) -> Poll<Result<(), S::Error>> {
        self.inner.poll_ready(cx)
    }

    fn call(&mut self, request: Request<Body>) -> Self::Future {
        let proxy = self.proxy.proxy_for(request.uri());
        let (Some(proxy), Some(carrier)) = (proxy, carrier()) else {
            return Either::Left(self.inner.call(request));
        };
        match wreq::RequestBuilder::from_parts(carrier.clone(), request.into())
            .proxy(proxy)
            .build()
        {
            Ok(routed) => Either::Left(self.inner.call(routed.into())),
            Err(error) => Either::Right(ready(Err(error.into()))),
        }
    }
}

fn carrier() -> Option<&'static wreq::Client> {
    static CARRIER: OnceLock<Option<wreq::Client>> = OnceLock::new();
    CARRIER
        .get_or_init(|| wreq::Client::builder().no_proxy().build().ok())
        .as_ref()
}

#[cfg(test)]
mod tests {
    use std::sync::Arc;
    use std::sync::atomic::{AtomicBool, Ordering};

    use http::Uri;
    use tokio::io::{AsyncReadExt, AsyncWriteExt};
    use tokio::net::TcpListener;

    use super::{ProxyLayer, SystemProxy};

    struct SwitchProxy {
        on: Arc<AtomicBool>,
        url: String,
    }

    impl SystemProxy for SwitchProxy {
        fn proxy_for(&self, _uri: &Uri) -> Option<wreq::Proxy> {
            self.on
                .load(Ordering::SeqCst)
                .then(|| wreq::Proxy::all(&self.url).unwrap())
        }
    }

    async fn serve(reply: &'static str) -> std::net::SocketAddr {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        tokio::spawn(async move {
            while let Ok((mut socket, _)) = listener.accept().await {
                tokio::spawn(async move {
                    let mut raw = Vec::new();
                    let mut buf = [0u8; 1024];
                    while !raw.windows(4).any(|w| w == b"\r\n\r\n") {
                        let read = socket.read(&mut buf).await.unwrap_or(0);
                        if read == 0 {
                            break;
                        }
                        raw.extend_from_slice(&buf[..read]);
                    }
                    let answer = format!(
                        "HTTP/1.1 200 OK\r\ncontent-length: {}\r\nconnection: close\r\n\r\n{reply}",
                        reply.len()
                    );
                    let _ = socket.write_all(answer.as_bytes()).await;
                });
            }
        });
        addr
    }

    async fn body_of(client: &wreq::Client, url: &str) -> String {
        client.get(url).send().await.unwrap().text().await.unwrap()
    }

    #[tokio::test]
    async fn a_proxy_switched_on_later_carries_the_next_request() {
        let target = format!("http://{}/health", serve("direct").await);
        let proxy_url = format!("http://{}", serve("via proxy").await);
        let on = Arc::new(AtomicBool::new(false));
        let proxy: Arc<dyn SystemProxy> = Arc::new(SwitchProxy {
            on: on.clone(),
            url: proxy_url,
        });
        let client = wreq::Client::builder()
            .no_proxy()
            .layer(ProxyLayer::new(proxy.clone()))
            .build()
            .unwrap();

        assert!(!proxy.is_proxied(&target));
        assert_eq!(body_of(&client, &target).await, "direct");
        on.store(true, Ordering::SeqCst);
        assert!(proxy.is_proxied(&target));
        assert_eq!(body_of(&client, &target).await, "via proxy");
        on.store(false, Ordering::SeqCst);
        assert_eq!(body_of(&client, &target).await, "direct");
    }
}
