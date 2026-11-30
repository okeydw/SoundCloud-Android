package com.scd.android;

import android.app.Activity;
import com.discord.socialsdk.DiscordSocialSdkInit;

public final class DiscordRpc implements PresenceEngine {
    public DiscordRpc() {
        System.loadLibrary("discord_partner_sdk");
        System.loadLibrary("scd_presence");
    }

    @Override public void attach(Activity activity) {
        DiscordSocialSdkInit.setEngineActivity(activity);
    }

    @Override public native void open(long appId);
    @Override public native String tick();
    @Override public native void send(byte[] name, byte[] details, byte[] state, byte[] url, byte[] artwork, long startMs, long endMs);
    @Override public native void clear();
    @Override public native void close();
}
