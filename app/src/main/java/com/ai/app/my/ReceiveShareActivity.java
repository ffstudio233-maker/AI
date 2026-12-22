package com.ai.app.my;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.Size;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ReceiveShareActivity extends AppCompatActivity {

    private static final int TRANSFER_PORT = 8988;
    private static final int DISCOVERY_PORT = 8989;
    private static final int BUFFER_SIZE = 65536;

    static class ReceivedFileItem {
        final String name;
        final String path;
        final long totalSize;
        long receivedSize;
        boolean completed;
        Bitmap thumb;

        ReceivedFileItem(String name, String path, long totalSize) {
            this.name = name;
            this.path = path;
            this.totalSize = totalSize;
        }
    }

    private TextView tvSubStatus;
    private RecyclerView rvList;
    private ReceiveAdapter adapter;
    private String appHashCode;
    private String myDeviceName;

    private final List<ReceivedFileItem> items = new ArrayList<ReceivedFileItem>();
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private volatile boolean isRunning = true;
    private DatagramSocket beaconSocket;
    private ServerSocket incomingSocket;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window w = getWindow();
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(Color.parseColor("#0D1526"));
        }
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        setContentView(R.layout.activity_receive_share);
        appHashCode = SendShareActivity.computeAppHash(this);
        myDeviceName = SendShareActivity.getLocalDeviceName();

        tvSubStatus = findViewById(R.id.tvReceiveSubStatus);
        rvList = findViewById(R.id.rvReceivedShareList);

        ImageView ivBack = findViewById(R.id.ivBackReceive);
        if (ivBack != null) {
            ivBack.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    finish();
                }
            });
        }

        rvList.setLayoutManager(new LinearLayoutManager(this));
        adapter = new ReceiveAdapter();
        rvList.setAdapter(adapter);

        startDiscoveryBeacon();
        startOutgoingConnectLoop();
        startIncomingServerLoop();
    }

    private void startDiscoveryBeacon() {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    beaconSocket = new DatagramSocket();
                    beaconSocket.setBroadcast(true);
                    String payload = "PEER_HELLO|" + appHashCode + "|" + myDeviceName;
                    byte[] data = payload.getBytes(StandardCharsets.UTF_8);

                    while (isRunning) {
                        try {
                            for (InetAddress addr : getBroadcastAddresses()) {
                                DatagramPacket pkt = new DatagramPacket(data, data.length, addr, DISCOVERY_PORT);
                                beaconSocket.send(pkt);
                            }
                        } catch (Exception ignored) {
                        }
                        try {
                            Thread.sleep(1000L);
                        } catch (InterruptedException ie) {
                            break;
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        });
    }

    private List<InetAddress> getBroadcastAddresses() {
        List<InetAddress> list = new ArrayList<InetAddress>();
        try {
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            while (en.hasMoreElements()) {
                NetworkInterface ni = en.nextElement();
                if (ni.isLoopback() || !ni.isUp()) continue;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress b = ia.getBroadcast();
                    if (b != null) list.add(b);
                }
            }
        } catch (Exception ignored) {
        }
        try {
            list.add(InetAddress.getByName("192.168.43.255"));
            list.add(InetAddress.getByName("255.255.255.255"));
        } catch (Exception ignored) {
        }
        return list;
    }

    private String resolveGatewayIp() {
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null && wm.getDhcpInfo() != null && wm.getDhcpInfo().gateway != 0) {
                int gw = wm.getDhcpInfo().gateway;
                return String.format(Locale.US, "%d.%d.%d.%d",
                        (gw & 0xff), (gw >> 8 & 0xff), (gw >> 16 & 0xff), (gw >> 24 & 0xff));
            }
        } catch (Exception ignored) {
        }
        return "192.168.43.1";
    }

    private void startOutgoingConnectLoop() {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                while (isRunning) {
                    String hostIp = resolveGatewayIp();
                    try (Socket sock = new Socket()) {
                        sock.setReceiveBufferSize(BUFFER_SIZE * 4);
                        sock.connect(new InetSocketAddress(hostIp, TRANSFER_PORT), 2500);
                        consumeStream(sock);
                        return;
                    } catch (Exception ignored) {
                        try {
                            Thread.sleep(900L);
                        } catch (InterruptedException ie) {
                            break;
                        }
                    }
                }
            }
        });
    }

    private void startIncomingServerLoop() {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                while (isRunning) {
                    try (ServerSocket ss = new ServerSocket()) {
                        incomingSocket = ss;
                        ss.setReuseAddress(true);
                        ss.bind(new InetSocketAddress(TRANSFER_PORT));
                        Socket client = ss.accept();
                        consumeStream(client);
                        return;
                    } catch (Exception ignored) {
                        if (!isRunning) break;
                        try {
                            Thread.sleep(800L);
                        } catch (InterruptedException ie) {
                            break;
                        }
                    }
                }
            }
        });
    }

    private void consumeStream(Socket socket) {
        File saveDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "SayemShare");
        if (!saveDir.exists() && !saveDir.mkdirs()) {
            saveDir = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "SayemShare");
            if (!saveDir.exists()) saveDir.mkdirs();
        }

        try (Socket sock = socket;
             DataInputStream in = new DataInputStream(new BufferedInputStream(sock.getInputStream(), BUFFER_SIZE))) {

            String senderHash = in.readUTF();
            if (!appHashCode.equals(senderHash)) {
                return;
            }

            String senderName = in.readUTF();
            if (TextUtils.isEmpty(senderName)) {
                senderName = sock.getInetAddress() != null ? sock.getInetAddress().getHostAddress() : "Sender";
            }

            int count = in.readInt();
            postStatus("From: " + senderName + " • " + count + " Files");

            for (int i = 0; i < count && isRunning; i++) {
                String name = sanitize(in.readUTF());
                long size = in.readLong();
                File outFile = new File(saveDir, name);

                final ReceivedFileItem item = new ReceivedFileItem(name, outFile.getAbsolutePath(), size);
                final int idx = items.size();
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        items.add(item);
                        adapter.notifyItemInserted(idx);
                    }
                });

                try (OutputStream out = new BufferedOutputStream(new FileOutputStream(outFile), BUFFER_SIZE)) {
                    byte[] buf = new byte[BUFFER_SIZE];
                    long rec = 0L;
                    int read;
                    long lastTick = 0L;

                    while (size > 0L && rec < size && isRunning) {
                        int toRead = (int) Math.min((long) buf.length, size - rec);
                        read = in.read(buf, 0, toRead);
                        if (read == -1) break;
                        out.write(buf, 0, read);
                        rec += read;
                        item.receivedSize = rec;

                        long now = System.currentTimeMillis();
                        if (now - lastTick >= 120L || rec >= size) {
                            lastTick = now;
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    adapter.notifyItemChanged(idx);
                                }
                            });
                        }
                    }
                    out.flush();
                }

                item.completed = true;
                item.thumb = loadMediaThumb(item.path, item.name);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        adapter.notifyItemChanged(idx);
                    }
                });
            }

            postStatus("From: " + senderName + " • Completed");
        } catch (Exception ignored) {
        }
    }

    private Uri buildSafeFileUri(File f) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                return FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
            } catch (Exception ignored) {
            }
        }
        return Uri.fromFile(f);
    }

    private void openCompletedMedia(ReceivedFileItem item) {
        if (!item.completed) return;
        String lower = item.name.toLowerCase(Locale.US);
        File f = new File(item.path);
        Uri uri = buildSafeFileUri(f);

        if (lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".3gp") || lower.endsWith(".avi") || lower.endsWith(".webm")) {
            List<VideoPlayerActivity.VideoItem> list = new ArrayList<VideoPlayerActivity.VideoItem>();
            list.add(new VideoPlayerActivity.VideoItem(item.name, item.path, uri));
            VideoPlayerActivity.activePlaylist = list;
            VideoPlayerActivity.currentVideoIndex = 0;
            VideoPlayerActivity.playlistSourceName = "Received";
            startActivity(new Intent(this, VideoPlayerActivity.class));
        } else if (lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".wav") || lower.endsWith(".aac") || lower.endsWith(".ogg") || lower.endsWith(".flac")) {
            startService(new Intent(this, Music2Service.class));
            List<Music2Service.TrackItem> q = new ArrayList<Music2Service.TrackItem>();
            q.add(new Music2Service.TrackItem(item.name, "Received", item.path, uri, 0L, item.totalSize));
            Music2Service.queueList.clear();
            Music2Service.queueList.addAll(q);
            Music2Service.currentIndex = 0;
            Music2Service.sourceTitle = "RECEIVED";
            startActivity(new Intent(this, AudioPlayerActivity.class));
        } else {
            Toast.makeText(this, item.name, Toast.LENGTH_SHORT).show();
        }
    }

    private Bitmap loadMediaThumb(String path, String name) {
        if (TextUtils.isEmpty(path)) return null;
        String lower = name.toLowerCase(Locale.US);
        try {
            if (lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".3gp") || lower.endsWith(".avi") || lower.endsWith(".webm")) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    return ThumbnailUtils.createVideoThumbnail(new File(path), new Size(160, 160), null);
                }
                return ThumbnailUtils.createVideoThumbnail(path, MediaStore.Video.Thumbnails.MINI_KIND);
            }
            if (lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".wav") || lower.endsWith(".aac") || lower.endsWith(".ogg") || lower.endsWith(".flac")) {
                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                try {
                    mmr.setDataSource(path);
                    byte[] art = mmr.getEmbeddedPicture();
                    if (art != null) {
                        return BitmapFactory.decodeByteArray(art, 0, art.length);
                    }
                } finally {
                    try {
                        mmr.release();
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void postStatus(final String msg) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                tvSubStatus.setText(msg);
            }
        });
    }

    private String sanitize(String s) {
        if (TextUtils.isEmpty(s)) return "file_" + System.currentTimeMillis();
        return s.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private String formatSize(long bytes) {
        if (bytes <= 0L) return "0 MB";
        double gb = bytes / (1024.0 * 1024.0 * 1024.0);
        if (gb >= 1.0) return String.format(Locale.US, "%.2f GB", gb);
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
    }

    @Override
    protected void onResume() {
        super.onResume();
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wm != null && !wm.isWifiEnabled()) {
            mainHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing()) {
                        WifiManager checkWm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                        if (checkWm != null && !checkWm.isWifiEnabled()) {
                            finish();
                        }
                    }
                }
            }, 600L);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        isRunning = false;
        try {
            if (beaconSocket != null) beaconSocket.close();
        } catch (Exception ignored) {
        }
        try {
            if (incomingSocket != null) incomingSocket.close();
        } catch (Exception ignored) {
        }
        executor.shutdownNow();
        mainHandler.removeCallbacksAndMessages(null);
    }

    class ReceiveAdapter extends RecyclerView.Adapter<ReceiveAdapter.VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_receive_share, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            final ReceivedFileItem item = items.get(pos);
            h.tvName.setText(item.name);

            int pct = item.totalSize > 0L
                    ? (int) Math.min(100L, (item.receivedSize * 100L) / item.totalSize)
                    : (item.completed ? 100 : 0);

            if (item.completed) {
                h.tvMeta.setText(formatSize(item.totalSize) + " • Play");
                h.tvMeta.setTextColor(Color.parseColor("#2DD4BF"));
            } else {
                h.tvMeta.setText(formatSize(item.receivedSize) + " / " + formatSize(item.totalSize) + " (" + pct + "%)");
                h.tvMeta.setTextColor(Color.parseColor("#94A3B8"));
            }

            if (item.thumb != null) {
                h.ivThumb.setPadding(0, 0, 0, 0);
                h.ivThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                h.ivThumb.clearColorFilter();
                h.ivThumb.setImageBitmap(item.thumb);
            } else {
                h.ivThumb.setPadding(12, 12, 12, 12);
                h.ivThumb.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                h.ivThumb.setColorFilter(Color.parseColor("#38BDF8"));
                h.ivThumb.setImageResource(R.drawable.ic_file_doc);
            }

            h.card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openCompletedMedia(item);
                }
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class VH extends RecyclerView.ViewHolder {
            MaterialCardView card;
            ImageView ivThumb;
            TextView tvName, tvMeta;

            VH(View v) {
                super(v);
                card = v.findViewById(R.id.cardReceiveItem);
                ivThumb = v.findViewById(R.id.ivReceiveThumb);
                tvName = v.findViewById(R.id.tvReceiveFileName);
                tvMeta = v.findViewById(R.id.tvReceiveFileMeta);
            }
        }
    }
}
