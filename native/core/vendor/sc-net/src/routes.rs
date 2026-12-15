use sc_app::{App, Builder, Request, Response};

use crate::net::Net;
use crate::proxy::cache_control_for;

pub const IMAGE_ROUTE: &str = "img";
pub const ASSET_ROUTE: &str = "asset";

pub fn register(app: &mut Builder, net: &Net) {
    app.provide(net.clone());
    app.route(IMAGE_ROUTE, image).route(ASSET_ROUTE, asset);
    crate::rpc::register_methods(app);
}

async fn image(app: App, request: Request) -> Response {
    let found = app.state::<Net>().fetch_image_encoded(&request.path).await;
    answer(found.status, &found.content_type, found.data)
}

async fn asset(app: App, request: Request) -> Response {
    let found = app.state::<Net>().fetch_asset_encoded(&request.path).await;
    answer(found.status, &found.content_type, found.data)
}

fn answer(status: u16, content_type: &str, data: Vec<u8>) -> Response {
    Response {
        status,
        ..Response::bytes(content_type, data)
    }
    .header("cache-control", cache_control_for(status))
}
