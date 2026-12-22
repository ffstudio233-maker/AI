package com.ai.app.my;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.card.MaterialCardView;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

public class ExtraActivity extends AppCompatActivity implements NexFileCommandBus.DirectUiController {

    private static final int REQ_PERMS = 601;

    private String pendingMode = null;
    private boolean waitingForHotspot = false;
    private boolean waitingForWifi = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveActivity(this);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window w = getWindow();
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(Color.parseColor("#0D1526"));
        }
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        setContentView(R.layout.activity_extra);

        ImageView ivBack = findViewById(R.id.ivBackExtra);
        if (ivBack != null) {
            ivBack.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    finish();
                }
            });
        }

        MaterialCardView cardSend = findViewById(R.id.cardSelectSend);
        MaterialCardView cardReceive = findViewById(R.id.cardSelectReceive);

        if (cardSend != null) {
            cardSend.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    handleSendClick();
                }
            });
        }

        if (cardReceive != null) {
            cardReceive.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    handleReceiveClick();
                }
            });
        }

        requestNeededPermissions();
    }

    @Override
    protected void onResume() {
        super.onResume();
        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveActivity(this);

        if (waitingForHotspot) {
            waitingForHotspot = false;
            if (isHotspotOn()) {
                startActivity(new Intent(this, SendShareActivity.class));
            } else {
                Toast.makeText(this, "Hotspot is OFF", Toast.LENGTH_SHORT).show();
                showHotspotAlert();
            }
        }

        if (waitingForWifi) {
            waitingForWifi = false;
            if (isWifiOn()) {
                startActivity(new Intent(this, ReceiveShareActivity.class));
            } else {
                Toast.makeText(this, "Wi-Fi is OFF", Toast.LENGTH_SHORT).show();
                showWifiAlert();
            }
        }
    }

    private String[] getNeededPermissions() {
        List<String> list = new ArrayList<String>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.READ_MEDIA_IMAGES);
            list.add(Manifest.permission.READ_MEDIA_VIDEO);
            list.add(Manifest.permission.READ_MEDIA_AUDIO);
            list.add(Manifest.permission.NEARBY_WIFI_DEVICES);
        } else {
            list.add(Manifest.permission.READ_EXTERNAL_STORAGE);
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
                list.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            }
            list.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        return list.toArray(new String[0]);
    }

    private boolean hasAllPermissions() {
        for (String p : getNeededPermissions()) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private void requestNeededPermissions() {
        List<String> missing = new ArrayList<String>();
        for (String p : getNeededPermissions()) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                missing.add(p);
            }
        }
        if (!missing.isEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toArray(new String[0]), REQ_PERMS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMS && pendingMode != null) {
            String mode = pendingMode;
            pendingMode = null;
            if ("SEND".equals(mode)) {
                handleSendClick();
            } else {
                handleReceiveClick();
            }
        }
    }

    private void handleSendClick() {
        if (!hasAllPermissions()) {
            pendingMode = "SEND";
            requestNeededPermissions();
            return;
        }
        if (isHotspotOn()) {
            startActivity(new Intent(this, SendShareActivity.class));
        } else {
            showHotspotAlert();
        }
    }

    private void handleReceiveClick() {
        if (!hasAllPermissions()) {
            pendingMode = "RECEIVE";
            requestNeededPermissions();
            return;
        }
        if (isWifiOn()) {
            startActivity(new Intent(this, ReceiveShareActivity.class));
        } else {
            showWifiAlert();
        }
    }

    private void showHotspotAlert() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Hotspot")
                .setMessage("Turn on Hotspot")
                .setPositiveButton("Turn On", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        waitingForHotspot = true;
                        if (!tryDirectHotspotOn()) {
                            openHotspotSettings();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setGravity(Gravity.BOTTOM);
        }
        dialog.show();
    }

    private void showWifiAlert() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Wi-Fi")
                .setMessage("Turn on Wi-Fi")
                .setPositiveButton("Turn On", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        waitingForWifi = true;
                        if (!tryDirectWifiOn()) {
                            openWifiPanelOrSettings();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setGravity(Gravity.BOTTOM);
        }
        dialog.show();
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

    @SuppressLint("HardwareIds")
    private boolean tryDirectHotspotOn() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return false;
        }
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm == null) return false;
            Method m = wm.getClass().getMethod("setWifiApEnabled", WifiConfiguration.class, boolean.class);
            m.setAccessible(true);
            Object res = m.invoke(wm, null, true);
            return res instanceof Boolean && (Boolean) res;
        } catch (Exception ignored) {
            return false;
        }
    }

    private boolean isWifiOn() {
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        return wm != null && wm.isWifiEnabled();
    }

    private boolean tryDirectWifiOn() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return false;
        }
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                return wm.setWifiEnabled(true);
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private void openHotspotSettings() {
        try {
            Intent intent = new Intent();
            intent.setAction(Intent.ACTION_MAIN);
            intent.setClassName("com.android.settings", "com.android.settings.TetherSettings");
            startActivity(intent);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
            } catch (Exception ignored) {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            }
        }
    }

    private void openWifiPanelOrSettings() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startActivity(new Intent(Settings.Panel.ACTION_WIFI));
            } else {
                startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
            }
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }


    @Override
    public boolean onDirectUiCommand(String cmd, Intent intent, boolean speakResult) {
        if ("back".equals(cmd)) {
            finish();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "পিছনে যাওয়া হয়েছে।", speakResult);
            return true;
        }
        if ("open_item".equals(cmd) || "click_item".equals(cmd)) {
            String name = intent != null ? intent.getStringExtra("item_name") : "";
            if (name != null && name.toLowerCase(java.util.Locale.US).contains("receive")) {
                handleReceiveClick();
                NexFileCommandBus.sendResultToLiya(getApplicationContext(), "Receive Share খোলা হয়েছে।", speakResult);
                return true;
            }
            if (name != null && name.toLowerCase(java.util.Locale.US).contains("send")) {
                handleSendClick();
                NexFileCommandBus.sendResultToLiya(getApplicationContext(), "Send Share খোলা হয়েছে।", speakResult);
                return true;
            }
        }
        return false;
    }

    @Override
    public String getDirectScreenSummary() {
        return "Quick Share (Extra) স্ক্রিন খোলা আছে। এখান থেকে Send বা Receive ফাইল শেয়ার শুরু করা যাবে।";
    }

}