package com.ai.app.my;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class AudioNotificationReceiver extends BroadcastReceiver {
    public static final String ACTION_PREV = "com.ai.app.my.ACTION_PREV";
    public static final String ACTION_PLAY_PAUSE = "com.ai.app.my.ACTION_PLAY_PAUSE";
    public static final String ACTION_NEXT = "com.ai.app.my.ACTION_NEXT";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        AudioActivity instance = AudioActivity.activeInstance;
        if (instance == null) return;

        String action = intent.getAction();
        if (ACTION_PREV.equals(action)) {
            instance.playPrevSong();
        } else if (ACTION_PLAY_PAUSE.equals(action)) {
            instance.togglePlayPause();
        } else if (ACTION_NEXT.equals(action)) {
            instance.playNextSong();
        }
    }
}
