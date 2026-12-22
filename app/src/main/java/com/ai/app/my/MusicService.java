package com.ai.app.my;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Build;
import android.os.CountDownTimer;
import android.os.IBinder;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import android.util.Size;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.media.app.NotificationCompat.MediaStyle;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class MusicService extends Service {

    public static final String CHANNEL_ID = "media_playback_channel";
    public static final int NOTIFICATION_ID = 701;

    public static MusicService instance;
    public static MediaPlayer mediaPlayer;
    public static List<AudioActivity.AudioModel> queueList = new ArrayList<>();
    public static int currentIndex = -1;
    public static boolean isShuffle = false;
    public static boolean isRepeat = false;
    public static float currentSpeed = 1.0f;

    public static CountDownTimer sleepTimer;
    public static long remainingSleepMillis = 0;

    private MediaSessionCompat mediaSession;

    public interface OnPlayerStateListener {
        void onTrackChanged(int index);
        void onPlayStateChanged(boolean isPlaying);
        void onSleepTick(long millisLeft);
        void onSleepFinished();
    }

    public static OnPlayerStateListener stateListener;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        createNotificationChannel();
        initMediaSession();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Audio Playback", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Background audio playback controls");
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(channel);
        }
    }

    private void initMediaSession() {
        mediaSession = new MediaSessionCompat(this, "SayemBackgroundSession");
        mediaSession.setCallback(new MediaSessionCompat.Callback() {
            @Override public void onPlay() { togglePlayPause(); }
            @Override public void onPause() { togglePlayPause(); }
            @Override public void onSkipToNext() { playNext(); }
            @Override public void onSkipToPrevious() { playPrevious(); }
            @Override public void onSeekTo(long pos) {
                if (mediaPlayer != null) {
                    mediaPlayer.seekTo((int) pos);
                    updateNotification();
                }
            }
        });
        mediaSession.setActive(true);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getAction() != null) {
            String action = intent.getAction();
            if (AudioNotificationReceiver.ACTION_PREV.equals(action)) {
                playPrevious();
            } else if (AudioNotificationReceiver.ACTION_PLAY_PAUSE.equals(action)) {
                togglePlayPause();
            } else if (AudioNotificationReceiver.ACTION_NEXT.equals(action)) {
                playNext();
            }
        }
        return START_NOT_STICKY;
    }

    public void playAtIndex(int index) {
        if (index < 0 || index >= queueList.size()) return;
        currentIndex = index;
        AudioActivity.AudioModel audio = queueList.get(currentIndex);

        try {
            if (mediaPlayer != null) {
                mediaPlayer.stop();
                mediaPlayer.release();
            }
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setDataSource(this, audio.uri);
            mediaPlayer.prepare();

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && currentSpeed != 1.0f) {
                PlaybackParams params = new PlaybackParams();
                params.setSpeed(currentSpeed);
                mediaPlayer.setPlaybackParams(params);
            }

            mediaPlayer.start();
            mediaPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    if (isRepeat) {
                        playAtIndex(currentIndex);
                    } else {
                        playNext();
                    }
                }
            });

            updateNotification();
            if (stateListener != null) {
                stateListener.onTrackChanged(currentIndex);
                stateListener.onPlayStateChanged(true);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void togglePlayPause() {
        if (mediaPlayer == null) return;
        if (mediaPlayer.isPlaying()) {
            mediaPlayer.pause();
            stopForeground(false);
            updateNotification();
            if (stateListener != null) stateListener.onPlayStateChanged(false);
        } else {
            mediaPlayer.start();
            updateNotification();
            if (stateListener != null) stateListener.onPlayStateChanged(true);
        }
    }

    public void playNext() {
        if (queueList.isEmpty()) return;
        if (isShuffle) {
            currentIndex = new Random().nextInt(queueList.size());
        } else {
            currentIndex = (currentIndex + 1) % queueList.size();
        }
        playAtIndex(currentIndex);
    }

    public void playPrevious() {
        if (queueList.isEmpty()) return;
        currentIndex = (currentIndex - 1 + queueList.size()) % queueList.size();
        playAtIndex(currentIndex);
    }

    public void setPlaybackSpeed(float speed) {
        currentSpeed = speed;
        if (mediaPlayer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                PlaybackParams params = mediaPlayer.getPlaybackParams();
                params.setSpeed(currentSpeed);
                mediaPlayer.setPlaybackParams(params);
                updateNotification();
            } catch (Exception ignored) {}
        }
    }

    public void startSleepTimer(long durationMillis) {
        if (sleepTimer != null) sleepTimer.cancel();
        remainingSleepMillis = durationMillis;

        sleepTimer = new CountDownTimer(durationMillis, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                remainingSleepMillis = millisUntilFinished;
                if (stateListener != null) stateListener.onSleepTick(millisUntilFinished);
            }

            @Override
            public void onFinish() {
                remainingSleepMillis = 0;
                if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                    togglePlayPause();
                }
                if (stateListener != null) stateListener.onSleepFinished();
            }
        }.start();
    }

    public void cancelSleepTimer() {
        if (sleepTimer != null) sleepTimer.cancel();
        remainingSleepMillis = 0;
    }

    public void updateNotification() {
        if (currentIndex < 0 || currentIndex >= queueList.size() || mediaPlayer == null) return;
        AudioActivity.AudioModel audio = queueList.get(currentIndex);
        boolean isPlaying = mediaPlayer.isPlaying();
        Bitmap art = extractArt(audio);

        MediaMetadataCompat.Builder metaBuilder = new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, audio.title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, audio.artist)
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, audio.duration);
        if (art != null) metaBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art);
        mediaSession.setMetadata(metaBuilder.build());

        long actions = PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE |
                PlaybackStateCompat.ACTION_SKIP_TO_NEXT | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS |
                PlaybackStateCompat.ACTION_SEEK_TO;
        int state = isPlaying ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED;
        mediaSession.setPlaybackState(new PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(state, mediaPlayer.getCurrentPosition(), currentSpeed)
                .build());

        Intent openIntent = new Intent(this, AudioActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPending = PendingIntent.getActivity(this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE);

        PendingIntent prevPending = PendingIntent.getService(this, 1,
                new Intent(this, MusicService.class).setAction(AudioNotificationReceiver.ACTION_PREV), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent playPausePending = PendingIntent.getService(this, 2,
                new Intent(this, MusicService.class).setAction(AudioNotificationReceiver.ACTION_PLAY_PAUSE), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent nextPending = PendingIntent.getService(this, 3,
                new Intent(this, MusicService.class).setAction(AudioNotificationReceiver.ACTION_NEXT), PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_audio)
                .setContentTitle(audio.title)
                .setContentText(audio.artist)
                .setLargeIcon(art)
                .setContentIntent(contentPending)
                .setOnlyAlertOnce(true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .addAction(R.drawable.ic_prev_modern, "Previous", prevPending)
                .addAction(isPlaying ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern, isPlaying ? "Pause" : "Play", playPausePending)
                .addAction(R.drawable.ic_next_modern, "Next", nextPending)
                .setStyle(new MediaStyle()
                        .setMediaSession(mediaSession.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2));

        if (isPlaying) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIFICATION_ID, builder.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
                } else {
                    startForeground(NOTIFICATION_ID, builder.build());
                }
            } catch (Exception e) {
                NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) nm.notify(NOTIFICATION_ID, builder.build());
            }
        } else {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIFICATION_ID, builder.build());
        }
    }

    private Bitmap extractArt(AudioActivity.AudioModel audio) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                return getContentResolver().loadThumbnail(audio.uri, new Size(300, 300), null);
            } catch (Exception ignored) {}
        }
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(this, audio.uri);
            byte[] art = retriever.getEmbeddedPicture();
            if (art != null) return BitmapFactory.decodeByteArray(art, 0, art.length);
        } catch (Exception ignored) {
        } finally {
            try { retriever.release(); } catch (Exception ignored) {}
        }
        try {
            Uri albumArtUri = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), audio.albumId);
            return BitmapFactory.decodeStream(getContentResolver().openInputStream(albumArtUri));
        } catch (Exception ignored) {}
        return null;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        if (mediaPlayer != null) {
            mediaPlayer.stop();
            mediaPlayer.release();
            mediaPlayer = null;
        }
        stopForeground(true);
        stopSelf();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        instance = null;
        if (mediaSession != null) mediaSession.release();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
