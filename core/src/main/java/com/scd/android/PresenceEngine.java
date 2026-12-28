package com.scd.android;

import android.app.Activity;

public interface PresenceEngine {
    void attach(Activity activity);
    void open(long appId);
    String tick();
    void send(byte[] name, byte[] details, byte[] state, byte[] url, byte[] artwork, long startMs, long endMs);
    void clear();
    void close();
}
