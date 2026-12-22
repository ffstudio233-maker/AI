package com.ai.app.my;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.Animation;
import android.view.animation.ScaleAnimation;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

public class AppLockActivity extends AppCompatActivity {

    private static final String APP_SETTINGS_PREF = "AppSettings";
    private static final String KEY_FINGERPRINT_ENABLED = "isFingerprintEnabled";
    private static final int INTENT_AUTHENTICATE_REQUEST_CODE = 2001;

    private CancellationSignal cancellationSignal;
    private boolean isPromptShowing = false;
    private boolean isAuthenticating = false;

    private boolean doubleBackToExitPressedOnce = false;
    private final Handler backHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SharedPreferences appSettingsPrefs = getSharedPreferences(APP_SETTINGS_PREF, Context.MODE_PRIVATE);
        boolean isFingerprintEnabled = appSettingsPrefs.getBoolean(KEY_FINGERPRINT_ENABLED, false);

        if (!isFingerprintEnabled) {
            proceedToNextScreen();
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window window = getWindow();
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(Color.parseColor("#020617"));
        }

        setContentView(R.layout.activity_app_lock);

        if (getSupportActionBar() != null) {
            getSupportActionBar().hide();
        }

        View iconContainer = findViewById(R.id.iconContainer);
        if (iconContainer != null) {
            startPulseAnimation(iconContainer);
        }

        View rootLayout = findViewById(R.id.rootLayout);
        if (rootLayout != null) {
            rootLayout.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!isPromptShowing && !isAuthenticating) {
                        checkAndPrompt();
                    }
                }
            });
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (doubleBackToExitPressedOnce) {
                    finishAffinity();
                    return;
                }

                doubleBackToExitPressedOnce = true;
                Toast.makeText(AppLockActivity.this, "Press back again to exit", Toast.LENGTH_SHORT).show();

                backHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        doubleBackToExitPressedOnce = false;
                    }
                }, 1000);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!isAuthenticating) {
            checkAndPrompt();
        }
    }

    private void checkAndPrompt() {
        SharedPreferences appSettingsPrefs = getSharedPreferences(APP_SETTINGS_PREF, Context.MODE_PRIVATE);
        boolean isFingerprintEnabled = appSettingsPrefs.getBoolean(KEY_FINGERPRINT_ENABLED, false);

        if (isFingerprintEnabled) {
            showBiometricPromptNative();
        } else {
            proceedToNextScreen();
        }
    }

    private void showBiometricPromptNative() {
        if (isPromptShowing) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            cancellationSignal = new CancellationSignal();
            BiometricPrompt biometricPrompt = new BiometricPrompt.Builder(this)
                    .setTitle("App Lock")
                    .setSubtitle("Authenticate using Fingerprint or Phone Credentials")
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                    .build();

            isPromptShowing = true;
            biometricPrompt.authenticate(cancellationSignal, getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    super.onAuthenticationSucceeded(result);
                    isPromptShowing = false;
                    Toast.makeText(AppLockActivity.this, "Unlocked Successfully!", Toast.LENGTH_SHORT).show();
                    proceedToNextScreen();
                }

                @Override
                public void onAuthenticationFailed() {
                    super.onAuthenticationFailed();
                    Toast.makeText(AppLockActivity.this, "Authentication Failed!", Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onAuthenticationError(int errorCode, CharSequence errString) {
                    super.onAuthenticationError(errorCode, errString);
                    isPromptShowing = false;
                }
            });

        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            cancellationSignal = new CancellationSignal();
            BiometricPrompt biometricPrompt = new BiometricPrompt.Builder(this)
                    .setTitle("App Lock")
                    .setSubtitle("Confirm fingerprint to continue")
                    .setNegativeButton("Use Pattern/PIN", getMainExecutor(), new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            isPromptShowing = false;
                            openDeviceCredentials();
                        }
                    })
                    .build();

            isPromptShowing = true;
            biometricPrompt.authenticate(cancellationSignal, getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    super.onAuthenticationSucceeded(result);
                    isPromptShowing = false;
                    Toast.makeText(AppLockActivity.this, "Unlocked Successfully!", Toast.LENGTH_SHORT).show();
                    proceedToNextScreen();
                }

                @Override
                public void onAuthenticationFailed() {
                    super.onAuthenticationFailed();
                    Toast.makeText(AppLockActivity.this, "Fingerprint Not Recognized!", Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onAuthenticationError(int errorCode, CharSequence errString) {
                    super.onAuthenticationError(errorCode, errString);
                    isPromptShowing = false;
                }
            });
        } else {
            openDeviceCredentials();
        }
    }

    private void openDeviceCredentials() {
        KeyguardManager keyguardManager = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (keyguardManager != null && keyguardManager.isKeyguardSecure()) {
            Intent intent = keyguardManager.createConfirmDeviceCredentialIntent("App Lock", "Confirm your PIN/Pattern to unlock");
            if (intent != null) {
                isAuthenticating = true;
                startActivityForResult(intent, INTENT_AUTHENTICATE_REQUEST_CODE);
            } else {
                proceedToNextScreen();
            }
        } else {
            proceedToNextScreen();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == INTENT_AUTHENTICATE_REQUEST_CODE) {
            isAuthenticating = false;
            if (resultCode == RESULT_OK) {
                Toast.makeText(this, "Unlocked Successfully!", Toast.LENGTH_SHORT).show();
                proceedToNextScreen();
            }
        }
    }

    private void startPulseAnimation(View view) {
        ScaleAnimation animation = new ScaleAnimation(
                1.0f, 1.08f, 1.0f, 1.08f,
                Animation.RELATIVE_TO_SELF, 0.5f,
                Animation.RELATIVE_TO_SELF, 0.5f
        );
        animation.setDuration(1000);
        animation.setRepeatCount(Animation.INFINITE);
        animation.setRepeatMode(Animation.REVERSE);
        view.startAnimation(animation);
    }

    private void proceedToNextScreen() {
        NexFileHomeActivity.unlockedInCurrentSession = true;
        Intent intent = new Intent(AppLockActivity.this, NexFileHomeActivity.class);
        intent.putExtra(NexFileHomeActivity.EXTRA_UNLOCKED, true);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (cancellationSignal != null && !cancellationSignal.isCanceled()) {
            cancellationSignal.cancel();
            isPromptShowing = false;
        }
    }
}
