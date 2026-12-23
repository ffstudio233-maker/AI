package com.ai.app.my;

import android.Manifest;
import android.accounts.Account;
import android.accounts.AccountManager;
import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Patterns;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.gms.tasks.OnCompleteListener;
import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserProfileChangeRequest;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Authentic Google Material 3 style Choose an Account + Sign in / Create Account screen
 * for Liya Baby (com.ai.app.my).
 *
 * Preserves 100% of existing One-Tap Firebase Auth passkey derivation
 * (deriveLegacyPasskey + deriveOneTapPasskey) so existing accounts like tsayem439@gmail.com
 * continue signing in seamlessly without any password prompt.
 * Sketchware Pro compatible (Java 7/8, zero lambdas).
 */
public class AuthActivity extends AppCompatActivity {

    private static final int REQ_ACCOUNTS_PERM = 204;
    private static final int REQ_PICK_ACCOUNT = 306;
    private static final String PREFS_NAME = "liya_baby_prefs";
    private static final String KEY_KNOWN_EMAILS = "known_emails";

    private static final int[] AVATAR_COLORS = new int[]{
            Color.parseColor("#1A73E8"),
            Color.parseColor("#7E22CE"),
            Color.parseColor("#0D9488"),
            Color.parseColor("#D97706"),
            Color.parseColor("#E11D48"),
            Color.parseColor("#4F46E5")
    };

