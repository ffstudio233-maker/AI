package com.ai.app.my;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.Virtualizer;
import android.net.Uri;
import android.os.Build;
import android.os.CountDownTimer;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class Music2Service extends Service {

    public static final String CHANNEL_ID = "music2_system_media_channel";
    public static final int NOTIF_ID = 202;

    public static final String ACTION_PLAY_PAUSE = "com.ai.app.my.M2_PLAY_PAUSE";
    public static final String ACTION_NEXT = "com.ai.app.my.M2_NEXT";
    public static final String ACTION_PREV = "com.ai.app.my.M2_PREV";
    public static final String ACTION_STOP = "com.ai.app.my.M2_STOP";
    public static final String EXTRA_PLAY_INDEX_ON_START = "extra_play_index_on_start";

    public static class TrackItem {
        public String title;
        public String artist;
        public String path;
        public Uri uri;
        public long duration;
        public long size;

        public TrackItem(String title, String artist, String path, Uri uri, long duration, long size) {
            this.title = title != null ? title : "Unknown Track";
            this.artist = artist != null ? artist : "Unknown Artist";
            this.path = path;
            this.uri = uri;
            this.duration = duration;
            this.size = size;
        }
    }

    public interface OnMusic2StateListener {
        void onTrackChanged(int index);
        void onPlayStateChanged(boolean isPlaying);
        void onSleepTick(long millisLeft);
        void onSleepFinished();
    }

    public static Music2Service instance;
    public static MediaPlayer mediaPlayer;
    public static List<TrackItem> queueList = new ArrayList<>();
    public static int currentIndex = -1;
    public static String sourceTitle = "NOW PLAYING";

    public static boolean isShuffle = false;
    public static boolean isRepeat = false;
    public static float currentSpeed = 1.0f;
    public static long remainingSleepMillis = 0;

    public static Equalizer equalizer;
    public static BassBoost bassBoost;
    public static Virtualizer virtualizer;
    public static boolean isEqEnabled = false;
    public static short bassStrength = 0;
    public static short virtualizerStrength = 0;
    public static short[] bandLevels = new short[5];

    public static OnMusic2StateListener stateListener;
    private CountDownTimer sleepTimer;
    private MediaSessionCompat mediaSession;
    private Handler notifHandler = new Handler(Looper.getMainLooper());

    private AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;
    private boolean pausedByAudioFocus = false;

    private final AudioManager.OnAudioFocusChangeListener focusChangeListener =
            new AudioManager.OnAudioFocusChangeListener() {
                @Override
                public void onAudioFocusChange(int focusChange) {
                    if (focusChange == AudioManager.AUDIOFOCUS_LOSS
                            || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                            pausedByAudioFocus = true;
                            pausePlaybackInternal();
                        }
                    } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                        if (mediaPlayer != null) {
                            try { mediaPlayer.setVolume(0.2f, 0.2f); } catch (Exception ignored) {}
                        }
                    } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
                        if (mediaPlayer != null) {
                            try { mediaPlayer.setVolume(1.0f, 1.0f); } catch (Exception ignored) {}
                            if (pausedByAudioFocus && !mediaPlayer.isPlaying()) {
                                pausedByAudioFocus = false;
                                resumePlaybackInternal();
                            }
                        }
                    }
                }
            };

    private final Runnable notifProgressRunnable = new Runnable() {
        @Override
        public void run() {
            if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                updateNotification();
                notifHandler.postDelayed(this, 1000);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        NexFileCommandBus.ensureRegistered(this);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        createNotificationChannel();
        initMediaSession();
    }

    public static int getCurrentAudioSessionId() {
        if (mediaPlayer == null) return 0;
        try {
            int id = mediaPlayer.getAudioSessionId();
            return Math.max(0, id);
        } catch (Exception ignored) {
            return 0;
        }
    }

    private void stopVideoMusicServiceIfRunning() {
        if (VideoMusicService.instance != null) {
            VideoMusicService.instance.stopAudioAndService();
        } else if (VideoMusicService.mediaPlayer != null) {
            try {
                if (VideoMusicService.mediaPlayer.isPlaying()) {
                    VideoMusicService.mediaPlayer.stop();
                }
                VideoMusicService.mediaPlayer.release();
            } catch (Exception ignored) {}
            VideoMusicService.mediaPlayer = null;
            VideoMusicService.isBackgroundAudioEnabled = false;
        }
    }

    private boolean requestMusicAudioFocus() {
        if (audioManager == null) return true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build();
            audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener(focusChangeListener)
                    .build();
            int res = audioManager.requestAudioFocus(audioFocusRequest);
            return res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        } else {
            int res = audioManager.requestAudioFocus(
                    focusChangeListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
            );
            return res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        }
    }

    private void abandonMusicAudioFocus() {
        if (audioManager == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (audioFocusRequest != null) {
                audioManager.abandonAudioFocusRequest(audioFocusRequest);
            }
        } else {
            audioManager.abandonAudioFocus(focusChangeListener);
        }
    }

    private void initMediaSession() {
        mediaSession = new MediaSessionCompat(this, "Music2Session");
        mediaSession.setActive(true);
        mediaSession.setCallback(new MediaSessionCompat.Callback() {
            @Override
            public void onPlay() {
                if (mediaPlayer != null && !mediaPlayer.isPlaying()) togglePlayPause();
            }

            @Override
            public void onPause() {
                if (mediaPlayer != null && mediaPlayer.isPlaying()) togglePlayPause();
            }

            @Override
            public void onSkipToNext() {
                playNext();
            }

            @Override
            public void onSkipToPrevious() {
                playPrevious();
            }

            @Override
            public void onSeekTo(long pos) {
                if (mediaPlayer != null) {
                    mediaPlayer.seekTo((int) pos);
                    updateNotification();
                }
            }
        });
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            if (intent.hasExtra(EXTRA_PLAY_INDEX_ON_START)) {
                int idx = intent.getIntExtra(EXTRA_PLAY_INDEX_ON_START, 0);
                if (!queueList.isEmpty()) {
                    playAtIndex(idx);
                }
            } else if (intent.getAction() != null) {
                String action = intent.getAction();
                if (ACTION_PLAY_PAUSE.equals(action)) togglePlayPause();
                else if (ACTION_NEXT.equals(action)) playNext();
                else if (ACTION_PREV.equals(action)) playPrevious();
                else if (ACTION_STOP.equals(action)) stopPlaybackAndService();
            }
        }
        return START_STICKY;
    }

    public void pausePlayback() {
        pausedByAudioFocus = false;
        pausePlaybackInternal();
    }

    public void resumePlayback() {
        if (mediaPlayer == null) {
            if (!queueList.isEmpty()) playAtIndex(Math.max(0, currentIndex));
            return;
        }
        if (!mediaPlayer.isPlaying()) {
            resumePlaybackInternal();
        }
    }

    public void seekByMs(int deltaMs) {
        if (mediaPlayer == null) return;
        try {
            int dur = mediaPlayer.getDuration();
            int cur = mediaPlayer.getCurrentPosition();
            int target = Math.max(0, cur + deltaMs);
            if (dur > 0) target = Math.min(dur, target);
            mediaPlayer.seekTo(target);
            updateNotification();
        } catch (Exception ignored) {}
    }

    public void seekToMs(int posMs) {
        if (mediaPlayer == null) return;
        try {
            int dur = mediaPlayer.getDuration();
            int target = Math.max(0, posMs);
            if (dur > 0) target = Math.min(dur, target);
            mediaPlayer.seekTo(target);
            updateNotification();
        } catch (Exception ignored) {}
    }

    public void playAtIndex(int index) {
        if (queueList == null || queueList.isEmpty()) return;
        if (index < 0) index = queueList.size() - 1;
        if (index >= queueList.size()) index = 0;

        stopVideoMusicServiceIfRunning();
        currentIndex = index;
        final TrackItem track = queueList.get(currentIndex);

        try {
            requestMusicAudioFocus();
            pausedByAudioFocus = false;

            releaseAudioEffects();
            if (mediaPlayer != null) {
                try {
                    mediaPlayer.setOnCompletionListener(null);
                    if (mediaPlayer.isPlaying()) mediaPlayer.stop();
                } catch (Exception ignored) {}
                try { mediaPlayer.release(); } catch (Exception ignored) {}
                mediaPlayer = null;
            }

            MediaPlayer newPlayer = new MediaPlayer();
            if (track.path != null) newPlayer.setDataSource(track.path);
            else if (track.uri != null) newPlayer.setDataSource(this, track.uri);
            else {
                newPlayer.release();
                return;
            }

            newPlayer.prepare();
            mediaPlayer = newPlayer;

            if (track.duration <= 0 && mediaPlayer.getDuration() > 0) {
                track.duration = mediaPlayer.getDuration();
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && currentSpeed != 1.0f) {
                try {
                    PlaybackParams params = mediaPlayer.getPlaybackParams();
                    params.setSpeed(currentSpeed);
                    mediaPlayer.setPlaybackParams(params);
                } catch (Exception ignored) {}
            }

            int sessionId = mediaPlayer.getAudioSessionId();
            setupAudioEffects(sessionId);
            mediaPlayer.start();

            mediaPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    stopNotifProgressLoop();
                    if (isRepeat) playAtIndex(currentIndex);
                    else playNext();
                }
            });

            updateNotification();
            startNotifProgressLoop();

            if (stateListener != null) {
                stateListener.onTrackChanged(currentIndex);
                stateListener.onPlayStateChanged(true);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void pausePlaybackInternal() {
        if (mediaPlayer != null && mediaPlayer.isPlaying()) {
            try { mediaPlayer.pause(); } catch (Exception ignored) {}
        }
        stopNotifProgressLoop();
        updateNotification();
        if (stateListener != null) stateListener.onPlayStateChanged(false);
    }

    private void resumePlaybackInternal() {
        stopVideoMusicServiceIfRunning();
        if (mediaPlayer != null && !mediaPlayer.isPlaying()) {
            requestMusicAudioFocus();
            try {
                if (mediaPlayer.getAudioSessionId() > 0) {
                    setupAudioEffects(mediaPlayer.getAudioSessionId());
                }
                mediaPlayer.start();
            } catch (Exception ignored) {}
        }
        startNotifProgressLoop();
        updateNotification();
        if (stateListener != null) stateListener.onPlayStateChanged(true);
    }

    public void pauseForVideoPlayback() {
        pausedByAudioFocus = false;
        pausePlaybackInternal();
        abandonMusicAudioFocus();
    }

    private void startNotifProgressLoop() {
        notifHandler.removeCallbacks(notifProgressRunnable);
        notifHandler.postDelayed(notifProgressRunnable, 1000);
    }

    private void stopNotifProgressLoop() {
        notifHandler.removeCallbacks(notifProgressRunnable);
    }

    private void setupAudioEffects(int audioSessionId) {
        if (audioSessionId <= 0) return;
        releaseAudioEffects();
        try {
            equalizer = new Equalizer(0, audioSessionId);
            equalizer.setEnabled(isEqEnabled);
            short bands = equalizer.getNumberOfBands();
            for (short i = 0; i < bands && i < bandLevels.length; i++) {
                equalizer.setBandLevel(i, bandLevels[i]);
            }

            bassBoost = new BassBoost(0, audioSessionId);
            bassBoost.setEnabled(isEqEnabled);
            if (bassBoost.getStrengthSupported()) bassBoost.setStrength(bassStrength);

            virtualizer = new Virtualizer(0, audioSessionId);
            virtualizer.setEnabled(isEqEnabled);
            if (virtualizer.getStrengthSupported()) virtualizer.setStrength(virtualizerStrength);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void applyEqualizerValues() {
        try {
            if (equalizer != null) {
                equalizer.setEnabled(isEqEnabled);
                short bands = equalizer.getNumberOfBands();
                for (short i = 0; i < bands && i < bandLevels.length; i++) {
                    equalizer.setBandLevel(i, bandLevels[i]);
                }
            }
            if (bassBoost != null) {
                bassBoost.setEnabled(isEqEnabled);
                if (bassBoost.getStrengthSupported()) bassBoost.setStrength(bassStrength);
            }
            if (virtualizer != null) {
                virtualizer.setEnabled(isEqEnabled);
                if (virtualizer.getStrengthSupported()) virtualizer.setStrength(virtualizerStrength);
            }
        } catch (Exception ignored) {}
    }

    private void releaseAudioEffects() {
        try {
            if (equalizer != null) { equalizer.release(); equalizer = null; }
            if (bassBoost != null) { bassBoost.release(); bassBoost = null; }
            if (virtualizer != null) { virtualizer.release(); virtualizer = null; }
        } catch (Exception ignored) {}
    }

    public void togglePlayPause() {
        if (mediaPlayer == null) {
            if (!queueList.isEmpty()) playAtIndex(Math.max(0, currentIndex));
            return;
        }
        if (mediaPlayer.isPlaying()) {
            pausedByAudioFocus = false;
            pausePlaybackInternal();
        } else {
            resumePlaybackInternal();
        }
    }

    public void playNext() {
        if (queueList.isEmpty()) return;
        if (isShuffle && queueList.size() > 1) {
            playAtIndex(new Random().nextInt(queueList.size()));
        } else {
            playAtIndex((currentIndex + 1) % queueList.size());
        }
    }

    public void playPrevious() {
        if (queueList.isEmpty()) return;
        playAtIndex((currentIndex - 1 + queueList.size()) % queueList.size());
    }

    public void setPlaybackSpeed(float speed) {
        currentSpeed = speed;
        if (mediaPlayer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                boolean wasPlaying = mediaPlayer.isPlaying();
                PlaybackParams params = mediaPlayer.getPlaybackParams();
                params.setSpeed(speed);
                mediaPlayer.setPlaybackParams(params);
                if (!wasPlaying) mediaPlayer.pause();
                updateNotification();
            } catch (Exception ignored) {}
        }
    }

    public void startSleepTimer(long millis) {
        cancelSleepTimer();
        remainingSleepMillis = millis;
        sleepTimer = new CountDownTimer(millis, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                remainingSleepMillis = millisUntilFinished;
                if (stateListener != null) stateListener.onSleepTick(millisUntilFinished);
            }

            @Override
            public void onFinish() {
                remainingSleepMillis = 0;
                pausedByAudioFocus = false;
                pausePlaybackInternal();
                if (stateListener != null) stateListener.onSleepFinished();
            }
        }.start();
    }

    public void cancelSleepTimer() {
        if (sleepTimer != null) {
            sleepTimer.cancel();
            sleepTimer = null;
        }
        remainingSleepMillis = 0;
    }

    private Bitmap extractArtBitmap(TrackItem track) {
        if (track.path == null) return null;
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(track.path);
            byte[] bytes = mmr.getEmbeddedPicture();
            if (bytes != null) return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Exception ignored) {
        } finally {
            try { mmr.release(); } catch (Exception ignored) {}
        }
        return null;
    }

    public void updateNotification() {
        if (currentIndex < 0 || currentIndex >= queueList.size()) return;
        TrackItem track = queueList.get(currentIndex);
        boolean isPlaying = false;
        long pos = 0L;
        long dur = track.duration;

        if (mediaPlayer != null) {
            try {
                isPlaying = mediaPlayer.isPlaying();
                pos = mediaPlayer.getCurrentPosition();
                if (mediaPlayer.getDuration() > 0) {
                    dur = mediaPlayer.getDuration();
                    track.duration = dur;
                }
            } catch (Exception ignored) {}
        }

        Bitmap largeArt = extractArtBitmap(track);

        if (mediaSession != null) {
            MediaMetadataCompat.Builder meta = new MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, track.title)
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, track.artist)
                    .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, dur);
            if (largeArt != null) {
                meta.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, largeArt);
            }
            mediaSession.setMetadata(meta.build());

            int state = isPlaying ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED;
            PlaybackStateCompat pbState = new PlaybackStateCompat.Builder()
                    .setActions(PlaybackStateCompat.ACTION_PLAY
                            | PlaybackStateCompat.ACTION_PAUSE
                            | PlaybackStateCompat.ACTION_PLAY_PAUSE
                            | PlaybackStateCompat.ACTION_SKIP_TO_NEXT
                            | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                            | PlaybackStateCompat.ACTION_SEEK_TO)
                    .setState(state, pos, isPlaying ? currentSpeed : 0f)
                    .build();
            mediaSession.setPlaybackState(pbState);
        }

        Intent openIntent = new Intent(this, AudioPlayerActivity.class);
        PendingIntent contentPi = PendingIntent.getActivity(this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        PendingIntent prevPi = PendingIntent.getService(this, 11, new Intent(this, Music2Service.class).setAction(ACTION_PREV), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent playPi = PendingIntent.getService(this, 12, new Intent(this, Music2Service.class).setAction(ACTION_PLAY_PAUSE), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent nextPi = PendingIntent.getService(this, 13, new Intent(this, Music2Service.class).setAction(ACTION_NEXT), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stopPi = PendingIntent.getService(this, 14, new Intent(this, Music2Service.class).setAction(ACTION_STOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_audio)
                .setContentTitle(track.title)
                .setContentText(track.artist)
                .setSubText(sourceTitle)
                .setContentIntent(contentPi)
                .setDeleteIntent(stopPi)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(isPlaying)
                .setOnlyAlertOnce(true)
                .addAction(R.drawable.ic_prev_modern, "Prev", prevPi)
                .addAction(isPlaying ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern, isPlaying ? "Pause" : "Play", playPi)
                .addAction(R.drawable.ic_next_modern, "Next", nextPi)
                .setStyle(new androidx.media.app.NotificationCompat.MediaStyle()
                        .setMediaSession(mediaSession.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2));

        if (largeArt != null) {
            builder.setLargeIcon(largeArt);
        }

        Notification notification = builder.build();
        startForeground(NOTIF_ID, notification);
    }

    private void stopPlaybackAndService() {
        stopNotifProgressLoop();
        cancelSleepTimer();
        releaseAudioEffects();
        abandonMusicAudioFocus();
        if (mediaPlayer != null) {
            try { mediaPlayer.stop(); mediaPlayer.release(); } catch (Exception ignored) {}
            mediaPlayer = null;
        }
        if (mediaSession != null) {
            mediaSession.setActive(false);
            mediaSession.release();
        }
        stopForeground(true);
        stopSelf();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "System Media Controls",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("System media playback notification controls");
            channel.setShowBadge(false);
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        stopNotifProgressLoop();
        cancelSleepTimer();
        releaseAudioEffects();
        abandonMusicAudioFocus();
        if (mediaPlayer != null) {
            try { mediaPlayer.release(); } catch (Exception ignored) {}
            mediaPlayer = null;
        }
        if (mediaSession != null) {
            mediaSession.release();
        }
        instance = null;
    }
}
