# SoundCloud Mobile Core bridge

Upstream: https://github.com/zxcloli666/SoundCloud-Core

Pinned revision: `0e51d4fa6d555e70d5497a84f054d437f0be0984`. Rust toolchain: `1.99.1`.

## Integration boundary

- `sc-net` and `sc-api` handle online JSON GET requests with automatic relay selection.
- Manual relay selection, offline HTTP reads, mutations, downloads and playback keep their existing mobile implementations.
- `sc-store` stores account-scoped likes and history pages in a separate `soundcloud-core/library-v1` directory.
- Android loads the bridge through JNI. iOS links the same bridge statically through Kotlin cinterop.
- Each request captures its session and has an independent cancellation ID. An account change cannot attach the new session to an older request.
- Connections use HTTP/HTTPS, with no WebSocket transport.

## Compatibility with existing installations

The existing preferences, tokens, queued changes, playlists and downloaded media are not renamed or deleted. Valid legacy pages remain authoritative and are copied into Core when read. Updated pages are written to both stores. If the legacy page is missing or damaged, a valid Core page can restore the displayed list. Failed Core writes do not replace the legacy page with an empty result.

Core uses a hash of the session as the page namespace and does not store the session token in its page file. Logout clears both page stores. Returning to an older app version keeps the legacy pages usable; a subsequent upgrade imports those newer legacy changes again. Unknown newer Core page formats are left untouched and disable initialization instead of being overwritten.

This is a gradual integration. It does not import mobile audio into `sc-cache` or replace the player with Rust. Existing offline paths and cache limits remain in use.

## Local transport patch

`vendor/sc-net` is copied from the pinned revision under its MIT license. Its workspace dependencies are pinned explicitly. The change in `fetch.rs` disables automatic redirects on requests carrying `x-session-id`, including the pro transport, so that custom session headers are not forwarded to a redirected origin. Anonymous redirects retain upstream behavior. A loopback integration test verifies both cases.

## Building and verification

Android needs NDK `30.0.15729638`, CMake `4.1.2`, and Rust targets `aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android`, `i686-linux-android`. Gradle packages both the bridge and the matching `libc++_shared.so`. Use `-PcoreAbis=arm64-v8a` only for local arm64 checks; normal builds include all four ABIs. The bridge is linked for 16 KB page alignment.

iOS needs macOS, Xcode, LLVM/libclang, CMake, Ninja, and Rust targets `aarch64-apple-ios` and `aarch64-apple-ios-sim`. Gradle builds the static library before cinterop processing.

Run `cargo +1.99.1 test --locked --manifest-path native/core/Cargo.toml --lib` for migration, cancellation and transport tests. Mobile JVM tests cover the bridge contract and collection regressions. Real installation upgrades still require a device and the same signing identity as the older app. Native iOS compilation must be verified on macOS.
