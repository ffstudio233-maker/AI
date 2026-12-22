package com.ai.app.my;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.ThumbnailUtils;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import android.util.Size;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class VideoMusicService extends Service {

    public static final String CHANNEL_ID = "video_bg_audio_channel";
    public static final int NOTIF_ID = 4092;

    public static final String ACTION_PLAY_PAUSE = "com.ai.app.my.VMS_PLAY_PAUSE";
    public static final String ACTION_NEXT = "com.ai.app.my.VMS_NEXT";
    public static final String ACTION_PREV = "com.ai.app.my.VMS_PREV";
    public static final String ACTION_STOP = "com.ai.app.my.VMS_STOP";

    public static VideoMusicService instance;
    public static MediaPlayer mediaPlayer;
    public static List<VideoPlayerActivity.VideoItem> playlist = new ArrayList<VideoPlayerActivity.VideoItem>();
    public static int currentIndex = 0;
    public static float currentSpeed = 1.0f;
    public static boolean isBackgroundAudioEnabled = false;

    private MediaSessionCompat mediaSession;
    private Bitmap currentThumbBitmap;
    private final Handler progressHandler = new Handler(Looper.getMainLooper());

    private final Runnable updateSessionProgressRunnable = new Runnable() {
        @Override
        public void run() {
            if (mediaPlayer != null) {
                boolean playing = false;
                try {
                    playing = mediaPlayer.isPlaying();
                } catch (Exception ignored) {}
                if (playing) {
                    updateMediaSessionState(true);
                    progressHandler.postDelayed(this, 1000);
                }
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        createNotificationChannel();
        initMediaSession();
        ensureMediaPlayer();
    }

    private void stopMusic2AndOtherAudio() {
        if (Music2Service.instance != null) {
            Music2Service.instance.pauseForVideoPlayback();
        } else if (Music2Service.mediaPlayer != null) {
            try {
                if (Music2Service.mediaPlayer.isPlaying()) {
                    Music2Service.mediaPlayer.pause();
                }
            } catch (Exception ignored) {}
        }

        if (MusicService.mediaPlayer != null && MusicService.instance != null) {
            try {
                if (MusicService.mediaPlayer.isPlaying()) {
                    MusicService.instance.togglePlayPause();
                }
            } catch (Exception ignored) {}
        }
    }

    private void ensureMediaPlayer() {
        if (mediaPlayer == null) {
            mediaPlayer = new MediaPlayer();
        }
        mediaPlayer.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            mediaPlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
        } else {
            mediaPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC);
        }

        mediaPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override
            public void onCompletion(MediaPlayer mp) {
                playNext();
            }
        });
    }

    private void initMediaSession() {
        mediaSession = new MediaSessionCompat(this, "NexFileVideoAudioSession");
        mediaSession.setFlags(
                MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS
                        | MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS
        );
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
                playPrev();
            }

            @Override
            public void onSeekTo(long pos) {
                if (mediaPlayer != null) {
                    try {
                        mediaPlayer.seekTo((int) pos);
                        updateMediaSessionState(mediaPlayer.isPlaying());
                    } catch (Exception ignored) {}
                }
            }

            @Override
            public void onStop() {
                stopAudioAndService();
            }
        });
        mediaSession.setActive(true);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getAction() != null) {
            String act = intent.getAction();
            if (ACTION_PLAY_PAUSE.equals(act)) {
                togglePlayPause();
            } else if (ACTION_NEXT.equals(act)) {
                playNext();
            } else if (ACTION_PREV.equals(act)) {
                playPrev();
            } else if (ACTION_STOP.equals(act)) {
                stopAudioAndService();
            }
        }
        return START_STICKY;
    }

    public void startVideoAudio(List<VideoPlayerActivity.VideoItem> list, int index, int startPosMs, float speed) {
        stopMusic2AndOtherAudio();

        if (list != null && !list.isEmpty()) {
            playlist = new ArrayList<VideoPlayerActivity.VideoItem>(list);
        } else if (VideoPlayerActivity.activePlaylist != null && !VideoPlayerActivity.activePlaylist.isEmpty()) {
            playlist = new ArrayList<VideoPlayerActivity.VideoItem>(VideoPlayerActivity.activePlaylist);
        }

        if (playlist.isEmpty()) return;

        if (index < 0) index = playlist.size() - 1;
        if (index >= playlist.size()) index = 0;

        currentIndex = index;
        currentSpeed = speed;
        isBackgroundAudioEnabled = true;

        playTrackAt(currentIndex, startPosMs);
    }

    private void playTrackAt(final int targetIdx, final int seekTargetMs) {
        if (playlist.isEmpty()) return;

        stopMusic2AndOtherAudio();

        int safeIdx = targetIdx;
        if (safeIdx < 0) safeIdx = playlist.size() - 1;
        if (safeIdx >= playlist.size()) safeIdx = 0;
        currentIndex = safeIdx;
        VideoPlayerActivity.currentVideoIndex = currentIndex;

        final VideoPlayerActivity.VideoItem item = playlist.get(currentIndex);
        currentThumbBitmap = extractVideoThumbnail(item.path);

        ensureMediaPlayer();

        try {
            mediaPlayer.reset();
            mediaPlayer.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                mediaPlayer.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build());
            } else {
                mediaPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC);
            }

            if (item.path != null && new File(item.path).exists()) {
                mediaPlayer.setDataSource(item.path);
            } else if (item.uri != null) {
                mediaPlayer.setDataSource(this, item.uri);
            }

            mediaPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    playNext();
                }
            });

            mediaPlayer.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer mp) {
                    if (seekTargetMs > 0 && seekTargetMs < mp.getDuration() - 500) {
                        mp.seekTo(seekTargetMs);
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        try {
                            PlaybackParams pp = mp.getPlaybackParams();
                            pp.setSpeed(currentSpeed);
                            mp.setPlaybackParams(pp);
                        } catch (Exception ignored) {}
                    }
                    mp.start();
                    updateMediaSessionMetadata(item, mp.getDuration());
                    updateMediaSessionState(true);
                    startForeground(NOTIF_ID, buildMediaControlNotification(item.title, true));

                    progressHandler.removeCallbacks(updateSessionProgressRunnable);
                    progressHandler.postDelayed(updateSessionProgressRunnable, 500);
                }
            });

            mediaPlayer.prepareAsync();
        } catch (Exception ignored) {}
    }

    private Bitmap extractVideoThumbnail(String path) {
        if (path == null) return null;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                return ThumbnailUtils.createVideoThumbnail(new File(path), new Size(320, 320), null);
            } else {
                return ThumbnailUtils.createVideoThumbnail(path, MediaStore.Video.Thumbnails.MINI_KIND);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private void updateMediaSessionMetadata(VideoPlayerActivity.VideoItem item, long durationMs) {
        if (mediaSession == null) return;
        MediaMetadataCompat.Builder meta = new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, item.title != null ? item.title : "Video Audio")
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "NexFile Background Audio")
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, Math.max(0L, durationMs));

        if (currentThumbBitmap != null) {
            meta.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, currentThumbBitmap);
        }
        mediaSession.setMetadata(meta.build());
    }

    private void updateMediaSessionState(boolean isPlaying) {
        if (mediaSession == null || mediaPlayer == null) return;
        long pos = 0;
        try { pos = mediaPlayer.getCurrentPosition(); } catch (Exception ignored) {}

        int state = isPlaying ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED;
        long actions = PlaybackStateCompat.ACTION_PLAY
                | PlaybackStateCompat.ACTION_PAUSE
                | PlaybackStateCompat.ACTION_PLAY_PAUSE
                | PlaybackStateCompat.ACTION_SKIP_TO_NEXT
                | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                | PlaybackStateCompat.ACTION_SEEK_TO
                | PlaybackStateCompat.ACTION_STOP;

        PlaybackStateCompat playbackState = new PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(state, pos, isPlaying ? currentSpeed : 0f)
                .build();
        mediaSession.setPlaybackState(playbackState);
    }

    public void togglePlayPause() {
        if (mediaPlayer == null) return;
        String title = (currentIndex >= 0 && currentIndex < playlist.size())
                ? playlist.get(currentIndex).title : "Background Video Audio";
        try {
            if (mediaPlayer.isPlaying()) {
                mediaPlayer.pause();
                saveCurrentPosition();
                progressHandler.removeCallbacks(updateSessionProgressRunnable);
                updateMediaSessionState(false);
                updateNotification(title, false);
            } else {
                stopMusic2AndOtherAudio();
                mediaPlayer.start();
                updateMediaSessionState(true);
                updateNotification(title, true);
                progressHandler.removeCallbacks(updateSessionProgressRunnable);
                progressHandler.postDelayed(updateSessionProgressRunnable, 500);
            }
        } catch (Exception ignored) {}
    }

    public void playNext() {
        if (playlist.isEmpty() && VideoPlayerActivity.activePlaylist != null && !VideoPlayerActivity.activePlaylist.isEmpty()) {
            playlist = new ArrayList<VideoPlayerActivity.VideoItem>(VideoPlayerActivity.activePlaylist);
        }
        if (playlist.isEmpty()) return;
        int next = (currentIndex + 1) % playlist.size();
        playTrackAt(next, 0);
    }

    public void playPrev() {
        if (playlist.isEmpty() && VideoPlayerActivity.activePlaylist != null && !VideoPlayerActivity.activePlaylist.isEmpty()) {
            playlist = new ArrayList<VideoPlayerActivity.VideoItem>(VideoPlayerActivity.activePlaylist);
        }
        if (playlist.isEmpty()) return;
        int prev = (currentIndex - 1 + playlist.size()) % playlist.size();
        playTrackAt(prev, 0);
    }

    public int getCurrentPositionSafe() {
        if (mediaPlayer != null) {
            try { return mediaPlayer.getCurrentPosition(); } catch (Exception ignored) {}
        }
        return 0;
    }

    private void saveCurrentPosition() {
        if (mediaPlayer != null && currentIndex >= 0 && currentIndex < playlist.size()) {
            try {
                VideoPlayerActivity.VideoItem cur = playlist.get(currentIndex);
                String key = cur.path != null ? cur.path : cur.title;
                getSharedPreferences("VideoResumePrefs", MODE_PRIVATE)
                        .edit().putInt(key, mediaPlayer.getCurrentPosition()).apply();
            } catch (Exception ignored) {}
        }
    }

    public void stopAudioAndService() {
        progressHandler.removeCallbacks(updateSessionProgressRunnable);
        saveCurrentPosition();
        isBackgroundAudioEnabled = false;
        if (mediaPlayer != null) {
            try {
                if (mediaPlayer.isPlaying()) mediaPlayer.stop();
                mediaPlayer.release();
            } catch (Exception ignored) {}
            mediaPlayer = null;
        }
        if (mediaSession != null) {
            mediaSession.setActive(false);
        }
        stopForeground(true);
        stopSelf();
    }

    private void updateNotification(String title, boolean isPlaying) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(NOTIF_ID, buildMediaControlNotification(title, isPlaying));
        }
    }

    private Notification buildMediaControlNotification(String title, boolean isPlaying) {
        int flag = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
                : PendingIntent.FLAG_UPDATE_CURRENT;

        Intent openIntent = new Intent(this, VideoPlayerActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(this, 10, openIntent, flag);

        PendingIntent prevPi = PendingIntent.getService(this, 11,
                new Intent(this, VideoMusicService.class).setAction(ACTION_PREV), flag);
        PendingIntent ppPi = PendingIntent.getService(this, 12,
                new Intent(this, VideoMusicService.class).setAction(ACTION_PLAY_PAUSE), flag);
        PendingIntent nextPi = PendingIntent.getService(this, 13,
                new Intent(this, VideoMusicService.class).setAction(ACTION_NEXT), flag);
        PendingIntent stopPi = PendingIntent.getService(this, 14,
                new Intent(this, VideoMusicService.class).setAction(ACTION_STOP), flag);

        androidx.media.app.NotificationCompat.MediaStyle mediaStyle =
                new androidx.media.app.NotificationCompat.MediaStyle()
                        .setMediaSession(mediaSession.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_audio)
                .setContentTitle(title != null ? title : "Video Audio")
                .setContentText("NexFile • Background Audio")
                .setContentIntent(contentPi)
                .setOngoing(isPlaying)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setStyle(mediaStyle)
                .addAction(R.drawable.ic_prev_modern, "Previous", prevPi)
                .addAction(isPlaying ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern,
                        isPlaying ? "Pause" : "Play", ppPi)
                .addAction(R.drawable.ic_next_modern, "Next", nextPi)
                .addAction(R.drawable.ic_close_modern, "Close", stopPi);

        if (currentThumbBitmap != null) {
            builder.setLargeIcon(currentThumbBitmap);
        }

        return builder.build();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Video Background Audio", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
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
        progressHandler.removeCallbacksAndMessages(null);
        if (mediaSession != null) {
            mediaSession.release();
            mediaSession = null;
        }
        instance = null;
    }
}
