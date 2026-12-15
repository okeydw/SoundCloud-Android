use base64::{Engine as _, engine::general_purpose::URL_SAFE_NO_PAD as BASE64_URL};

use super::name::{self, PRO_ZONE};

const CARRY: &str = "/carry/";

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Carried {
    pub node: String,
    pub host: String,
    pub target: String,
}

pub fn pro_route(node: &str) -> String {
    format!("{node}{CARRY}")
}

pub fn through_pro(route: &str, url: &str) -> String {
    format!("{route}{}", BASE64_URL.encode(url))
}

pub fn carried(url: &str) -> Option<Carried> {
    let parsed = url::Url::parse(url).ok()?;
    let host = parsed.host_str()?.to_ascii_lowercase();
    if !name::in_zone(&host, PRO_ZONE) {
        return None;
    }
    let encoded = parsed.path().strip_prefix(CARRY)?;
    let target = String::from_utf8(BASE64_URL.decode(encoded).ok()?).ok()?;
    Some(Carried {
        node: parsed.origin().ascii_serialization(),
        host,
        target,
    })
}
