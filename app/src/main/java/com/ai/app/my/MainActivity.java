package com.ai.app.my;

import android.Manifest;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.firebase.auth.FirebaseAuth;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private static final int REQ_SPLASH_PERMS = 101;
    private static final int REQ_OVERLAY_PERM = 102;

    private CosmicOrbView splashOrb;
    private LinearLayout brandBlock;
    private TextView tvSplashStatus;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean navigated = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getSupportActionBar() != null) getSupportActionBar().hide();
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.parseColor("#040B16"));

        setContentView(R.layout.activity_splash);
        LiyaThemeManager.applyToActivity(this);
        LiyaEdgeToEdgeHelper.apply(this, false);

        splashOrb = findViewById(R.id.splashOrbView);
        brandBlock = findViewById(R.id.splashBrandBlock);
        tvSplashStatus = findViewById(R.id.tvSplashStatus);

        splashOrb.setOrbState("speaking");
        runEntryAnimations();

        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                checkAndRequestPermissions();
            }
        }, 1250L);
    }

    private void runEntryAnimations() {
        splashOrb.setScaleX(0.65f);
        splashOrb.setScaleY(0.65f);
        splashOrb.setAlpha(0f);

        brandBlock.setTranslationY(40f);
        brandBlock.setAlpha(0f);

        ObjectAnimator orbScaleX = ObjectAnimator.ofFloat(splashOrb, "scaleX", 0.65f, 1.0f);
        ObjectAnimator orbScaleY = ObjectAnimator.ofFloat(splashOrb, "scaleY", 0.65f, 1.0f);
        ObjectAnimator orbAlpha = ObjectAnimator.ofFloat(splashOrb, "alpha", 0f, 1f);

        ObjectAnimator textY = ObjectAnimator.ofFloat(brandBlock, "translationY", 40f, 0f);
        ObjectAnimator textAlpha = ObjectAnimator.ofFloat(brandBlock, "alpha", 0f, 1f);

        AnimatorSet set = new AnimatorSet();
        set.playTogether(orbScaleX, orbScaleY, orbAlpha, textY, textAlpha);
        set.setDuration(900L);
        set.setInterpolator(new DecelerateInterpolator(1.6f));
        set.start();
    }

    private void checkAndRequestPermissions() {
        List<String> missing = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.RECORD_AUDIO);
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.CAMERA);
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.GET_ACCOUNTS) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.GET_ACCOUNTS);
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.CALL_PHONE);
        }
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, "android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                missing.add("android.permission.POST_NOTIFICATIONS");
            }
            if (ContextCompat.checkSelfPermission(this, "android.permission.READ_MEDIA_IMAGES") != PackageManager.PERMISSION_GRANTED) {
                missing.add("android.permission.READ_MEDIA_IMAGES");
            }
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.READ_EXTERNAL_STORAGE);
            }
        }

        if (!missing.isEmpty()) {
            tvSplashStatus.setText("প্রয়োজনীয় সব পারমিশন নেওয়া হচ্ছে...");
            ActivityCompat.requestPermissions(this, missing.toArray(new String[0]), REQ_SPLASH_PERMS);
        } else {
            checkOverlayOrProceed();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_SPLASH_PERMS) {
            checkOverlayOrProceed();
        }
    }

    private void checkOverlayOrProceed() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            showOverlayPermissionSheet();
        } else {
            proceedNext();
        }
    }

    private void showOverlayPermissionSheet() {
        View root = LayoutInflater.from(this).inflate(R.layout.dialog_cosmic_menu, null);
        TextView tvTitle = root.findViewById(R.id.tvDialogTitle);
        TextView tvSub = root.findViewById(R.id.tvDialogSubtitle);
        TextView tvInfo = root.findViewById(R.id.tvDialogInfoCard);
        TextView btnPrimary = root.findViewById(R.id.btnDialogPrimary);
        TextView btnCancel = root.findViewById(R.id.btnDialogCancel);

        tvTitle.setText("ভাসমান Orb পারমিশন");
        tvSub.setText("Display over other apps চালু করুন");
        tvSub.setVisibility(View.VISIBLE);
        tvInfo.setText("অ্যাপের বাইরে থাকলেও স্ক্রিনের ওপরে Liya Baby Orb ভাসমান রাখতে Overlay পারমিশন অনুমতি দিন।");
        tvInfo.setVisibility(View.VISIBLE);

        btnPrimary.setVisibility(View.VISIBLE);
        btnPrimary.setText("পারমিশন চালু করুন");
        btnCancel.setText("এখন নয়, এগিয়ে যান");

        final Dialog sheet = new Dialog(this);
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        sheet.setContentView(root);
        sheet.setCancelable(false);
        Window w = sheet.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - LiyaDialogsHelper.dp(this, 28), LiyaDialogsHelper.dp(this, 430)), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setWindowAnimations(R.style.LiyaCenterCardAnim);
        }

        btnPrimary.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sheet.dismiss();
                Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivityForResult(intent, REQ_OVERLAY_PERM);
            }
        });

        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sheet.dismiss();
                proceedNext();
            }
        });

        sheet.show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_OVERLAY_PERM) {
            proceedNext();
        }
    }

    private void proceedNext() {
        if (navigated) return;
        navigated = true;
        tvSplashStatus.setText("প্রস্তুত হচ্ছে...");
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isFinishing()) return;
                boolean loggedIn = FirebaseAuth.getInstance().getCurrentUser() != null;
                Intent next = new Intent(MainActivity.this, loggedIn ? SplashActivity.class : AuthActivity.class);
                startActivity(next);
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                finish();
            }
        }, 450L);
    }

    @Override
    public void onConfigurationChanged(@NonNull android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (LiyaThemeManager.MODE_AUTO.equals(LiyaThemeManager.getModeId(this))) {
            LiyaThemeManager.applyToActivity(this);
            LiyaEdgeToEdgeHelper.apply(this, false);
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}