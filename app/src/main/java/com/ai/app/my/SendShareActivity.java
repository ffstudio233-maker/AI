package com.ai.app.my;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.StaggeredGridLayoutManager;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SendShareActivity extends AppCompatActivity {

    private static final int REQ_PICK_FILES = 701;
    private static final int TRANSFER_PORT = 8988;
    private static final int DISCOVERY_PORT = 8989;
    private static final int BUFFER_SIZE = 65536;

    private TextView tvPickedCount, tvPickedSize, tvSendTarget, tvSendStatus, tvSendPercent, tvSendSpeedBytes;
    private ProgressBar pbSendProgress;
    private MaterialCardView cardSendProgress;

    private final List<Uri> selectedFiles = new ArrayList<Uri>();
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ConcurrentHashMap<String, DiscoveredDevice> discoveredDevices = new ConcurrentHashMap<String, DiscoveredDevice>();
    private final Set<String> autoSentIps = new HashSet<String>();

    private DeviceAdapter deviceAdapter;
    private String appHashCode;
    private String myDeviceName;

    private volatile boolean isScanning = true;
    private volatile boolean isHosting = false;
    private volatile ServerSocket serverSocket;
    private DatagramSocket discoverySocket;

    public static class DiscoveredDevice {
        final String ipAddress;
        final String deviceName;
        long lastSeen;

        DiscoveredDevice(String ip, String name) {
            this.ipAddress = ip;
            this.deviceName = name;
            this.lastSeen = System.currentTimeMillis();
        }
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window w = getWindow();
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(Color.parseColor("#0D1526"));
        }
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        setContentView(R.layout.activity_send_share);
        appHashCode = computeAppHash(this);
        myDeviceName = getLocalDeviceName();

        tvPickedCount = findViewById(R.id.tvPickedFilesCount);
        tvPickedSize = findViewById(R.id.tvPickedFilesSize);
        tvSendTarget = findViewById(R.id.tvSendTargetDevice);
        tvSendStatus = findViewById(R.id.tvSendStatus);
        tvSendPercent = findViewById(R.id.tvSendPercent);
        tvSendSpeedBytes = findViewById(R.id.tvSendSpeedAndBytes);
        pbSendProgress = findViewById(R.id.pbSendProgress);
        cardSendProgress = findViewById(R.id.cardSendProgress);

        ImageView ivBack = findViewById(R.id.ivBackSend);
        if (ivBack != null) {
            ivBack.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    finish();
                }
            });
        }

        MaterialButton btnPick = findViewById(R.id.btnPickSendFiles);
        if (btnPick != null) {
            btnPick.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                    intent.setType("*/*");
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    startActivityForResult(Intent.createChooser(intent, "Select Files"), REQ_PICK_FILES);
                }
            });
        }

        RecyclerView rvScanDevices = findViewById(R.id.rvScanDevices);
        if (rvScanDevices != null) {
            rvScanDevices.setLayoutManager(new StaggeredGridLayoutManager(3, StaggeredGridLayoutManager.VERTICAL));
            deviceAdapter = new DeviceAdapter(new DeviceAdapter.OnDeviceClickListener() {
                @Override
                public void onClick(DiscoveredDevice device) {
                    if (selectedFiles.isEmpty()) {
                        Toast.makeText(SendShareActivity.this, "Select files first", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    cardSendProgress.setVisibility(View.VISIBLE);
                    tvSendTarget.setText("To: " + device.deviceName);
                    startSendingSession(device, false);
                }
            });
            rvScanDevices.setAdapter(deviceAdapter);
        }

        startDiscoveryListener();
        startCleanupLoop();
        startServerSocketLoop();
    }

    public static String getLocalDeviceName() {
        String manufacturer = Build.MANUFACTURER != null ? Build.MANUFACTURER.trim() : "";
        String model = Build.MODEL != null ? Build.MODEL.trim() : "";
        if (!model.isEmpty() && !manufacturer.isEmpty()
                && !model.toLowerCase(Locale.US).startsWith(manufacturer.toLowerCase(Locale.US))) {
            return (manufacturer + " " + model).trim();
        }
        return model.isEmpty() ? "Android Device" : model;
    }

    public static String computeAppHash(Context context) {
        try {
            String raw = context.getPackageName() + ":SAYEM_SHARE_LOCAL_HASH";
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                sb.append(String.format(Locale.US, "%02x", digest[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            return context.getPackageName();
        }
    }

    private void startDiscoveryListener() {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    discoverySocket = new DatagramSocket(null);
                    discoverySocket.setReuseAddress(true);
                    discoverySocket.bind(new InetSocketAddress(DISCOVERY_PORT));
                    discoverySocket.setBroadcast(true);
                    byte[] recvBuf = new byte[1024];

                    while (isScanning) {
                        try {
                            DatagramPacket packet = new DatagramPacket(recvBuf, recvBuf.length);
                            discoverySocket.receive(packet);
                            String msg = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8);
                            if (msg.startsWith("PEER_HELLO|")) {
                                String[] parts = msg.split("\\|", 3);
                                if (parts.length >= 2 && appHashCode.equals(parts[1]) && packet.getAddress() != null) {
                                    String ip = packet.getAddress().getHostAddress();
                                    String name = parts.length >= 3 && !TextUtils.isEmpty(parts[2])
                                            ? parts[2].trim()
                                            : "Receiver";

                                    DiscoveredDevice existing = discoveredDevices.get(ip);
                                    DiscoveredDevice dev;
                                    if (existing != null && existing.deviceName.equals(name)) {
                                        existing.lastSeen = System.currentTimeMillis();
                                        dev = existing;
                                    } else {
                                        dev = new DiscoveredDevice(ip, name);
                                        discoveredDevices.put(ip, dev);
                                    }
                                    postDeviceList();

                                    // ফাইল সিলেক্ট থাকলে ডিসকভার হওয়ার সাথে সাথে অটো কানেক্ট ও সেন্ড
                                    if (!selectedFiles.isEmpty() && !isHosting && !autoSentIps.contains(ip)) {
                                        autoSentIps.add(ip);
                                        final DiscoveredDevice targetDev = dev;
                                        mainHandler.post(new Runnable() {
                                            @Override
                                            public void run() {
                                                cardSendProgress.setVisibility(View.VISIBLE);
                                                tvSendTarget.setText("To: " + targetDev.deviceName);
                                                startSendingSession(targetDev, true);
                                            }
                                        });
                                    }
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        });
    }

    private void startCleanupLoop() {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                while (isScanning) {
                    try {
                        long now = System.currentTimeMillis();
                        boolean changed = false;
                        for (Map.Entry<String, DiscoveredDevice> entry : discoveredDevices.entrySet()) {
                            if (now - entry.getValue().lastSeen > 6000L) {
                                discoveredDevices.remove(entry.getKey());
                                changed = true;
                            }
                        }
                        if (changed) postDeviceList();
                        Thread.sleep(1500L);
                    } catch (InterruptedException e) {
                        break;
                    }
                }
            }
        });
    }

    private void postDeviceList() {
        final List<DiscoveredDevice> snapshot = new ArrayList<DiscoveredDevice>(discoveredDevices.values());
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (deviceAdapter != null) {
                    deviceAdapter.submitList(snapshot);
                }
            }
        });
    }

    private void startServerSocketLoop() {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                while (isScanning) {
                    try (ServerSocket ss = new ServerSocket()) {
                        serverSocket = ss;
                        ss.setReuseAddress(true);
                        ss.bind(new InetSocketAddress(TRANSFER_PORT));
                        Socket client = ss.accept();
                        final String peerIp = client.getInetAddress() != null
                                ? client.getInetAddress().getHostAddress()
                                : "Device";
                        DiscoveredDevice known = discoveredDevices.get(peerIp);
                        final String targetLabel = known != null ? known.deviceName : peerIp;

                        if (!selectedFiles.isEmpty() && !isHosting) {
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    cardSendProgress.setVisibility(View.VISIBLE);
                                    tvSendTarget.setText("To: " + targetLabel);
                                }
                            });
                            streamFiles(client);
                        } else {
                            try {
                                client.close();
                            } catch (Exception ignored) {
                            }
                        }
                    } catch (Exception ignored) {
                        if (!isScanning) break;
                        try {
                            Thread.sleep(500L);
                        } catch (InterruptedException ie) {
                            break;
                        }
                    }
                }
            }
        });
    }

    private void startSendingSession(final DiscoveredDevice target, final boolean isAuto) {
        if (isHosting) return;
        isHosting = true;
        updateUi("To: " + target.deviceName,
                (isAuto ? "Auto Connecting..." : "0 / " + selectedFiles.size() + " Files"),
                0,
                "0 MB / " + tvPickedSize.getText().toString() + " • ETA --");

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try (Socket socket = new Socket()) {
                    socket.setSendBufferSize(BUFFER_SIZE * 4);
                    socket.connect(new InetSocketAddress(target.ipAddress, TRANSFER_PORT), 4000);
                    streamFiles(socket);
                } catch (Exception e) {
                    if (isAuto) {
                        autoSentIps.remove(target.ipAddress);
                    }
                    postUi("To: " + target.deviceName, "Failed", 0, "0 MB / 0 MB • ETA --");
                } finally {
                    isHosting = false;
                }
            }
        });
    }

    private void streamFiles(Socket socket) {
        isHosting = true;
        List<Uri> files = new ArrayList<Uri>(selectedFiles);
        int totalFiles = files.size();
        long grandTotal = 0L;
        for (Uri u : files) {
            long s = getFileSize(u);
            if (s > 0L) grandTotal += s;
        }

        long sentTotal = 0L;
        long startMs = System.currentTimeMillis();
        String currentTargetText = tvSendTarget.getText().toString();

        try (Socket sock = socket;
             DataOutputStream out = new DataOutputStream(new BufferedOutputStream(sock.getOutputStream(), BUFFER_SIZE))) {

            sock.setSendBufferSize(BUFFER_SIZE * 4);
            out.writeUTF(appHashCode);
            out.writeUTF(myDeviceName);
            out.writeInt(totalFiles);

            for (int i = 0; i < totalFiles; i++) {
                Uri uri = files.get(i);
                String name = getFileName(uri);
                long fileSize = getFileSize(uri);
                int sentCount = i;

                out.writeUTF(name);
                out.writeLong(fileSize);

                try (InputStream rawIn = getContentResolver().openInputStream(uri)) {
                    if (rawIn == null) continue;
                    BufferedInputStream in = new BufferedInputStream(rawIn, BUFFER_SIZE);
                    byte[] buf = new byte[BUFFER_SIZE];
                    int read;
                    long lastTick = 0L;

                    while ((read = in.read(buf)) != -1) {
                        out.write(buf, 0, read);
                        sentTotal += read;

                        long now = System.currentTimeMillis();
                        if (now - lastTick >= 120L || (grandTotal > 0L && sentTotal >= grandTotal)) {
                            lastTick = now;
                            int pct = grandTotal > 0L
                                    ? (int) Math.min(100L, (sentTotal * 100L) / grandTotal)
                                    : ((i + 1) * 100 / Math.max(1, totalFiles));
                            double sec = Math.max(0.2, (now - startMs) / 1000.0);
                            double bytesPerSec = sentTotal / sec;
                            double speedMb = bytesPerSec / (1024.0 * 1024.0);
                            long remBytes = grandTotal > 0L ? Math.max(0L, grandTotal - sentTotal) : 0L;
                            long etaSec = bytesPerSec > 1.0 ? (long) Math.ceil(remBytes / bytesPerSec) : 0L;

                            String fileLine = sentCount + " / " + totalFiles + " Sent • " + name;
                            String metaLine = formatSize(sentTotal) + " / " + formatSize(grandTotal)
                                    + String.format(Locale.US, " • %.1f MB/s • ETA %s", speedMb, formatEta(etaSec));
                            postUi(currentTargetText, fileLine, pct, metaLine);
                        }
                    }
                }
            }
            out.flush();
            postUi(currentTargetText, totalFiles + " / " + totalFiles + " Sent", 100, formatSize(sentTotal) + " / " + formatSize(grandTotal) + " • Done");
        } catch (Exception e) {
            postUi(currentTargetText, "Failed", 0, "0 MB / " + formatSize(grandTotal) + " • ETA --");
        } finally {
            isHosting = false;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_FILES && resultCode == Activity.RESULT_OK && data != null) {
            selectedFiles.clear();
            autoSentIps.clear();
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                    Uri u = data.getClipData().getItemAt(i).getUri();
                    if (u != null) selectedFiles.add(u);
                }
            } else if (data.getData() != null) {
                selectedFiles.add(data.getData());
            }

            long total = 0L;
            for (Uri u : selectedFiles) {
                long s = getFileSize(u);
                if (s > 0L) total += s;
            }
            tvPickedCount.setText(selectedFiles.size() + " Files");
            tvPickedSize.setText(formatSize(total));
        }
    }

    private void postUi(final String target, final String st, final int pct, final String det) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                updateUi(target, st, pct, det);
            }
        });
    }

    private void updateUi(String target, String st, int pct, String det) {
        tvSendTarget.setText(target);
        tvSendStatus.setText(st);
        tvSendPercent.setText(pct + "%");
        tvSendSpeedBytes.setText(det);
        pbSendProgress.setProgress(pct);
    }

    private String formatEta(long seconds) {
        if (seconds <= 0L) return "0s";
        long m = seconds / 60L;
        long s = seconds % 60L;
        if (m > 0L) {
            return m + "m " + s + "s";
        }
        return s + "s";
    }

    private String getFileName(Uri uri) {
        String name = "file_" + System.currentTimeMillis();
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String s = c.getString(idx);
                    if (!TextUtils.isEmpty(s)) name = s;
                }
            }
        } catch (Exception ignored) {
        }
        return name;
    }

    private long getFileSize(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0 && !c.isNull(idx)) {
                    long val = c.getLong(idx);
                    if (val > 0L) return val;
                }
            }
        } catch (Exception ignored) {
        }
        try (AssetFileDescriptor afd = getContentResolver().openAssetFileDescriptor(uri, "r")) {
            if (afd != null && afd.getLength() > 0L) {
                return afd.getLength();
            }
        } catch (Exception ignored) {
        }
        return -1L;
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
        if (!isHotspotOn()) {
            mainHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing() && !isHotspotOn()) {
                        finish();
                    }
                }
            }, 600L);
        }
    }

    private boolean isHotspotOn() {
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm == null) return false;
            Method m = wm.getClass().getDeclaredMethod("isWifiApEnabled");
            m.setAccessible(true);
            Object res = m.invoke(wm);
            return res instanceof Boolean && (Boolean) res;
        } catch (Exception ignored) {
            return false;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        isScanning = false;
        try {
            if (discoverySocket != null) discoverySocket.close();
        } catch (Exception ignored) {
        }
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (Exception ignored) {
        }
        executor.shutdownNow();
        mainHandler.removeCallbacksAndMessages(null);
    }

    public static class DeviceAdapter extends ListAdapter<DiscoveredDevice, DeviceAdapter.VH> {
        private final OnDeviceClickListener listener;

        public interface OnDeviceClickListener {
            void onClick(DiscoveredDevice device);
        }

        public DeviceAdapter(OnDeviceClickListener listener) {
            super(new DiffUtil.ItemCallback<DiscoveredDevice>() {
                @Override
                public boolean areItemsTheSame(@NonNull DiscoveredDevice oldItem, @NonNull DiscoveredDevice newItem) {
                    return oldItem.ipAddress.equals(newItem.ipAddress);
                }

                @Override
                public boolean areContentsTheSame(@NonNull DiscoveredDevice oldItem, @NonNull DiscoveredDevice newItem) {
                    return oldItem.deviceName.equals(newItem.deviceName);
                }
            });
            this.listener = listener;
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_scan_device, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            final DiscoveredDevice item = getItem(position);
            holder.tvName.setText(item.deviceName);
            holder.card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (listener != null) listener.onClick(item);
                }
            });
        }

        static class VH extends RecyclerView.ViewHolder {
            MaterialCardView card;
            TextView tvName;

            VH(View v) {
                super(v);
                card = v.findViewById(R.id.cardScanItem);
                tvName = v.findViewById(R.id.tvScanDeviceName);
            }
        }
    }
}
