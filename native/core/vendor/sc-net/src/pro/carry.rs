use std::convert::Infallible;

use bytes::Bytes;
use http::header::{HeaderMap, HeaderName, HeaderValue, LOCATION};
use http::{Request, Response, StatusCode, Uri};
use http_body_util::{BodyExt, Limited};
use tower::ServiceExt;
use tower_http::decompression::Decompression;
use wreq::{Body, RequestBuilder, ResponseBuilderExt};

use super::{Answer, Asked, MOST_BODY, ProClient};
use crate::edge::{self, Carried};

const FOLLOWED: usize = 10;
const NOT_CARRIED: [&str; 5] = [
    "host",
    "connection",
    "content-length",
    "transfer-encoding",
    "keep-alive",
];
const NOT_RETURNED: [&str; 3] = ["connection", "transfer-encoding", "keep-alive"];

impl ProClient {
    pub async fn send(
        &self,
        request: RequestBuilder,
        follow: bool,
    ) -> wreq::Result<wreq::Response> {
        let (client, request) = request.build_split();
        let request = request?;
        match edge::carried(&request.uri().to_string()) {
            Some(carried) => Ok(self.carry(carried, request, follow).await),
            None => client.execute(request).await,
        }
    }

    async fn carry(
        &self,
        carried: Carried,
        mut request: wreq::Request,
        follow: bool,
    ) -> wreq::Response {
        let allowed =
            self.edge.pro_hosts().contains(&carried.host) && edge::is_routed(&carried.target);
        let target = carried.target.parse::<Uri>().ok().filter(|_| allowed);
        let Some(target) = target else {
            return refused(StatusCode::FORBIDDEN).into();
        };
        let Some(body) = bounded(request.body_mut().take()).await else {
            return refused(StatusCode::BAD_GATEWAY).into();
        };
        let mut asked = Request::new(body);
        *asked.method_mut() = request.method().clone();
        *asked.uri_mut() = target;
        *asked.headers_mut() = request.headers().clone();
        let node = carried.node.as_str();
        let opening = tower::service_fn(|asked| self.through(node, asked, follow));
        let Ok(answer) = Decompression::new(opening).oneshot(asked).await;
        answer
            .map(|body| Body::wrap_stream(body.into_data_stream()))
            .into()
    }

    async fn through(
        &self,
        node: &str,
        request: Request<Bytes>,
        follow: bool,
    ) -> Result<Response<Body>, Infallible> {
        let (parts, body) = request.into_parts();
        let mut asked = Asked {
            method: parts.method.to_string(),
            url: parts.uri.to_string(),
            headers: carried_headers(&parts.headers),
            body: (!body.is_empty()).then(|| body.to_vec()),
        };
        let mut followed = 0;
        loop {
            let answer = match self.fetch(node, asked.clone()).await {
                Ok(answer) => answer,
                Err(error) => {
                    tracing::warn!("[pro] {node}: {error}");
                    return Ok(refused(StatusCode::BAD_GATEWAY));
                }
            };
            let next = location(&answer.headers, &asked.url).filter(|next| edge::is_routed(next));
            match next {
                Some(next) if follow && followed < FOLLOWED && redirects(answer.status) => {
                    followed += 1;
                    asked = redirected(asked, answer.status, next);
                }
                _ => return Ok(response(answer, &asked.url)),
            }
        }
    }
}

async fn bounded(body: Option<Body>) -> Option<Bytes> {
    match body {
        None => Some(Bytes::new()),
        Some(body) => Some(
            Limited::new(body, MOST_BODY)
                .collect()
                .await
                .ok()?
                .to_bytes(),
        ),
    }
}

fn carried_headers(headers: &HeaderMap) -> Vec<(String, String)> {
    headers
        .iter()
        .filter(|(name, _)| !NOT_CARRIED.contains(&name.as_str()))
        .filter_map(|(name, value)| {
            Some((name.as_str().to_string(), value.to_str().ok()?.to_string()))
        })
        .collect()
}

fn redirects(status: u16) -> bool {
    matches!(status, 301 | 302 | 303 | 307 | 308)
}

fn redirected(mut asked: Asked, status: u16, next: String) -> Asked {
    let to_get = match status {
        303 => asked.method != "HEAD",
        301 | 302 => asked.method == "POST",
        _ => false,
    };
    if to_get {
        asked.method = "GET".to_string();
        asked.body = None;
    }
    asked.url = next;
    asked
}

fn location(headers: &[(String, String)], base: &str) -> Option<String> {
    headers
        .iter()
        .find(|(name, _)| name.eq_ignore_ascii_case(LOCATION.as_str()))
        .map(|(_, location)| absolute(location, base))
}

fn absolute(location: &str, base: &str) -> String {
    url::Url::parse(base)
        .and_then(|base| base.join(location))
        .map(String::from)
        .unwrap_or_else(|_| location.to_string())
}

fn response(answer: Answer, url: &str) -> Response<Body> {
    let status = StatusCode::from_u16(answer.status).unwrap_or(StatusCode::BAD_GATEWAY);
    let built = Response::builder()
        .status(status)
        .uri(url.parse().unwrap_or_default())
        .body(Body::wrap_stream(answer.body));
    let Ok(mut response) = built else {
        return refused(StatusCode::BAD_GATEWAY);
    };
    for (name, value) in answer.headers {
        if NOT_RETURNED.contains(&name.to_ascii_lowercase().as_str()) {
            continue;
        }
        let value = if name.eq_ignore_ascii_case(LOCATION.as_str()) {
            absolute(&value, url)
        } else {
            value
        };
        if let (Ok(name), Ok(value)) = (
            HeaderName::from_bytes(name.as_bytes()),
            HeaderValue::from_str(&value),
        ) {
            response.headers_mut().append(name, value);
        }
    }
    response
}

fn refused(status: StatusCode) -> Response<Body> {
    let mut response = Response::new(Body::default());
    *response.status_mut() = status;
    response
}
