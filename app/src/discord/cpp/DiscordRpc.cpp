#include <jni.h>
#include <mutex>
#include <string>
#define DISCORDPP_IMPLEMENTATION
#include <discordpp.h>
#include "ListeningActivity.hpp"

namespace {
std::recursive_mutex stateMutex;
std::unique_ptr<discordpp::Client> client;
uint64_t revision = 0;
const char* status = "ready";

std::string bytes(JNIEnv* env, jbyteArray data) {
    if (!data) return {};
    const auto length = env->GetArrayLength(data);
    if (length <= 0) return {};
    std::string result(static_cast<size_t>(length), '\x00');
    env->GetByteArrayRegion(data, 0, length, reinterpret_cast<jbyte*>(result.data()));
    return result;
}

void resetClientLocked() {
    if (client) {
        client->ClearRichPresence();
        discordpp::RunCallbacks();
        client.reset();
    }
}
}

extern "C" JNIEXPORT void JNICALL Java_com_scd_android_DiscordRpc_open(JNIEnv*, jobject, jlong appId) {
    try {
        std::lock_guard<std::recursive_mutex> lock(stateMutex);
        resetClientLocked();
        client = std::make_unique<discordpp::Client>();
        client->SetApplicationId(static_cast<uint64_t>(appId));
        ++revision;
        status = "ready";
    } catch (...) {
        std::lock_guard<std::recursive_mutex> lock(stateMutex);
        client.reset();
        ++revision;
        status = "error";
    }
}

extern "C" JNIEXPORT jstring JNICALL Java_com_scd_android_DiscordRpc_tick(JNIEnv* env, jobject) {
    try {
        std::lock_guard<std::recursive_mutex> lock(stateMutex);
        discordpp::RunCallbacks();
        return env->NewStringUTF(status);
    } catch (...) {
        return env->NewStringUTF("error");
    }
}

extern "C" JNIEXPORT void JNICALL Java_com_scd_android_DiscordRpc_send(
    JNIEnv* env, jobject, jbyteArray name, jbyteArray details, jbyteArray state, jbyteArray url,
    jbyteArray artwork, jlong startMs, jlong endMs) {
    try {
        std::lock_guard<std::recursive_mutex> lock(stateMutex);
        if (!client) return;
        const auto pending = ++revision;
        status = "sending";
        client->UpdateRichPresence(listening(bytes(env, name), bytes(env, details), bytes(env, state), bytes(env, url),
                                           bytes(env, artwork), startMs, endMs),
            [pending](discordpp::ClientResult result) {
                std::lock_guard<std::recursive_mutex> cbLock(stateMutex);
                if (pending == revision) status = result.Successful() ? "connected" : "error";
            });
    } catch (...) {
        std::lock_guard<std::recursive_mutex> lock(stateMutex);
        status = "error";
    }
}

extern "C" JNIEXPORT void JNICALL Java_com_scd_android_DiscordRpc_clear(JNIEnv*, jobject) {
    try {
        std::lock_guard<std::recursive_mutex> lock(stateMutex);
        ++revision;
        if (client) client->ClearRichPresence();
        status = "ready";
    } catch (...) {
        std::lock_guard<std::recursive_mutex> lock(stateMutex);
        status = "error";
    }
}

extern "C" JNIEXPORT void JNICALL Java_com_scd_android_DiscordRpc_close(JNIEnv*, jobject) {
    try {
        std::lock_guard<std::recursive_mutex> lock(stateMutex);
        ++revision;
        resetClientLocked();
        status = "ready";
    } catch (...) {
        std::lock_guard<std::recursive_mutex> lock(stateMutex);
        client.reset();
        status = "ready";
    }
}
