#include <jni.h>
#define DISCORDPP_IMPLEMENTATION
#include <discordpp.h>
#include "ListeningActivity.hpp"

namespace {
std::unique_ptr<discordpp::Client> client;
uint64_t revision = 0;
const char* status = "ready";

std::string bytes(JNIEnv* env, jbyteArray data) {
    const auto length = env->GetArrayLength(data);
    std::string result(length, '\x00');
    if (length) env->GetByteArrayRegion(data, 0, length, reinterpret_cast<jbyte*>(result.data()));
    return result;
}
}

extern "C" JNIEXPORT void JNICALL Java_com_scd_android_DiscordRpc_open(JNIEnv*, jobject, jlong appId) {
    client = std::make_unique<discordpp::Client>();
    client->SetApplicationId(static_cast<uint64_t>(appId));
    ++revision;
    status = "ready";
}

extern "C" JNIEXPORT jstring JNICALL Java_com_scd_android_DiscordRpc_tick(JNIEnv* env, jobject) {
    discordpp::RunCallbacks();
    return env->NewStringUTF(status);
}

extern "C" JNIEXPORT void JNICALL Java_com_scd_android_DiscordRpc_send(
    JNIEnv* env, jobject, jbyteArray name, jbyteArray details, jbyteArray state, jbyteArray url,
    jbyteArray artwork, jlong startMs, jlong endMs) {
    if (!client) return;
    const auto pending = ++revision;
    status = "sending";
    client->UpdateRichPresence(listening(bytes(env, name), bytes(env, details), bytes(env, state), bytes(env, url),
                                       bytes(env, artwork), startMs, endMs),
        [pending](discordpp::ClientResult result) {
            if (pending == revision) status = result.Successful() ? "connected" : "error";
        });
}

extern "C" JNIEXPORT void JNICALL Java_com_scd_android_DiscordRpc_clear(JNIEnv*, jobject) {
    ++revision;
    if (client) client->ClearRichPresence();
    status = "ready";
}

extern "C" JNIEXPORT void JNICALL Java_com_scd_android_DiscordRpc_close(JNIEnv*, jobject) {
    ++revision;
    if (client) client->ClearRichPresence();
    client.reset();
    status = "ready";
}
