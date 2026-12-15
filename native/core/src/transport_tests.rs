use sc_net::{FetchRequest, Head, Net, NetConfig};
use std::sync::{
    Arc,
    atomic::{AtomicUsize, Ordering},
};
use tokio::io::{AsyncReadExt, AsyncWriteExt};

#[tokio::test]
async fn authenticated_redirect_stops_and_anonymous_redirect_still_works() {
    let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
    let address = listener.local_addr().unwrap();
    let destination_hits = Arc::new(AtomicUsize::new(0));
    let hits = destination_hits.clone();
    let server = tokio::spawn(async move {
        loop {
            let (mut socket, _) = listener.accept().await.unwrap();
            let mut request = Vec::new();
            loop {
                let mut chunk = [0; 1024];
                let count = socket.read(&mut chunk).await.unwrap();
                if count == 0 {
                    break;
                }
                request.extend_from_slice(&chunk[..count]);
                if request.windows(4).any(|s| s == b"\r\n\r\n") {
                    break;
                }
            }
            let response = if request.starts_with(b"GET /start ") {
                format!(
                    "HTTP/1.1 302 Found\r\nLocation: http://{address}/end\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                )
            } else {
                hits.fetch_add(1, Ordering::SeqCst);
                "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok".into()
            };
            socket.write_all(response.as_bytes()).await.unwrap();
        }
    });
    let dir = tempfile::tempdir().unwrap();
    let net = Net::new(NetConfig::new(
        dir.path().join("data"),
        dir.path().join("cache"),
    ))
    .unwrap();
    for (id, authenticated, expected) in [(1, true, 302), (2, false, 200)] {
        let response = net
            .fetch(FetchRequest {
                id,
                url: format!("http://{address}/start"),
                method: "GET".into(),
                headers: if authenticated {
                    vec![("X-Session-Id".into(), "test-session".into())]
                } else {
                    vec![]
                },
                body: None,
                timeout_ms: Some(3000),
                route: None,
                long_poll: false,
                trace: None,
            })
            .await;
        assert!(
            matches!(response.head, Head::Answer { status, .. } if status == expected),
            "{:?}",
            response.head
        );
        assert_eq!(
            destination_hits.load(Ordering::SeqCst),
            usize::from(!authenticated)
        );
    }
    server.abort();
}