    private FirebaseAuth mAuth;
    private SharedPreferences prefs;
    private LinearLayout accountsContainer, btnAnotherAccount;
    private TextView tvAuthError, btnCreateAccount, btnEmailSignIn;
    private ProgressBar authProgress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getSupportActionBar() != null) getSupportActionBar().hide();
        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(Color.parseColor("#FFFFFF"));
            getWindow().setNavigationBarColor(Color.parseColor("#FFFFFF"));
        }
        if (Build.VERSION.SDK_INT >= 23) {
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }

        setContentView(R.layout.activity_auth);
        LiyaThemeManager.applyToActivity(this);
        LiyaEdgeToEdgeHelper.apply(this, true);

        mAuth = FirebaseAuth.getInstance();
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        accountsContainer = findViewById(R.id.accountsListContainer);
        btnAnotherAccount = findViewById(R.id.btnUseAnotherAccount);
        tvAuthError = findViewById(R.id.tvAuthStatusError);
        authProgress = findViewById(R.id.authProgressBar);
        btnCreateAccount = findViewById(R.id.btnCreateAccountGoogle);
        btnEmailSignIn = findViewById(R.id.btnManualEmailSignIn);

        btnAnotherAccount.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                launchDeviceAccountPicker();
            }
        });

        if (btnCreateAccount != null) {
            btnCreateAccount.setBackground(makePressBg("#FFFFFF", "#DADCE0", "#1A73E8", dp(22), true));
            btnCreateAccount.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showGoogleEmailAuthDialog(true);
                }
            });
        }

        if (btnEmailSignIn != null) {
            btnEmailSignIn.setBackground(makePressBg("#0B57D0", "#0B57D0", "#FFFFFF", dp(22), false));
            btnEmailSignIn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showGoogleEmailAuthDialog(false);
                }
            });
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.GET_ACCOUNTS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.GET_ACCOUNTS}, REQ_ACCOUNTS_PERM);
        } else {
            renderDeviceAccounts();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_ACCOUNTS_PERM) {
            renderDeviceAccounts();
        }
    }

    private void renderDeviceAccounts() {
        accountsContainer.removeAllViews();
        List<String> emails = collectDeviceEmails();

        if (emails.isEmpty()) {
            TextView tvEmpty = new TextView(this);
            tvEmpty.setText("No saved accounts detected yet. Tap \"Use another account\" below or sign in with email.");
            tvEmpty.setTextColor(Color.parseColor("#5F6368"));
            tvEmpty.setTextSize(13.5f);
            tvEmpty.setPadding(dp(4), dp(18), dp(4), dp(18));
            accountsContainer.addView(tvEmpty);
            return;
        }

        for (int i = 0; i < emails.size(); i++) {
            final String email = emails.get(i);
            final String[] names = extractNamesFromEmail(email);
            final int avatarColor = AVATAR_COLORS[i % AVATAR_COLORS.length];

            View row = LayoutInflater.from(this).inflate(R.layout.item_account_row, accountsContainer, false);
            TextView tvAvatar = row.findViewById(R.id.tvRowAvatar);
            TextView tvName = row.findViewById(R.id.tvRowName);
            TextView tvEmail = row.findViewById(R.id.tvRowEmail);

            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(avatarColor);
            tvAvatar.setBackground(circle);
            tvAvatar.setText(buildInitials(names[2]));

            tvName.setText(names[2]);
            tvEmail.setText(email);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showGoogleStyleConfirmSheet(email, names[2], avatarColor);
                }
            });

            accountsContainer.addView(row);
        }
    }

    private void showGoogleStyleConfirmSheet(final String email, final String displayName, final int avatarColor) {
        View root = LayoutInflater.from(this).inflate(R.layout.dialog_account_card, null);
        ImageView btnClose = root.findViewById(R.id.btnCardClose);
        TextView tvAvatar = root.findViewById(R.id.tvCardAvatar);
        TextView tvName = root.findViewById(R.id.tvCardName);
        TextView tvEmail = root.findViewById(R.id.tvCardEmail);
        TextView btnPrimary = root.findViewById(R.id.btnCardAction1);
        TextView btnSwitch = root.findViewById(R.id.btnCardAction2);
        TextView btnThird = root.findViewById(R.id.btnCardAction3);

        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(avatarColor);
        tvAvatar.setBackground(circle);
        tvAvatar.setText(buildInitials(displayName));

        String firstWord = displayName != null && displayName.contains(" ")
                ? displayName.substring(0, displayName.indexOf(" ")).trim()
                : displayName;

        tvName.setText(displayName);
        tvEmail.setText(email);
        btnPrimary.setText("Continue as " + firstWord);
        btnPrimary.setTextColor(Color.WHITE);
        btnPrimary.setBackground(makePressBg("#0B57D0", "#0B57D0", "#FFFFFF", dp(24), false));

        btnSwitch.setText("Use another account");
        btnSwitch.setTextColor(Color.parseColor("#1F1F1F"));
        btnSwitch.setBackground(makePressBg("#FFFFFF", "#C4C7C5", "#0B57D0", dp(24), true));
        btnThird.setVisibility(View.GONE);

        final Dialog sheet = new Dialog(this);
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        sheet.setContentView(root);
        Window w = sheet.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - LiyaDialogsHelper.dp(this, 28), LiyaDialogsHelper.dp(this, 430)), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setWindowAnimations(R.style.LiyaCenterCardAnim);
        }

        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sheet.dismiss();
            }
        });

        btnSwitch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sheet.dismiss();
                launchDeviceAccountPicker();
            }
        });

        btnPrimary.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sheet.dismiss();
                signInOrCreateOneTap(email, displayName);
            }
        });

        sheet.show();
    }

    /**
     * Authentic Google Material 3 Manual Sign in / Create Account bottom sheet.
     * Works alongside 1-Tap device account login with full Firebase Auth validation.
     */
    private void showGoogleEmailAuthDialog(final boolean startInSignUp) {
        final boolean[] isSignUp = new boolean[]{startInSignUp};

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(Color.WHITE);
        sheetBg.setCornerRadii(new float[]{
                dp(28), dp(28), dp(28), dp(28),
                0f, 0f, 0f, 0f
        });
        sheet.setBackground(sheetBg);
        sheet.setPadding(dp(24), dp(14), dp(24), dp(24));

        // Handle
        View handle = new View(this);
        GradientDrawable hBg = new GradientDrawable();
        hBg.setColor(Color.parseColor("#DADCE0"));
        hBg.setCornerRadius(dp(4));
        handle.setBackground(hBg);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(40), dp(4));
        hLp.gravity = Gravity.CENTER_HORIZONTAL;
        hLp.bottomMargin = dp(18);
        sheet.addView(handle, hLp);

        // Google-style Title row
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView tvTitle = new TextView(this);
        tvTitle.setTextColor(Color.parseColor("#1F1F1F"));
        tvTitle.setTextSize(24f);
        titleCol.addView(tvTitle);

        final TextView tvSub = new TextView(this);
        tvSub.setTextColor(Color.parseColor("#444746"));
        tvSub.setTextSize(13.5f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(3);
        titleCol.addView(tvSub, subLp);
        header.addView(titleCol);

        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(sheet);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - LiyaDialogsHelper.dp(this, 28), LiyaDialogsHelper.dp(this, 430)), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.setWindowAnimations(R.style.LiyaCenterCardAnim);
        }

        TextView btnClose = new TextView(this);
        btnClose.setText("✕");
        btnClose.setTextColor(Color.parseColor("#444746"));
        btnClose.setTextSize(15f);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setBackground(makePressBg("#F0F4F9", "#F0F4F9", "#0B57D0", dp(18), false));
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        header.addView(btnClose, new LinearLayout.LayoutParams(dp(36), dp(36)));
        sheet.addView(header);

        // Full Name field (visible only in Sign Up mode)
        final EditText etName = createGoogleOutlinedField("Full name", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        final LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        nameLp.topMargin = dp(18);
        sheet.addView(etName, nameLp);

        // Email field
        final EditText etEmail = createGoogleOutlinedField("Email address", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        LinearLayout.LayoutParams emailLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        emailLp.topMargin = dp(12);
        sheet.addView(etEmail, emailLp);

        // Password field
        final EditText etPass = createGoogleOutlinedField("Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout.LayoutParams passLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        passLp.topMargin = dp(12);
        sheet.addView(etPass, passLp);

        // Show password checkbox
        CheckBox cbShow = new CheckBox(this);
        cbShow.setText("Show password");
        cbShow.setTextColor(Color.parseColor("#444746"));
        cbShow.setTextSize(13f);
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbLp.topMargin = dp(8);
        sheet.addView(cbShow, cbLp);
        cbShow.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                int sel = etPass.getSelectionEnd();
                etPass.setInputType(isChecked
                        ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                        : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
                if (sel >= 0) etPass.setSelection(Math.min(sel, etPass.getText().length()));
            }
        });

        final TextView tvInlineErr = new TextView(this);
        tvInlineErr.setTextColor(Color.parseColor("#B3261E"));
        tvInlineErr.setTextSize(12.5f);
        tvInlineErr.setVisibility(View.GONE);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        errLp.topMargin = dp(8);
        sheet.addView(tvInlineErr, errLp);

        // Bottom Google-style action bar: Switch mode link on left, Blue pill on right
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arLp.topMargin = dp(20);
        sheet.addView(actionRow, arLp);

        final TextView btnSwitchMode = new TextView(this);
        btnSwitchMode.setTextColor(Color.parseColor("#0B57D0"));
        btnSwitchMode.setTextSize(14f);
        btnSwitchMode.setTypeface(Typeface.DEFAULT_BOLD);
        btnSwitchMode.setPadding(dp(4), dp(10), dp(12), dp(10));
        btnSwitchMode.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        actionRow.addView(btnSwitchMode);

        final TextView btnSubmit = new TextView(this);
        btnSubmit.setTextColor(Color.WHITE);
        btnSubmit.setTextSize(14.5f);
        btnSubmit.setTypeface(Typeface.DEFAULT_BOLD);
        btnSubmit.setGravity(Gravity.CENTER);
        btnSubmit.setPadding(dp(26), 0, dp(26), 0);
        btnSubmit.setBackground(makePressBg("#0B57D0", "#0B57D0", "#FFFFFF", dp(22), false));
        actionRow.addView(btnSubmit, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)));

        final Runnable applyModeUi = new Runnable() {
            @Override
            public void run() {
                tvInlineErr.setVisibility(View.GONE);
                if (isSignUp[0]) {
                    tvTitle.setText("Create account");
                    tvSub.setText("Enter your details to get started with Liya Baby");
                    etName.setVisibility(View.VISIBLE);
                    btnSwitchMode.setText("Sign in instead");
                    btnSubmit.setText("Create account");
                } else {
                    tvTitle.setText("Sign in");
                    tvSub.setText("Use your email and password");
                    etName.setVisibility(View.GONE);
                    btnSwitchMode.setText("Create account");
                    btnSubmit.setText("Next");
                }
            }
        };
        applyModeUi.run();

        btnSwitchMode.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                isSignUp[0] = !isSignUp[0];
                applyModeUi.run();
            }
        });

        btnSubmit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String email = etEmail.getText().toString().trim().toLowerCase(Locale.ROOT);
                final String pass = etPass.getText().toString();
                final String fullName = etName.getText().toString().trim();

                if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                    tvInlineErr.setText("Enter a valid email address.");
                    tvInlineErr.setVisibility(View.VISIBLE);
                    return;
                }
                if (pass.length() < 6) {
                    tvInlineErr.setText("Password must be at least 6 characters.");
                    tvInlineErr.setVisibility(View.VISIBLE);
                    return;
                }
                if (isSignUp[0] && TextUtils.isEmpty(fullName)) {
                    tvInlineErr.setText("Enter your full name.");
                    tvInlineErr.setVisibility(View.VISIBLE);
                    return;
                }

                tvInlineErr.setVisibility(View.GONE);
                btnSubmit.setEnabled(false);
                btnSubmit.setAlpha(0.6f);

                if (isSignUp[0]) {
                    mAuth.createUserWithEmailAndPassword(email, pass)
                            .addOnCompleteListener(new OnCompleteListener<AuthResult>() {
                                @Override
                                public void onComplete(@NonNull Task<AuthResult> task) {
                                    btnSubmit.setEnabled(true);
                                    btnSubmit.setAlpha(1f);
                                    if (task.isSuccessful() && mAuth.getCurrentUser() != null) {
                                        dialog.dismiss();
                                        finishAuth(mAuth.getCurrentUser(), email, fullName);
                                    } else {
                                        Exception ex = task.getException();
                                        tvInlineErr.setText(ex != null ? ex.getMessage() : "Could not create account.");
                                        tvInlineErr.setVisibility(View.VISIBLE);
                                    }
                                }
                            });
                } else {
                    mAuth.signInWithEmailAndPassword(email, pass)
                            .addOnCompleteListener(new OnCompleteListener<AuthResult>() {
                                @Override
                                public void onComplete(@NonNull Task<AuthResult> task) {
                                    btnSubmit.setEnabled(true);
                                    btnSubmit.setAlpha(1f);
                                    if (task.isSuccessful() && mAuth.getCurrentUser() != null) {
                                        dialog.dismiss();
                                        String[] n = extractNamesFromEmail(email);
                                        finishAuth(mAuth.getCurrentUser(), email, n[2]);
                                    } else {
                                        Exception ex = task.getException();
                                        tvInlineErr.setText(ex != null ? ex.getMessage() : "Incorrect email or password.");
                                        tvInlineErr.setVisibility(View.VISIBLE);
                                    }
                                }
                            });
                }
            }
        });

        dialog.show();
    }

    private EditText createGoogleOutlinedField(String hint, int inputType) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(Color.parseColor("#747775"));
        et.setTextColor(Color.parseColor("#1F1F1F"));
        et.setTextSize(15f);
        et.setSingleLine(true);
        et.setInputType(inputType);
        et.setPadding(dp(16), 0, dp(16), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), Color.parseColor("#747775"));
        et.setBackground(bg);
        return et;
    }

    private Drawable makePressBg(String fillHex, String strokeHex, String rippleTintHex, int radiusPx, boolean bordered) {
        GradientDrawable base = new GradientDrawable();
        base.setColor(Color.parseColor(fillHex));
        base.setCornerRadius(radiusPx);
        if (bordered) {
            base.setStroke(dp(1), Color.parseColor(strokeHex));
        }
        if (Build.VERSION.SDK_INT >= 21) {
            return new RippleDrawable(ColorStateList.valueOf(Color.parseColor(rippleTintHex) & 0x33FFFFFF), base, null);
        }
        return base;
    }

    private void launchDeviceAccountPicker() {
        try {
            Intent intent;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                intent = AccountManager.newChooseAccountIntent(
                        null, null, new String[]{"com.google"}, null, null, null, null);
            } else {
                intent = AccountManager.newChooseAccountIntent(
                        null, null, new String[]{"com.google"}, false, null, null, null, null);
            }
            startActivityForResult(intent, REQ_PICK_ACCOUNT);
        } catch (Exception e) {
            Toast.makeText(this, "Device account picker unavailable.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_ACCOUNT && resultCode == RESULT_OK && data != null) {
            String pickedEmail = data.getStringExtra(AccountManager.KEY_ACCOUNT_NAME);
            if (pickedEmail != null && Patterns.EMAIL_ADDRESS.matcher(pickedEmail.trim()).matches()) {
                String clean = pickedEmail.trim().toLowerCase(Locale.ROOT);
                saveKnownEmail(clean);
                renderDeviceAccounts();
                String[] names = extractNamesFromEmail(clean);
                showGoogleStyleConfirmSheet(clean, names[2], AVATAR_COLORS[0]);
            }
        }
    }

    private void signInOrCreateOneTap(final String rawEmail, final String displayName) {
        final String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        tvAuthError.setVisibility(View.GONE);
        authProgress.setVisibility(View.VISIBLE);

        final String legacyPass = deriveLegacyPasskey(email);
        final String v3Pass = deriveOneTapPasskey(email);

        mAuth.signInWithEmailAndPassword(email, legacyPass).addOnCompleteListener(new OnCompleteListener<AuthResult>() {
            @Override
            public void onComplete(@NonNull Task<AuthResult> signInTask) {
                if (signInTask.isSuccessful() && mAuth.getCurrentUser() != null) {
                    finishAuth(mAuth.getCurrentUser(), email, displayName);
                    return;
                }

                mAuth.signInWithEmailAndPassword(email, v3Pass).addOnCompleteListener(new OnCompleteListener<AuthResult>() {
                    @Override
                    public void onComplete(@NonNull Task<AuthResult> v3Task) {
                        if (v3Task.isSuccessful() && mAuth.getCurrentUser() != null) {
                            finishAuth(mAuth.getCurrentUser(), email, displayName);
                            return;
                        }

                        mAuth.createUserWithEmailAndPassword(email, legacyPass).addOnCompleteListener(new OnCompleteListener<AuthResult>() {
                            @Override
                            public void onComplete(@NonNull Task<AuthResult> signUpTask) {
                                if (signUpTask.isSuccessful() && mAuth.getCurrentUser() != null) {
                                    finishAuth(mAuth.getCurrentUser(), email, displayName);
                                } else {
                                    authProgress.setVisibility(View.GONE);
                                    Exception ex = signUpTask.getException();
                                    if (ex instanceof FirebaseAuthUserCollisionException) {
                                        tvAuthError.setText("This email already has a custom password. Tap \"Sign in\" below to log in with your password.");
                                    } else {
                                        tvAuthError.setText(ex != null ? ex.getMessage() : "Login failed");
                                    }
                                    tvAuthError.setVisibility(View.VISIBLE);
                                }
                            }
                        });
                    }
                });
            }
        });
    }

    private void finishAuth(FirebaseUser user, String email, String displayName) {
        saveKnownEmail(email);
        if (user.getDisplayName() == null || user.getDisplayName().trim().isEmpty()) {
            try {
                UserProfileChangeRequest req = new UserProfileChangeRequest.Builder()
                        .setDisplayName(displayName)
                        .build();
                user.updateProfile(req);
            } catch (Exception ignored) {}
        }

        authProgress.setVisibility(View.GONE);
        Intent intent = new Intent(AuthActivity.this, SplashActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private List<String> collectDeviceEmails() {
        Set<String> emails = new LinkedHashSet<String>();
        try {
            AccountManager am = AccountManager.get(this);
            Account[] accounts = am.getAccounts();
            if (accounts != null) {
                for (Account acc : accounts) {
                    if (acc != null && acc.name != null && Patterns.EMAIL_ADDRESS.matcher(acc.name.trim()).matches()) {
                        emails.add(acc.name.trim().toLowerCase(Locale.ROOT));
                    }
                }
            }
        } catch (Exception ignored) {}

        String savedCsv = prefs.getString(KEY_KNOWN_EMAILS, "");
        if (!savedCsv.isEmpty()) {
            for (String s : savedCsv.split(",")) {
                String clean = s.trim().toLowerCase(Locale.ROOT);
                if (Patterns.EMAIL_ADDRESS.matcher(clean).matches()) {
                    emails.add(clean);
                }
            }
        }
        return new ArrayList<String>(emails);
    }

    private void saveKnownEmail(String email) {
        String clean = email.trim().toLowerCase(Locale.ROOT);
        String existing = prefs.getString(KEY_KNOWN_EMAILS, "");
        Set<String> set = new LinkedHashSet<String>();
        set.add(clean);
        if (!existing.isEmpty()) {
            for (String s : existing.split(",")) {
                if (!s.trim().isEmpty()) set.add(s.trim());
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String s : set) {
            if (sb.length() > 0) sb.append(",");
            sb.append(s);
        }
        prefs.edit().putString(KEY_KNOWN_EMAILS, sb.toString()).apply();
    }

    private String deriveLegacyPasskey(String email) {
        String clean = email.trim().toLowerCase(Locale.ROOT);
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(("SAYEM_AI_ONE_TAP_V2:" + clean).getBytes("UTF-8"));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < Math.min(12, digest.length); i++) {
                hex.append(String.format(Locale.US, "%02x", digest[i] & 0xFF));
            }
            return hex.toString() + "Sy#9";
        } catch (Exception e) {
            return "SayemAi_" + Math.abs(clean.hashCode()) + "_9!";
        }
    }

    private String deriveOneTapPasskey(String email) {
        String clean = email.trim().toLowerCase(Locale.ROOT);
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(("LIYA_BABY_ONE_TAP_V3:" + clean).getBytes("UTF-8"));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < Math.min(12, digest.length); i++) {
                hex.append(String.format(Locale.US, "%02x", digest[i] & 0xFF));
            }
            return hex.toString() + "Lb#9";
        } catch (Exception e) {
            return "LiyaBaby_" + Math.abs(clean.hashCode()) + "_9!";
        }
    }

    private String buildInitials(String fullName) {
        if (fullName == null || fullName.trim().isEmpty()) return "U";
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length == 1) return parts[0].substring(0, 1).toUpperCase(Locale.ROOT);
        return (parts[0].substring(0, 1) + parts[1].substring(0, 1)).toUpperCase(Locale.ROOT);
    }

    private String[] extractNamesFromEmail(String email) {
        if (email == null || email.trim().isEmpty()) return new String[]{"Friend", "", "Friend"};
        if ("tsayem439@gmail.com".equalsIgnoreCase(email.trim())) {
            return new String[]{"SAYEM", "6T9", "SAYEM 6T9"};
        }
        String local = email.trim();
        int at = local.indexOf('@');
        if (at > 0) local = local.substring(0, at);
        local = local.replaceAll("[._\\-+]+", " ");
        local = local.replaceAll("([a-z])([A-Z])", "$1 $2");
        String[] tokens = local.trim().split("\\s+");
        List<String> clean = new ArrayList<String>();
        for (String t : tokens) {
            String s = t.replaceAll("\\d+$", "").replaceAll("^\\d+", "").trim();
            if (!s.isEmpty()) {
                clean.add(s.substring(0, 1).toUpperCase(Locale.getDefault()) + s.substring(1));
            }
        }
        if (clean.isEmpty()) return new String[]{"Friend", "", "Friend"};
        String first = clean.get(0);
        StringBuilder last = new StringBuilder();
        for (int i = 1; i < clean.size(); i++) {
            if (last.length() > 0) last.append(" ");
            last.append(clean.get(i));
        }
        String full = last.length() == 0 ? first : first + " " + last.toString();
        return new String[]{first, last.toString(), full};
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (LiyaThemeManager.MODE_AUTO.equals(LiyaThemeManager.getModeId(this))) {
            LiyaThemeManager.applyToActivity(this);
            LiyaEdgeToEdgeHelper.apply(this, true);
        }
    }

    private int dp(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
