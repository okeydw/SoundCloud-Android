use super::MOST_BODY;
use super::fake_relay::{self, FakeRelay, Kind, Reply};
use crate::edge::{self, Edge, Tier};

const ME: &str = "https://api.scnative.dev/me?x=1";
const TICKET: &str = "https://api.scnative.dev/stream?ticket=t";
const PACKED: [u8; 37] = [
    31, 139, 8, 0, 0, 0, 0, 0, 2, 255, 203, 72, 205, 201, 201, 87, 40, 201, 40, 202, 47, 77, 207,
    80, 40, 40, 202, 7, 0, 172, 255, 34, 226, 17, 0, 0, 0,
];

fn reply(status: u16, headers: &[(&str, &str)], body: &[u8]) -> Reply {
    Reply {
        status,
        headers: headers
            .iter()
            .map(|(name, value)| (name.to_string(), value.to_string()))
            .collect(),
        body: body.to_vec(),
    }
}

async fn node() -> FakeRelay {
    fake_relay::serve(Kind::Staging).await
}

fn client() -> wreq::Client {
    wreq::Client::builder().no_proxy().build().unwrap()
}

#[tokio::test(flavor = "multi_thread")]
async fn a_carried_get_answers_with_the_origin_status_headers_and_body() {
    let node = node().await;
    let headers = [("content-type", "application/json"), ("x-origin", "yes")];
    node.reply(reply(200, &headers, br#"{"ok":true}"#));
    let url = edge::through_pro(&node.route(), ME);
    let request = client().get(&url).header("x-session-id", "s1");

    let answer = node
        .pro(Edge::default())
        .send(request, false)
        .await
        .unwrap();

    assert_eq!(answer.status(), 200);
    assert_eq!(answer.uri().to_string(), ME);
    assert_eq!(answer.headers()["content-type"], "application/json");
    assert_eq!(answer.headers()["x-origin"], "yes");
    assert_eq!(answer.bytes().await.unwrap(), &br#"{"ok":true}"#[..]);
    let seen = node.seen();
    assert_eq!(seen.len(), 1);
    assert_eq!((seen[0].method.as_str(), seen[0].url.as_str()), ("GET", ME));
    assert_eq!(seen[0].header("x-session-id"), Some("s1"));
}

#[tokio::test(flavor = "multi_thread")]
async fn a_post_carries_its_body_and_leaves_the_hop_headers_behind() {
    let node = node().await;
    let url = edge::through_pro(&node.route(), ME);
    let request = client()
        .post(&url)
        .header("connection", "keep-alive")
        .header("content-type", "application/json")
        .body(r#"{"a":1}"#);

    let answer = node
        .pro(Edge::default())
        .send(request, false)
        .await
        .unwrap();

    assert_eq!(answer.status(), 200);
    assert_eq!(node.delivered(), [br#"{"a":1}"#.to_vec()]);
    let seen = &node.seen()[0];
    assert_eq!(seen.method, "POST");
    assert_eq!(seen.header("content-type"), Some("application/json"));
    assert_eq!(seen.header("connection"), None);
    assert_eq!(seen.header("host"), None);
}

#[tokio::test(flavor = "multi_thread")]
async fn only_a_pool_node_carries_and_only_to_our_origins() {
    let node = node().await;
    let pro = node.pro(Edge::default());
    let stranger = edge::pro_route("http://p9.pro.scnative.dev:9");
    for url in [
        edge::through_pro(&stranger, ME),
        edge::through_pro(&node.route(), "https://example.com/x"),
    ] {
        let answer = pro.send(client().get(&url), false).await.unwrap();
        assert_eq!(answer.status(), 403, "{url}");
    }
    assert_eq!(node.opens(), 0);
}

#[tokio::test(flavor = "multi_thread")]
async fn a_body_over_the_limit_never_reaches_the_node() {
    let node = node().await;
    let url = edge::through_pro(&node.route(), ME);
    let request = client().post(&url).body(vec![7u8; MOST_BODY + 1]);

    let answer = node
        .pro(Edge::default())
        .send(request, false)
        .await
        .unwrap();

    assert_eq!(answer.status(), 502);
    assert_eq!(node.opens() + node.stages_opened(), 0);
}

#[tokio::test(flavor = "multi_thread")]
async fn a_failed_node_answers_a_bare_502_the_edge_counts_as_transport() {
    let node = node().await;
    node.fail_opens(1);
    let url = edge::through_pro(&node.route(), ME);

    let answer = node
        .pro(Edge::default())
        .send(client().get(&url), true)
        .await
        .unwrap();

    let status = answer.status().as_u16();
    let content_type = answer.headers().get("content-type");
    assert_eq!((status, content_type), (502, None));
    assert!(edge::transport_failure(Tier::Pro, status, ""));
}

#[tokio::test(flavor = "multi_thread")]
async fn a_redirect_to_our_origin_is_followed_through_the_same_node() {
    let node = node().await;
    node.reply(reply(302, &[("location", "/stream?ticket=t")], b""));
    node.reply(reply(200, &[], b"audio"));
    let url = edge::through_pro(&node.route(), ME);
    let request = client().post(&url).body("x");

    let answer = node.pro(Edge::default()).send(request, true).await.unwrap();

    assert_eq!(answer.status(), 200);
    assert_eq!(answer.uri().to_string(), TICKET);
    assert_eq!(answer.text().await.unwrap(), "audio");
    let seen = node.seen();
    assert_eq!(seen.len(), 2);
    assert_eq!(
        (seen[1].method.as_str(), seen[1].url.as_str()),
        ("GET", TICKET)
    );
}

#[tokio::test(flavor = "multi_thread")]
async fn without_following_a_redirect_comes_back_with_an_absolute_location() {
    let node = node().await;
    node.reply(reply(307, &[("location", "/stream?ticket=t")], b""));
    let url = edge::through_pro(&node.route(), ME);

    let answer = node
        .pro(Edge::default())
        .send(client().get(&url), false)
        .await
        .unwrap();

    assert_eq!(answer.status(), 307);
    assert_eq!(answer.headers()["location"], TICKET);
    assert_eq!(node.opens(), 1);
}

#[tokio::test(flavor = "multi_thread")]
async fn a_redirect_off_our_origins_is_handed_back() {
    let node = node().await;
    let away = "https://cdn.example.com/a.mp3";
    node.reply(reply(302, &[("location", away)], b""));
    let url = edge::through_pro(&node.route(), ME);

    let answer = node
        .pro(Edge::default())
        .send(client().get(&url), true)
        .await
        .unwrap();

    assert_eq!(answer.status(), 302);
    assert_eq!(answer.headers()["location"], away);
    assert_eq!(node.opens(), 1);
}

#[tokio::test(flavor = "multi_thread")]
async fn a_packed_answer_comes_back_unpacked() {
    let node = node().await;
    node.reply(reply(200, &[("content-encoding", "gzip")], &PACKED));
    let url = edge::through_pro(&node.route(), ME);

    let answer = node
        .pro(Edge::default())
        .send(client().get(&url), false)
        .await
        .unwrap();

    assert!(answer.headers().get("content-encoding").is_none());
    assert_eq!(answer.text().await.unwrap(), "hello through pro");
    let asked = node.seen()[0].header("accept-encoding").map(str::to_string);
    assert!(asked.is_some_and(|asked| asked.contains("gzip")));
}

#[tokio::test(flavor = "multi_thread")]
async fn a_url_that_is_not_carried_goes_to_the_client_as_it_is() {
    let node = node().await;
    let request = client().get(format!("{}/health", node.url));

    let answer = node
        .pro(Edge::default())
        .send(request, false)
        .await
        .unwrap();

    assert_eq!(answer.status(), 404);
    assert_eq!(node.opens(), 0);
}
