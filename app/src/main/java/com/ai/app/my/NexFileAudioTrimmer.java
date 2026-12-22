package com.ai.app.my;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.Locale;

public class NexFileAudioTrimmer {

    public interface TrimCallback {
        void onTrimSuccess(File outFile, String message);
        void onTrimError(String error);
    }

    public static void trimAudioAsync(final Context ctx,
                                      final String inputPath,
                                      final Uri inputUri,
                                      final String displayTitle,
                                      final long startMsInput,
                                      final long endMsInput,
                                      final boolean playAfterCut,
                                      final TrimCallback callback) {
        final Context appCtx = ctx.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final File resultFile = performTrimSync(appCtx, inputPath, inputUri, displayTitle, startMsInput, endMsInput);
                    MediaScannerConnection.scanFile(
                            appCtx,
                            new String[]{resultFile.getAbsolutePath()},
                            null,
                            null
                    );
                    final String msg = "Trimmed & saved: " + resultFile.getName() + " (Music/NexFileCuts)";
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(appCtx, msg, Toast.LENGTH_LONG).show();
                            if (playAfterCut) {
                                NexFileCommandBus.playSingleAudioFile(appCtx, resultFile);
                            }
                            if (callback != null) callback.onTrimSuccess(resultFile, msg);
                        }
                    });
                } catch (final Exception e) {
                    final String err = e.getMessage() != null ? e.getMessage() : "Audio trim failed";
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(appCtx, "Cut failed: " + err, Toast.LENGTH_LONG).show();
                            if (callback != null) callback.onTrimError(err);
                        }
                    });
                }
            }
        }).start();
    }

    private static File performTrimSync(Context ctx,
                                        String inputPath,
                                        Uri inputUri,
                                        String displayTitle,
                                        long startMsInput,
                                        long endMsInput) throws Exception {
        long durationMs = getAudioDurationMs(ctx, inputPath, inputUri);
        long startMs = Math.max(0L, startMsInput);
        long endMs = endMsInput;
        if (endMs <= 0L) {
            if (durationMs > 0L) {
                endMs = Math.min(durationMs, startMs + 30000L);
            } else {
                endMs = startMs + 30000L;
            }
        }
        if (durationMs > 0L && endMs > durationMs) {
            endMs = durationMs;
        }
        if (endMs <= startMs) {
            endMs = startMs + 15000L;
        }

        File musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC);
        if (musicDir == null) {
            musicDir = new File(Environment.getExternalStorageDirectory(), "Music");
        }
        File outDir = new File(musicDir, "NexFileCuts");
        if (!outDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            outDir.mkdirs();
        }
        if (!outDir.exists()) {
            outDir = new File(ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "NexFileCuts");
            if (!outDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outDir.mkdirs();
            }
        }

        String safeBase = sanitizeFileName(displayTitle);
        String lowerSrc = inputPath != null ? inputPath.toLowerCase(Locale.ROOT) : "";
        String timeTag = (startMs / 1000L) + "s_" + (endMs / 1000L) + "s";

        if (lowerSrc.endsWith(".wav") && inputPath != null && new File(inputPath).exists()) {
            File outFile = new File(outDir, safeBase + "_cut_" + timeTag + ".wav");
            trimWavFile(new File(inputPath), outFile, startMs, endMs, durationMs);
            return outFile;
        }

        if (lowerSrc.endsWith(".mp3")) {
            File outFile = new File(outDir, safeBase + "_cut_" + timeTag + ".mp3");
            boolean ok = trimMp3WithExtractor(ctx, inputPath, inputUri, outFile, startMs * 1000L, endMs * 1000L);
            if (ok && outFile.exists() && outFile.length() > 512L) {
                return outFile;
            }
            if (inputPath != null && new File(inputPath).exists()) {
                trimRawByDurationRatio(new File(inputPath), outFile, startMs, endMs, durationMs);
                return outFile;
            }
        }

        File outFile = new File(outDir, safeBase + "_cut_" + timeTag + ".m4a");
        boolean muxed = trimWithMediaMuxer(ctx, inputPath, inputUri, outFile, startMs * 1000L, endMs * 1000L);
        if (muxed && outFile.exists() && outFile.length() > 512L) {
            return outFile;
        }

        if (inputPath != null && new File(inputPath).exists()) {
            String ext = ".mp3";
            int dot = lowerSrc.lastIndexOf('.');
            if (dot > 0) ext = lowerSrc.substring(dot);
            File fallbackOut = new File(outDir, safeBase + "_cut_" + timeTag + ext);
            trimRawByDurationRatio(new File(inputPath), fallbackOut, startMs, endMs, durationMs);
            return fallbackOut;
        }

        throw new IllegalStateException("Unsupported or unreadable audio source");
    }

    private static long getAudioDurationMs(Context ctx, String path, Uri uri) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            if (path != null && new File(path).exists()) {
                mmr.setDataSource(path);
            } else if (uri != null) {
                mmr.setDataSource(ctx, uri);
            } else {
                return 0L;
            }
            String d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return d != null ? Long.parseLong(d) : 0L;
        } catch (Exception ignored) {
            return 0L;
        } finally {
            try { mmr.release(); } catch (Exception ignored) {}
        }
    }

    private static boolean trimMp3WithExtractor(Context ctx,
                                                String inputPath,
                                                Uri inputUri,
                                                File outFile,
                                                long startUs,
                                                long endUs) {
        MediaExtractor extractor = new MediaExtractor();
        FileOutputStream fos = null;
        try {
            if (inputPath != null && new File(inputPath).exists()) {
                extractor.setDataSource(inputPath);
            } else if (inputUri != null) {
                extractor.setDataSource(ctx, inputUri, null);
            } else {
                return false;
            }

            int audioTrack = -1;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat fmt = extractor.getTrackFormat(i);
                String mime = fmt.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrack = i;
                    break;
                }
            }
            if (audioTrack < 0) return false;

            extractor.selectTrack(audioTrack);
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC);

            fos = new FileOutputStream(outFile);
            ByteBuffer buffer = ByteBuffer.allocate(64 * 1024);
            byte[] copyBuf = new byte[64 * 1024];

            while (true) {
                buffer.clear();
                int sampleSize = extractor.readSampleData(buffer, 0);
                if (sampleSize < 0) break;
                long sampleTime = extractor.getSampleTime();
                if (sampleTime > endUs) break;
                if (sampleTime >= Math.max(0L, startUs - 50000L)) {
                    buffer.position(0);
                    buffer.get(copyBuf, 0, sampleSize);
                    fos.write(copyBuf, 0, sampleSize);
                }
                if (!extractor.advance()) break;
            }
            fos.flush();
            return outFile.exists() && outFile.length() > 512L;
        } catch (Exception ignored) {
            return false;
        } finally {
            try { if (fos != null) fos.close(); } catch (Exception ignored) {}
            try { extractor.release(); } catch (Exception ignored) {}
        }
    }

    private static boolean trimWithMediaMuxer(Context ctx,
                                              String inputPath,
                                              Uri inputUri,
                                              File outFile,
                                              long startUs,
                                              long endUs) {
        MediaExtractor extractor = new MediaExtractor();
        MediaMuxer muxer = null;
        boolean muxerStarted = false;
        try {
            if (inputPath != null && new File(inputPath).exists()) {
                extractor.setDataSource(inputPath);
            } else if (inputUri != null) {
                extractor.setDataSource(ctx, inputUri, null);
            } else {
                return false;
            }

            int audioTrack = -1;
            MediaFormat audioFormat = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat fmt = extractor.getTrackFormat(i);
                String mime = fmt.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrack = i;
                    audioFormat = fmt;
                    break;
                }
            }
            if (audioTrack < 0 || audioFormat == null) return false;

            extractor.selectTrack(audioTrack);
            muxer = new MediaMuxer(outFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int dstTrack = muxer.addTrack(audioFormat);
            muxer.start();
            muxerStarted = true;

            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC);

            int maxSize = 256 * 1024;
            if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                maxSize = Math.max(maxSize, audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE));
            }
            ByteBuffer buffer = ByteBuffer.allocate(maxSize);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long firstPtsUs = -1L;

            while (true) {
                info.offset = 0;
                info.size = extractor.readSampleData(buffer, 0);
                if (info.size < 0) break;
                long pts = extractor.getSampleTime();
                if (pts > endUs) break;
                if (pts >= startUs) {
                    if (firstPtsUs < 0L) firstPtsUs = pts;
                    info.presentationTimeUs = Math.max(0L, pts - firstPtsUs);
                    info.flags = extractor.getSampleFlags();
                    muxer.writeSampleData(dstTrack, buffer, info);
                }
                if (!extractor.advance()) break;
            }
            return outFile.exists() && outFile.length() > 512L;
        } catch (Exception ignored) {
            return false;
        } finally {
            try {
                if (muxer != null) {
                    if (muxerStarted) muxer.stop();
                    muxer.release();
                }
            } catch (Exception ignored) {}
            try { extractor.release(); } catch (Exception ignored) {}
        }
    }

    private static void trimWavFile(File src, File dst, long startMs, long endMs, long durationMs) throws Exception {
        long totalLen = src.length();
        if (totalLen <= 44L) throw new IllegalStateException("Invalid WAV file");
        long dataLen = totalLen - 44L;
        long effectiveDur = durationMs > 0L ? durationMs : Math.max(endMs, 30000L);
        long startByte = (long) ((startMs / (double) effectiveDur) * dataLen);
        long endByte = (long) ((endMs / (double) effectiveDur) * dataLen);
        startByte = Math.max(0L, startByte - (startByte % 4L));
        endByte = Math.min(dataLen, Math.max(startByte + 4096L, endByte - (endByte % 4L)));
        long sliceLen = endByte - startByte;

        FileInputStream fis = new FileInputStream(src);
        FileOutputStream fos = new FileOutputStream(dst);
        try {
            byte[] header = new byte[44];
            if (fis.read(header) != 44) throw new IllegalStateException("WAV header error");
            writeIntLE(header, 4, (int) (36L + sliceLen));
            writeIntLE(header, 40, (int) sliceLen);
            fos.write(header);

            long skipped = 0L;
            while (skipped < startByte) {
                long s = fis.skip(startByte - skipped);
                if (s <= 0L) break;
                skipped += s;
            }
            byte[] buf = new byte[16384];
            long remaining = sliceLen;
            while (remaining > 0L) {
                int toRead = (int) Math.min(buf.length, remaining);
                int read = fis.read(buf, 0, toRead);
                if (read <= 0) break;
                fos.write(buf, 0, read);
                remaining -= read;
            }
            fos.flush();
        } finally {
            try { fis.close(); } catch (Exception ignored) {}
            try { fos.close(); } catch (Exception ignored) {}
        }
    }

    private static void trimRawByDurationRatio(File src, File dst, long startMs, long endMs, long durationMs) throws Exception {
        long totalLen = src.length();
        long effectiveDur = durationMs > 0L ? durationMs : Math.max(endMs, 30000L);
        long startByte = Math.max(0L, (long) ((startMs / (double) effectiveDur) * totalLen));
        long endByte = Math.min(totalLen, Math.max(startByte + 4096L, (long) ((endMs / (double) effectiveDur) * totalLen)));
        FileInputStream fis = new FileInputStream(src);
        FileOutputStream fos = new FileOutputStream(dst);
        try {
            long skipped = 0L;
            while (skipped < startByte) {
                long s = fis.skip(startByte - skipped);
                if (s <= 0L) break;
                skipped += s;
            }
            byte[] buf = new byte[16384];
            long remaining = endByte - startByte;
            while (remaining > 0L) {
                int toRead = (int) Math.min(buf.length, remaining);
                int read = fis.read(buf, 0, toRead);
                if (read <= 0) break;
                fos.write(buf, 0, read);
                remaining -= read;
            }
            fos.flush();
        } finally {
            try { fis.close(); } catch (Exception ignored) {}
            try { fos.close(); } catch (Exception ignored) {}
        }
    }

    private static void writeIntLE(byte[] buf, int offset, int val) {
        buf[offset] = (byte) (val & 0xff);
        buf[offset + 1] = (byte) ((val >> 8) & 0xff);
        buf[offset + 2] = (byte) ((val >> 16) & 0xff);
        buf[offset + 3] = (byte) ((val >> 24) & 0xff);
    }

    private static String sanitizeFileName(String raw) {
        String base = (raw == null || raw.trim().isEmpty()) ? "NexFile_Audio" : raw.trim();
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        base = base.replaceAll("[^a-zA-Z0-9_\\- ]", "_").trim().replaceAll("\\s+", "_");
        if (base.isEmpty()) base = "NexFile_Audio";
        if (base.length() > 36) base = base.substring(0, 36);
        return base;
    }

    public static void showTrimDialog(final Activity act,
                                      final String path,
                                      final Uri uri,
                                      final String title,
                                      final long durationMsInput) {
        if (act == null || act.isFinishing()) return;
        final long detectedDur = durationMsInput > 0L ? durationMsInput : getAudioDurationMs(act, path, uri);
        final long totalSec = detectedDur > 0L ? Math.max(1L, detectedDur / 1000L) : 60L;

        final Dialog dlg = new Dialog(act);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        MaterialCardView card = new MaterialCardView(act);
        card.setCardBackgroundColor(Color.parseColor("#0F172A"));
        card.setRadius(40f);

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 40, 48, 40);
        root.setMinimumWidth(840);

        TextView tvHead = new TextView(act);
        tvHead.setText("Audio Cutter & Trimmer");
        tvHead.setTextSize(19f);
        tvHead.setTypeface(null, Typeface.BOLD);
        tvHead.setTextColor(Color.WHITE);
        root.addView(tvHead);

        TextView tvSub = new TextView(act);
        tvSub.setText((title != null ? title : "Track") + " (" + totalSec + "s)");
        tvSub.setTextSize(13f);
        tvSub.setTextColor(Color.parseColor("#38BDF8"));
        tvSub.setPadding(0, 6, 0, 24);
        root.addView(tvSub);

        LinearLayout inputRow = new LinearLayout(act);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);

        final EditText etStart = new EditText(act);
        etStart.setHint("Start sec");
        etStart.setText("0");
        etStart.setInputType(InputType.TYPE_CLASS_NUMBER);
        etStart.setTextColor(Color.WHITE);
        etStart.setHintTextColor(Color.GRAY);
        GradientDrawable boxBg1 = new GradientDrawable();
        boxBg1.setColor(Color.parseColor("#1E293B"));
        boxBg1.setCornerRadius(20f);
        etStart.setBackground(boxBg1);
        etStart.setPadding(24, 18, 24, 18);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp1.rightMargin = 14;
        etStart.setLayoutParams(lp1);

        final EditText etEnd = new EditText(act);
        etEnd.setHint("End sec");
        etEnd.setText(String.valueOf(Math.min(30L, totalSec)));
        etEnd.setInputType(InputType.TYPE_CLASS_NUMBER);
        etEnd.setTextColor(Color.WHITE);
        etEnd.setHintTextColor(Color.GRAY);
        GradientDrawable boxBg2 = new GradientDrawable();
        boxBg2.setColor(Color.parseColor("#1E293B"));
        boxBg2.setCornerRadius(20f);
        etEnd.setBackground(boxBg2);
        etEnd.setPadding(24, 18, 24, 18);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        etEnd.setLayoutParams(lp2);

        inputRow.addView(etStart);
        inputRow.addView(etEnd);
        root.addView(inputRow);

        LinearLayout presets = new LinearLayout(act);
        presets.setOrientation(LinearLayout.HORIZONTAL);
        presets.setPadding(0, 20, 0, 24);

        final String[] labels = new String[]{"First 30s", "Mid 30s", "Last 30s"};
        for (int i = 0; i < labels.length; i++) {
            final int mode = i;
            TextView chip = new TextView(act);
            chip.setText(labels[i]);
            chip.setTextColor(Color.parseColor("#38BDF8"));
            chip.setTextSize(12f);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setPadding(20, 12, 20, 12);
            GradientDrawable cbg = new GradientDrawable();
            cbg.setColor(Color.parseColor("#1E293B"));
            cbg.setCornerRadius(24f);
            chip.setBackground(cbg);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = 12;
            chip.setLayoutParams(clp);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    long s = 0L;
                    long e = Math.min(30L, totalSec);
                    if (mode == 1) {
                        s = Math.max(0L, (totalSec / 2L) - 15L);
                        e = Math.min(totalSec, s + 30L);
                    } else if (mode == 2) {
                        s = Math.max(0L, totalSec - 30L);
                        e = totalSec;
                    }
                    etStart.setText(String.valueOf(s));
                    etEnd.setText(String.valueOf(e));
                }
            });
            presets.addView(chip);
        }
        root.addView(presets);

        MaterialButton btnCutSave = new MaterialButton(act);
        btnCutSave.setText("Cut & Save Clip");
        btnCutSave.setBackgroundColor(Color.parseColor("#38BDF8"));
        btnCutSave.setTextColor(Color.parseColor("#020617"));
        btnCutSave.setCornerRadius(30);
        btnCutSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                long s = parseLongSafe(etStart.getText().toString(), 0L);
                long e = parseLongSafe(etEnd.getText().toString(), 30L);
                dlg.dismiss();
                Toast.makeText(act, "Trimming " + s + "s - " + e + "s...", Toast.LENGTH_SHORT).show();
                trimAudioAsync(act, path, uri, title, s * 1000L, e * 1000L, false, null);
            }
        });
        root.addView(btnCutSave);

        MaterialButton btnCutPlay = new MaterialButton(act);
        btnCutPlay.setText("Cut & Play Now");
        btnCutPlay.setBackgroundColor(Color.parseColor("#10B981"));
        btnCutPlay.setTextColor(Color.parseColor("#020617"));
        btnCutPlay.setCornerRadius(30);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pLp.topMargin = 12;
        btnCutPlay.setLayoutParams(pLp);
        btnCutPlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                long s = parseLongSafe(etStart.getText().toString(), 0L);
                long e = parseLongSafe(etEnd.getText().toString(), 30L);
                dlg.dismiss();
                Toast.makeText(act, "Trimming & playing...", Toast.LENGTH_SHORT).show();
                trimAudioAsync(act, path, uri, title, s * 1000L, e * 1000L, true, null);
            }
        });
        root.addView(btnCutPlay);

        card.addView(root);
        dlg.setContentView(card);
        dlg.show();
    }

    private static long parseLongSafe(String s, long fallback) {
        try {
            return Long.parseLong(s.trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }
}
