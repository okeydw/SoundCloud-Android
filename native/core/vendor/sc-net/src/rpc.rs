use sc_app::{App, Builder};
use sc_rpc::RpcError;
use serde::Deserialize;
use ts_rs::TS;

use crate::net::Net;

#[derive(Clone, Debug, Deserialize, TS)]
#[serde(rename_all = "camelCase")]
#[ts(rename_all = "camelCase")]
pub struct ImageCacheLimitArgs {
    #[ts(type = "number")]
    pub limit_mb: u64,
}

pub(crate) fn register_methods(app: &mut Builder) {
    app.method("image_cache.size", size)
        .method("image_cache.clear", clear)
        .method("image_cache.enforce_limit", enforce_limit);
}

fn failed(message: String) -> RpcError {
    RpcError::new("image_cache", message)
}

async fn size(app: App, _: ()) -> Result<u64, RpcError> {
    Ok(app.state::<Net>().cache_size().await)
}

async fn clear(app: App, _: ()) -> Result<(), RpcError> {
    app.state::<Net>().clear_cache().await.map_err(failed)
}

async fn enforce_limit(app: App, args: ImageCacheLimitArgs) -> Result<u64, RpcError> {
    app.state::<Net>()
        .enforce_cache_limit(args.limit_mb)
        .await
        .map_err(failed)
}
