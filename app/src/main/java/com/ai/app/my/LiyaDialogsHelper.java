package com.ai.app.my;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class LiyaDialogsHelper {

    public static class CosmicDialogRef {
        public Dialog dialog;
        public LinearLayout body;
        public TextView primaryBtn;
        public TextView cancelBtn;
    }

    public static class InboxReportItem {
        public String id, senderName, senderEmail, message, category;
        public long timestamp;
        public boolean read;

        public InboxReportItem(String id, String senderName, String senderEmail,
                               String message, String category, long timestamp, boolean read) {
            this.id = id;
            this.senderName = senderName;
            this.senderEmail = senderEmail;
            this.message = message;
            this.category = category;
            this.timestamp = timestamp;
            this.read = read;
        }
    }

    public interface AccountCardListener {
        void onOpenCustomApiKey();
        void onSignOutOrSwitch();
    }

    public interface CustomApiKeyListener {
        void onSaveKey(String key);
        void onSwitchToDefault();
    }

    public interface CallPermissionListener {
        void onInitiateCall(String number);
        void onOpenTelegram();
    }

    public interface InboxListener {
        void onMarkRead(InboxReportItem item);
        void onDeleteReport(InboxReportItem item);
    }

    public interface PromptListener {
        void onPromptSelected(String promptText);
    }

    public interface AttachmentPickerListener {
        void onPickCamera();
        void onPickPhotos();
        void onPickFiles();
    }

    public interface MemoryListener {
        void onDeleteMemory(String node, String key);
        void onSaveNote(String text);
    }

    public interface ModelVoiceListener {
        void onModelSelected(String model);
        void onVoiceSelected(String voice);
    }

    public interface SettingsListener {
        void onOpenNexFileHub();
        void onRequestPermissions();
        void onOpenCustomApiKey();
        void onOpenAccountCard();
        void onContactSayem();
        void onFloatingOrbClick();
        void onClearLocalCache();
    }

    public interface ChatActionListener {
        void onRename(String newTitle);
        void onConfirmDelete();
    }

    public interface UserMsgActionListener {
        void onEditInPrompt(String text);
    }

    public static int dp(Context ctx, int dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    private static void copyTextSafe(Context ctx, String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(label, text != null ? text : ""));
            }
        } catch (Exception ignored) {}
    }

    public static Dialog buildBottomSheetDialog(Context ctx, View view, boolean cancelable) {
        Dialog d = new Dialog(ctx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(view);
        d.setCancelable(cancelable);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.setWindowAnimations(R.style.CosmicBottomSheetAnim);
        }
        return d;
    }

    public static CosmicDialogRef inflateCosmicDialog(Context ctx, int iconRes, String title,
                                                      @Nullable String subtitle,
                                                      @Nullable String infoCardText,
                                                      String cancelLabel) {
        View root = LayoutInflater.from(ctx).inflate(R.layout.dialog_cosmic_menu, null);
        ImageView ivIcon = root.findViewById(R.id.ivDialogHeaderIcon);
        TextView tvTitle = root.findViewById(R.id.tvDialogTitle);
        TextView tvSub = root.findViewById(R.id.tvDialogSubtitle);
        TextView tvInfo = root.findViewById(R.id.tvDialogInfoCard);
        ScrollView scroll = root.findViewById(R.id.dialogScroll);
        LinearLayout body = root.findViewById(R.id.dialogBodyContainer);
        TextView btnPrimary = root.findViewById(R.id.btnDialogPrimary);
        TextView btnCancel = root.findViewById(R.id.btnDialogCancel);

        ivIcon.setImageResource(iconRes);
        tvTitle.setText(title != null ? title : "");
        if (subtitle != null && !subtitle.trim().isEmpty()) {
            tvSub.setText(subtitle);
            tvSub.setVisibility(View.VISIBLE);
        } else {
            tvSub.setVisibility(View.GONE);
        }
        if (infoCardText != null && !infoCardText.trim().isEmpty()) {
            tvInfo.setText(infoCardText);
            tvInfo.setVisibility(View.VISIBLE);
        } else {
            tvInfo.setVisibility(View.GONE);
        }
        btnCancel.setText(cancelLabel != null ? cancelLabel : "Close");

        final int maxH = Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.56f);
        if (scroll != null) {
            ViewGroup.LayoutParams lp = scroll.getLayoutParams();
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            scroll.setLayoutParams(lp);
            scroll.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                    if (v.getHeight() > maxH) {
                        ViewGroup.LayoutParams p = v.getLayoutParams();
                        if (p.height != maxH) {
                            p.height = maxH;
                            v.setLayoutParams(p);
                        }
                    }
                }
            });
        }

        CosmicDialogRef ref = new CosmicDialogRef();
        ref.dialog = buildBottomSheetDialog(ctx, root, true);
        ref.body = body;
        ref.primaryBtn = btnPrimary;
        ref.cancelBtn = btnCancel;
        return ref;
    }

    public static void addStyledOptionCard(Context ctx, LinearLayout parent, int iconRes, String badgeBgHex,
                                           String title, @Nullable String subtitle, View.OnClickListener listener) {
        View card = LayoutInflater.from(ctx).inflate(R.layout.item_dialog_option, parent, false);
        FrameLayout badge = card.findViewById(R.id.optionIconBadge);
        ImageView iv = card.findViewById(R.id.ivOptionIcon);
        TextView tvTitle = card.findViewById(R.id.tvOptionTitle);
        TextView tvSub = card.findViewById(R.id.tvOptionSubtitle);
        iv.setImageResource(iconRes);
        if (badgeBgHex != null) {
            try {
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.parseColor(badgeBgHex));
                bg.setCornerRadius(dp(ctx, 12));
                bg.setStroke(dp(ctx, 1), Color.parseColor("#3D4E78A8"));
                badge.setBackground(bg);
            } catch (Exception ignored) {}
        }
        tvTitle.setText(title != null ? title : "");
        if (subtitle != null && !subtitle.trim().isEmpty()) {
            tvSub.setText(subtitle);
            tvSub.setVisibility(View.VISIBLE);
        } else {
            tvSub.setVisibility(View.GONE);
        }
        card.setOnClickListener(listener);
        parent.addView(card);
    }

    public static EditText createStyledAuthInput(Context ctx, String hint, int inputType) {
        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setHintTextColor(Color.parseColor("#738AA8"));
        et.setTextColor(Color.WHITE);
        et.setTextSize(14.5f);
        et.setInputType(inputType);
        et.setSingleLine(true);
        et.setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12));
        et.setBackgroundResource(R.drawable.bg_dialog_item);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 10);
        et.setLayoutParams(lp);
        return et;
    }

    public static void addSectionHeader(Context ctx, LinearLayout parent, String title) {
        TextView tv = new TextView(ctx);
        tv.setText(title);
        tv.setTextColor(Color.parseColor("#00F5A0"));
        tv.setTextSize(11.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(ctx, 2), dp(ctx, 8), 0, dp(ctx, 6));
        parent.addView(tv);
    }

    public static void addMutedEmptyHint(Context ctx, LinearLayout parent, String msg) {
        TextView tv = new TextView(ctx);
        tv.setText(msg);
        tv.setTextColor(Color.parseColor("#6B7C93"));
        tv.setTextSize(12.5f);
        tv.setPadding(dp(ctx, 4), 0, 0, dp(ctx, 8));
        parent.addView(tv);
    }

    public static void showAccountCardSheet(Context ctx, String fullName, String firstName,
                                            String email, boolean isSayem, boolean customEnabled,
                                            final AccountCardListener listener) {
        View root = LayoutInflater.from(ctx).inflate(R.layout.dialog_account_card, null);
        ImageView btnClose = root.findViewById(R.id.btnCardClose);
        TextView tvAvatar = root.findViewById(R.id.tvCardAvatar);
        TextView tvName = root.findViewById(R.id.tvCardName);
        TextView tvEmail = root.findViewById(R.id.tvCardEmail);
        TextView btnApi = root.findViewById(R.id.btnCardAction1);
        TextView btnSwitch = root.findViewById(R.id.btnCardAction2);
        TextView btnSignOut = root.findViewById(R.id.btnCardAction3);

        String safeFirst = firstName != null ? firstName.trim() : "";
        String safeFull = fullName != null ? fullName.trim() : "";

        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Color.parseColor(isSayem ? "#7E22CE" : "#2563EB"));
        tvAvatar.setBackground(circle);
        tvAvatar.setText(safeFirst.isEmpty() ? "U" : safeFirst.substring(0, 1).toUpperCase(Locale.ROOT));

        tvName.setText(safeFull.isEmpty() ? "Friend" : safeFull);
        tvEmail.setText(email != null ? email : "");

        btnApi.setText(customEnabled ? "My API Key (Active)" : "Use My Own API Key");
        btnSwitch.setText("Switch account");
        btnSignOut.setText("Sign out");

        final Dialog sheet = buildBottomSheetDialog(ctx, root, true);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sheet.dismiss(); }
        });
        btnApi.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                sheet.dismiss();
                if (listener != null) listener.onOpenCustomApiKey();
            }
        });
        View.OnClickListener signOutClick = new View.OnClickListener() {
            @Override public void onClick(View v) {
                sheet.dismiss();
                if (listener != null) listener.onSignOutOrSwitch();
            }
        };
        btnSwitch.setOnClickListener(signOutClick);
        btnSignOut.setOnClickListener(signOutClick);
        sheet.show();
    }

    public static void showCustomApiKeySheet(final Context ctx, boolean currentlyUsing,
                                             String savedKey, final CustomApiKeyListener listener) {
        String safeKey = savedKey != null ? savedKey : "";
        CosmicDialogRef ref = inflateCosmicDialog(
                ctx, R.drawable.ic_key_pro, "My Gemini API Key",
                "Use your own personal Gemini API Key anytime",
                "Status: " + (currentlyUsing && !safeKey.isEmpty() ? "Custom API Key active" : "Using default app Key"),
                "Cancel"
        );
        final EditText etKey = createStyledAuthInput(ctx, "AIzaSy... (Paste your Gemini API Key)",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        etKey.setText(safeKey);
        ref.body.addView(etKey);

        final Dialog dialog = ref.dialog;
        ref.primaryBtn.setVisibility(View.VISIBLE);
        ref.primaryBtn.setText("Save & Enable My Key");
        ref.primaryBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String k = etKey.getText().toString().trim();
                if (k.length() < 15) {
                    Toast.makeText(ctx, "Please enter a valid Gemini API Key", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (listener != null) listener.onSaveKey(k);
                dialog.dismiss();
            }
        });

        if (currentlyUsing) {
            addStyledOptionCard(ctx, ref.body, R.drawable.ic_power_pro, "#2E151C",
                    "Switch Back to App Default Key", "Use the app's default API Key", new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (listener != null) listener.onSwitchToDefault();
                            dialog.dismiss();
                        }
                    });
        }
        ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        dialog.show();
    }

    public static void showCallPermissionSheet(Context ctx, String rawNumber, String rawLabel,
                                               String ownerPhone, String ownerTelegram,
                                               final CallPermissionListener listener) {
        final String targetNumber = (rawNumber != null && !rawNumber.trim().isEmpty()) ? rawNumber.trim() : ownerPhone;
        final String displayLabel = (rawLabel != null && !rawLabel.trim().isEmpty()) ? rawLabel.trim() : targetNumber;
        final boolean isSayemTarget = (ownerPhone != null && ownerPhone.equals(targetNumber))
                || displayLabel.toLowerCase(Locale.ROOT).contains("sayem");

        CosmicDialogRef ref = inflateCosmicDialog(
                ctx, R.drawable.ic_phone_pro,
                isSayemTarget ? "Call Sayem?" : "Place Phone Call?",
                displayLabel + " • " + targetNumber,
                isSayemTarget
                        ? "You can call Md Sayem Islam directly or reach out on Telegram (" + ownerTelegram + ")."
                        : "Are you sure you want to call " + targetNumber + "?",
                "Cancel"
        );
        final Dialog dialog = ref.dialog;
        addStyledOptionCard(ctx, ref.body, R.drawable.ic_phone_pro, "#102822",
                "Yes, Call (" + targetNumber + ")", "Starts a direct phone call", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dialog.dismiss();
                        if (listener != null) listener.onInitiateCall(targetNumber);
                    }
                });

        if (isSayemTarget) {
            addStyledOptionCard(ctx, ref.body, R.drawable.ic_spark_pro, "#102438",
                    "Message on Telegram (" + ownerTelegram + ")", "Opens Telegram chat directly",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            dialog.dismiss();
                            if (listener != null) listener.onOpenTelegram();
                        }
                    });
        }
        ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        dialog.show();
    }

    public static void showSayemInboxSheet(final Context ctx, List<InboxReportItem> reports, final InboxListener listener) {
        int count = reports != null ? reports.size() : 0;
        CosmicDialogRef ref = inflateCosmicDialog(
                ctx, R.drawable.ic_inbox_pro, "User Inbox for Sayem",
                count + " message(s) / app request(s)", null, "Close");
        final Dialog dialog = ref.dialog;
        if (reports == null || reports.isEmpty()) {
            addMutedEmptyHint(ctx, ref.body, "No user messages left for Sayem Boss yet.");
        } else {
            SimpleDateFormat sdf = new SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault());
            for (final InboxReportItem r : reports) {
                if (r == null) continue;
                String statusTag = r.read ? "Read" : "NEW";
                String sub = statusTag + " • " + r.senderEmail + " • " + sdf.format(new Date(r.timestamp));
                addStyledOptionCard(ctx, ref.body, R.drawable.ic_user_pro, r.read ? "#111F35" : "#102C24",
                        r.senderName + ": " + r.message, sub, new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                dialog.dismiss();
                                showInboxDetailSheet(ctx, r, listener);
                            }
                        });
            }
        }
        ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        dialog.show();
    }

    public static void showInboxDetailSheet(final Context ctx, final InboxReportItem r, final InboxListener listener) {
        CosmicDialogRef ref = inflateCosmicDialog(ctx, R.drawable.ic_inbox_pro, r.senderName, r.senderEmail, r.message, "Close");
        final Dialog d = ref.dialog;
        if (!r.read && listener != null) listener.onMarkRead(r);

        addStyledOptionCard(ctx, ref.body, R.drawable.ic_spark_pro, "#102438",
                "Copy Message & Email", "Copy to clipboard", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        copyTextSafe(ctx, "Inbox", r.senderName + " (" + r.senderEmail + "): " + r.message);
                        Toast.makeText(ctx, "Copied!", Toast.LENGTH_SHORT).show();
                    }
                });
        addStyledOptionCard(ctx, ref.body, R.drawable.ic_trash_pro, "#2E151C",
                "Delete Report", "Remove from inbox", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        d.dismiss();
                        if (listener != null) listener.onDeleteReport(r);
                        Toast.makeText(ctx, "Deleted", Toast.LENGTH_SHORT).show();
                    }
                });
        ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        d.show();
    }

    public static void showQuickPromptsDialog(Context ctx, final PromptListener listener) {
        CosmicDialogRef ref = inflateCosmicDialog(
                ctx, R.drawable.ic_spark_pro, "Quick Prompts", "Tap to insert prompt into the input box", null, "Close");
        final Dialog dialog = ref.dialog;
        final String[][] presets = new String[][]{
                {"Open NexFile Manager", "Control files, music & videos", "Open NexFile"},
                {"Play Music & Visualizer", "Audio player and effects control", "Open Audio in NexFile and play the next song"},
                {"Build an Android App", "Create a new app with Sayem", "I want to build an Android app with Sayem. Please tell me the details."},
                {"Contact Developer", "Call or Telegram options", "I want to contact Sayem directly."},
                {"Fix Java / XML Code", "Clean code and bug fixes", "Find and fix the issues in this Java/XML code:\n"},
                {"Translate Text", "Natural & professional translation", "Translate the following text cleanly into English:\n"}
        };
        for (final String[] p : presets) {
            addStyledOptionCard(ctx, ref.body, R.drawable.ic_spark_pro, "#14273E", p[0], p[1], new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dialog.dismiss();
                    if (listener != null) listener.onPromptSelected(p[2]);
                }
            });
        }
        ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        dialog.show();
    }

    public static void showAttachmentPickerDialog(Context ctx, final AttachmentPickerListener listener) {
        CosmicDialogRef ref = inflateCosmicDialog(
                ctx, R.drawable.ic_plus, "Attach to Liya Baby", "Attach up to 6 photos or files", null, "Cancel");
        final Dialog dialog = ref.dialog;
        addStyledOptionCard(ctx, ref.body, R.drawable.ic_camera_pro, "#291E12",
                "Camera (Take Photo)", "Capture and send a photo directly", new View.OnClickListener() {
                    @Override public void onClick(View v) { dialog.dismiss(); if (listener != null) listener.onPickCamera(); }
                });
        addStyledOptionCard(ctx, ref.body, R.drawable.ic_gallery_pro, "#102822",
                "Photos (Multi-Select)", "Choose photos from gallery", new View.OnClickListener() {
                    @Override public void onClick(View v) { dialog.dismiss(); if (listener != null) listener.onPickPhotos(); }
                });
        addStyledOptionCard(ctx, ref.body, R.drawable.ic_file_pro, "#102238",
                "Files (Code / TXT / JSON / PDF)", "Analyze documents or code files", new View.OnClickListener() {
                    @Override public void onClick(View v) { dialog.dismiss(); if (listener != null) listener.onPickFiles(); }
                });
        ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        dialog.show();
    }

    public static void showMemoryVaultDialog(final Context ctx, Map<String, String> facts,
                                             Map<String, String> notes, final MemoryListener listener) {
        CosmicDialogRef ref = inflateCosmicDialog(
                ctx, R.drawable.ic_brain, "Long-Term Memory Vault", "Tap any card to delete it", null, "Close");
        final Dialog dialog = ref.dialog;

        int fCount = facts != null ? facts.size() : 0;
        addSectionHeader(ctx, ref.body, "FACTS (" + fCount + ")");
        if (facts == null || facts.isEmpty()) addMutedEmptyHint(ctx, ref.body, "No facts saved yet");
        else for (Map.Entry<String, String> entry : facts.entrySet()) {
            addMemoryCard(ctx, ref.body, entry.getValue(), "facts", entry.getKey(), listener);
        }

        int nCount = notes != null ? notes.size() : 0;
        addSectionHeader(ctx, ref.body, "NOTES (" + nCount + ")");
        if (notes == null || notes.isEmpty()) addMutedEmptyHint(ctx, ref.body, "No notes saved yet");
        else for (Map.Entry<String, String> entry : notes.entrySet()) {
            addMemoryCard(ctx, ref.body, entry.getValue(), "notes", entry.getKey(), listener);
        }

        ref.primaryBtn.setVisibility(View.VISIBLE);
        ref.primaryBtn.setText("+ Add Note");
        ref.primaryBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dialog.dismiss();
                showAddNoteDialog(ctx, listener);
            }
        });
        ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        dialog.show();
    }

    private static void addMemoryCard(final Context ctx, final LinearLayout parent, final String text,
                                      final String node, final String key, final MemoryListener listener) {
        addStyledOptionCard(ctx, parent, R.drawable.ic_trash_pro, "#17253B", text, "Tap to delete", new View.OnClickListener() {
            @Override public void onClick(View v) {
                final View clicked = v;
                CosmicDialogRef confirm = inflateCosmicDialog(ctx, R.drawable.ic_trash_pro, "Delete Memory?", "This memory item will be removed", text, "Cancel");
                confirm.primaryBtn.setVisibility(View.VISIBLE);
                confirm.primaryBtn.setText("Delete");
                final Dialog cd = confirm.dialog;
                confirm.primaryBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View vv) {
                        cd.dismiss();
                        if (listener != null) listener.onDeleteMemory(node, key);
                        parent.removeView(clicked);
                    }
                });
                confirm.cancelBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View vv) { cd.dismiss(); }
                });
                cd.show();
            }
        });
    }

    public static void showAddNoteDialog(Context ctx, final MemoryListener listener) {
        CosmicDialogRef ref = inflateCosmicDialog(ctx, R.drawable.ic_edit_pro, "Save to Memory", "Write something for Liya Baby to remember", null, "Cancel");
        final EditText et = createStyledAuthInput(ctx, "Write fact or note...", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setSingleLine(false);
        et.setMaxLines(4);
        ref.body.addView(et);
        ref.primaryBtn.setVisibility(View.VISIBLE);
        ref.primaryBtn.setText("Save Note");
        final Dialog dialog = ref.dialog;
        ref.primaryBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String val = et.getText().toString().trim();
                if (!val.isEmpty() && listener != null) {
                    listener.onSaveNote(val);
                    dialog.dismiss();
                }
            }
        });
        ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        dialog.show();
    }

    public static void showCustomizeSheet(final Context ctx, final List<String> availableModels,
                                          final String activeModel, final String liveVoiceName,
                                          final ModelVoiceListener listener) {
        CosmicDialogRef ref = inflateCosmicDialog(ctx, R.drawable.ic_sliders, "Customize Model & Voice", "Choose your chat model and live voice", null, "Close");
        final Dialog dialog = ref.dialog;
        addStyledOptionCard(ctx, ref.body, R.drawable.ic_spark_pro, "#102822", "Chat Model", "Current: " + activeModel, new View.OnClickListener() {
            @Override public void onClick(View v) {
                dialog.dismiss();
                showModelPickerDialog(ctx, availableModels, activeModel, listener);
            }
        });
        addStyledOptionCard(ctx, ref.body, R.drawable.ic_waveform, "#11243E", "Live Voice", "Current: " + liveVoiceName, new View.OnClickListener() {
            @Override public void onClick(View v) {
                dialog.dismiss();
                showVoicePickerDialog(ctx, liveVoiceName, listener);
            }
        });
        ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        dialog.show();
    }

    public static void showModelPickerDialog(Context ctx, List<String> models, String activeModel, final ModelVoiceListener listener) {
        CosmicDialogRef ref = inflateCosmicDialog(ctx, R.drawable.ic_spark_pro, "Select Chat Model", "Choose your preferred Gemini model", null, "Cancel");
        final Dialog dialog = ref.dialog;
        if (models != null) {
            for (final String clean : models) {
                if (clean == null || clean.isEmpty()) continue;
                boolean selected = clean.equals(activeModel);
                addStyledOptionCard(ctx, ref.body, R.drawable.ic_spark_pro, selected ? "#0F3328" : "#111F35",
                        clean, selected ? "Active Model" : "Tap to switch", new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                if (listener != null) listener.onModelSelected(clean);
                                dialog.dismiss();
                            }
                        });
            }
        }
        ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        dialog.show();
    }

    public static void showVoicePickerDialog(Context ctx, String liveVoiceName, final ModelVoiceListener listener) {
        final String[] voices = new String[]{
                "Aoede", "Despina", "Achernar", "Sulafat", "Leda", "Kore", "Zephyr", "Puck", "Orus"
        };
        final String[] voiceDescs = new String[]{
                "Sweet, melodic & natural (Recommended)",
                "Warm, expressive & natural",
                "Soft, gentle & soothing",
                "Warm & affectionate",
                "Youthful & lively",
                "Clear & vibrant",
                "Bright & friendly",
                "Playful & upbeat",
                "Deep & calm"
        };
        CosmicDialogRef ref = inflateCosmicDialog(ctx, R.drawable.ic_waveform, "Select Live Voice", "Choose your preferred live voice", null, "Cancel");
        final Dialog dialog = ref.dialog;
        for (int vi = 0; vi < voices.length; vi++) {
            final String vName = voices[vi];
            boolean selected = vName.equals(liveVoiceName);
            addStyledOptionCard(ctx, ref.body, R.drawable.ic_waveform, selected ? "#0F3328" : "#111F35",
                    vName + (selected ? " (Active)" : ""), voiceDescs[vi], new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (listener != null) listener.onVoiceSelected(vName);
                            dialog.dismiss();
                        }
                    });
        }
        ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        dialog.show();
    }

    public static void showSettingsDialog(final Context ctx, String infoText, String ownerPhone, String ownerTelegram,
                                          boolean hasOverlayPerm, int cachedCount, String cachedReadableSize,
                                          final SettingsListener listener) {
        // Parse Name, Email, Model & Voice cleanly from infoText (preserves existing SplashActivity signature)
        String userName = "Liya User";
        String userEmail = "";
        String modelName = "";
        String voiceName = "";
        String parsedRole = "";
        if (infoText != null) {
            String[] lines = infoText.split("\\n");
            for (String rawLine : lines) {
                String line = rawLine.trim();
                if (line.startsWith("Name:")) {
                    String n = line.substring(5).trim();
                    if (!n.isEmpty()) userName = n;
                } else if (line.startsWith("Account:")) {
                    userEmail = line.substring(8).trim();
                } else if (line.startsWith("Role:")) {
                    parsedRole = line.substring(5).trim();
                } else if (line.startsWith("Model:")) {
                    String rest = line.substring(6).trim();
                    int dotIdx = rest.indexOf("•");
                    if (dotIdx >= 0) {
                        modelName = rest.substring(0, dotIdx).trim();
                        String right = rest.substring(dotIdx + 1).trim();
                        if (right.startsWith("Voice:")) voiceName = right.substring(6).trim();
                        else voiceName = right;
                    } else {
                        modelName = rest;
                    }
                }
            }
        }
        String initial = userName.isEmpty() ? "U" : userName.substring(0, 1).toUpperCase(Locale.ROOT);
        String normalizedEmail = userEmail.trim().toLowerCase(Locale.ROOT);
        boolean isOwner = !parsedRole.isEmpty()
                ? "OWNER".equalsIgnoreCase(parsedRole)
                : "tsayem439@gmail.com".equals(normalizedEmail);

        // Root bottom-sheet surface
        LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(Color.parseColor("#0B1220"));
        sheetBg.setCornerRadii(new float[]{
                dp(ctx, 28), dp(ctx, 28),
                dp(ctx, 28), dp(ctx, 28),
                0f, 0f, 0f, 0f
        });
        sheetBg.setStroke(dp(ctx, 1), Color.parseColor("#1E2E46"));
        sheet.setBackground(sheetBg);
        sheet.setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 18));

        final Dialog dialog = buildBottomSheetDialog(ctx, sheet, true);

        // Drag handle pill
        View handle = new View(ctx);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setColor(Color.parseColor("#334155"));
        handleBg.setCornerRadius(dp(ctx, 4));
        handle.setBackground(handleBg);
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(dp(ctx, 40), dp(ctx, 4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.bottomMargin = dp(ctx, 14);
        sheet.addView(handle, handleLp);

        // Header row with title & circular close button
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(ctx, 4), 0, dp(ctx, 2), dp(ctx, 12));

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText("Settings");
        tvTitle.setTextColor(Color.parseColor("#F8FAFC"));
        tvTitle.setTextSize(21f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(tvTitle);

        TextView tvSub = new TextView(ctx);
        tvSub.setText("Liya Baby control center");
        tvSub.setTextColor(Color.parseColor("#64748B"));
        tvSub.setTextSize(12.5f);
        titleCol.addView(tvSub);
        header.addView(titleCol);

        TextView btnClose = new TextView(ctx);
        btnClose.setText("✕");
        btnClose.setTextColor(Color.parseColor("#94A3B8"));
        btnClose.setTextSize(15f);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setBackground(makePressDrawable(ctx, "#162235", "#243652", dp(ctx, 18), false));
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(dp(ctx, 36), dp(ctx, 36));
        btnClose.setLayoutParams(closeLp);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        header.addView(btnClose);
        sheet.addView(header);

        // Scrollable content limited to ~72% screen height so nothing clips awkwardly
        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        int maxH = Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.72f);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sheet.addView(scroll, scrollLp);
        // Cap height cleanly via a max-height pass after attach
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.min(maxH, dp(ctx, 560))));

        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(ctx, 2), 0, dp(ctx, 6));
        scroll.addView(content);

        // 1. PROFILE HERO CARD (tappable -> Account & Switch Email)
        LinearLayout hero = new LinearLayout(ctx);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setBackground(makePressDrawable(ctx, "#111D30", "#1E304B", dp(ctx, 20), true));
        hero.setPadding(dp(ctx, 14), dp(ctx, 14), dp(ctx, 14), dp(ctx, 12));
        hero.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); if (listener != null) listener.onOpenAccountCard(); }
        });

        LinearLayout heroTop = new LinearLayout(ctx);
        heroTop.setOrientation(LinearLayout.HORIZONTAL);
        heroTop.setGravity(Gravity.CENTER_VERTICAL);

        TextView avatar = new TextView(ctx);
        avatar.setText(initial);
        avatar.setTextColor(Color.WHITE);
        avatar.setTextSize(19f);
        avatar.setTypeface(Typeface.DEFAULT_BOLD);
        avatar.setGravity(Gravity.CENTER);
        GradientDrawable avatarBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                isOwner
                        ? new int[]{Color.parseColor("#0EA5E9"), Color.parseColor("#6366F1")}
                        : new int[]{Color.parseColor("#14B8A6"), Color.parseColor("#2563EB")}
        );
        avatarBg.setShape(GradientDrawable.OVAL);
        avatar.setBackground(avatarBg);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(ctx, 46), dp(ctx, 46));
        avLp.rightMargin = dp(ctx, 12);
        heroTop.addView(avatar, avLp);

        LinearLayout nameCol = new LinearLayout(ctx);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        nameCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout nameRow = new LinearLayout(ctx);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvName = new TextView(ctx);
        tvName.setText(userName);
        tvName.setTextColor(Color.parseColor("#F8FAFC"));
        tvName.setTextSize(15.5f);
        tvName.setTypeface(Typeface.DEFAULT_BOLD);
        tvName.setSingleLine(true);
        tvName.setEllipsize(TextUtils.TruncateAt.END);
        nameRow.addView(tvName);

        if (isOwner) {
            TextView ownerTag = new TextView(ctx);
            ownerTag.setText("OWNER");
            ownerTag.setTextColor(Color.parseColor("#38BDF8"));
            ownerTag.setTextSize(9.5f);
            ownerTag.setTypeface(Typeface.DEFAULT_BOLD);
            ownerTag.setPadding(dp(ctx, 6), dp(ctx, 2), dp(ctx, 6), dp(ctx, 2));
            GradientDrawable tagBg = new GradientDrawable();
            tagBg.setColor(Color.parseColor("#152C48"));
            tagBg.setCornerRadius(dp(ctx, 6));
            ownerTag.setBackground(tagBg);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tLp.leftMargin = dp(ctx, 8);
            nameRow.addView(ownerTag, tLp);
        }
        nameCol.addView(nameRow);

        if (!userEmail.isEmpty()) {
            TextView tvEmail = new TextView(ctx);
            tvEmail.setText(userEmail);
            tvEmail.setTextColor(Color.parseColor("#94A3B8"));
            tvEmail.setTextSize(12f);
            tvEmail.setSingleLine(true);
            tvEmail.setEllipsize(TextUtils.TruncateAt.END);
            nameCol.addView(tvEmail);
        }
        heroTop.addView(nameCol);

        TextView heroChev = new TextView(ctx);
        heroChev.setText("›");
        heroChev.setTextColor(Color.parseColor("#64748B"));
        heroChev.setTextSize(22f);
        heroChev.setPadding(dp(ctx, 6), 0, dp(ctx, 2), 0);
        heroTop.addView(heroChev);
        hero.addView(heroTop);

        if (!modelName.isEmpty() || !voiceName.isEmpty()) {
            View heroDiv = new View(ctx);
            heroDiv.setBackgroundColor(Color.parseColor("#1C2C45"));
            LinearLayout.LayoutParams hdLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1));
            hdLp.topMargin = dp(ctx, 11);
            hdLp.bottomMargin = dp(ctx, 9);
            hero.addView(heroDiv, hdLp);

            LinearLayout chipsRow = new LinearLayout(ctx);
            chipsRow.setOrientation(LinearLayout.HORIZONTAL);
            if (!modelName.isEmpty()) {
                chipsRow.addView(buildSettingsMetaChip(ctx, "MODEL", modelName, "#38BDF8"));
            }
            if (!voiceName.isEmpty()) {
                View gap = new View(ctx);
                chipsRow.addView(gap, new LinearLayout.LayoutParams(dp(ctx, 8), 1));
                chipsRow.addView(buildSettingsMetaChip(ctx, "VOICE", voiceName, "#A78BFA"));
            }
            hero.addView(chipsRow);
        }

        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        heroLp.bottomMargin = dp(ctx, 16);
        content.addView(hero, heroLp);

        // 2. SECTION: SYSTEM CONTROL (with live ON/OFF status badges!)
        boolean accEnabled = false;
        boolean notifEnabled = false;
        try { accEnabled = LiyaAccessibilityService.isServiceEnabled(ctx); } catch (Exception ignored) {}
        try { notifEnabled = LiyaNotificationListenerService.isServiceEnabled(ctx); } catch (Exception ignored) {}

        addSettingsSectionHeader(ctx, content, "PHONE & LIVE CONTROL");
        LinearLayout grpControl = createSettingsGroup(ctx);
        addSettingsGroupRow(ctx, grpControl, R.drawable.ic_sliders, "#122B3F", "#38BDF8",
                "Accessibility Full Control",
                accEnabled ? "Screen tap, scroll & auto-send active" : "Tap to enable full hands-free control",
                accEnabled ? "ON" : "OFF", accEnabled, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dialog.dismiss();
                        LiyaAccessibilityService.openAccessibilitySettings(ctx);
                    }
                });
        addSettingsGroupRow(ctx, grpControl, R.drawable.ic_inbox_pro, "#13293A", "#22D3EE",
                "Notification Reader & Reply",
                notifEnabled ? "Reading & direct reply enabled" : "Tap to enable Notification Access",
                notifEnabled ? "ON" : "OFF", notifEnabled, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        dialog.dismiss();
                        LiyaNotificationListenerService.openNotificationListenerSettings(ctx);
                    }
                });
        addSettingsGroupRow(ctx, grpControl, R.drawable.ic_orb_pro, "#102C26", "#34D399",
                "Live Background Orb",
                hasOverlayPerm ? "Floats over apps during Live mode" : "Tap to enable Draw Over Apps",
                hasOverlayPerm ? "ON" : "OFF", hasOverlayPerm, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { dialog.dismiss(); if (listener != null) listener.onFloatingOrbClick(); }
                });
        content.addView(grpControl);

        // 3. SECTION: WORKSPACE & TOOLS
        addSettingsSectionHeader(ctx, content, "WORKSPACE & TOOLS");
        LinearLayout grpTools = createSettingsGroup(ctx);
        addSettingsGroupRow(ctx, grpTools, R.drawable.ic_folder_modern, "#10283E", "#60A5FA",
                "NexFile Hub",
                "File manager, media player & safe folder",
                null, false, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { dialog.dismiss(); if (listener != null) listener.onOpenNexFileHub(); }
                });
        addSettingsGroupRow(ctx, grpTools, R.drawable.ic_safe_folder, "#231E3E", "#A78BFA",
                "App Permissions",
                "Storage, mic, SMS, contacts & calls",
                null, false, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { dialog.dismiss(); if (listener != null) listener.onRequestPermissions(); }
                });
        addSettingsGroupRow(ctx, grpTools, R.drawable.ic_key_pro, "#102E27", "#2DD4BF",
                "My Gemini API Key",
                "Use or update your personal API key",
                null, false, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { dialog.dismiss(); if (listener != null) listener.onOpenCustomApiKey(); }
                });
        content.addView(grpTools);

        // 4. SECTION: ACCOUNT & STORAGE
        addSettingsSectionHeader(ctx, content, "ACCOUNT & STORAGE");
        LinearLayout grpAccount = createSettingsGroup(ctx);
        addSettingsGroupRow(ctx, grpAccount, R.drawable.ic_user_pro, "#142642", "#60A5FA",
                "Account & Switch Email",
                "Manage signed-in profile & sign out",
                null, false, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { dialog.dismiss(); if (listener != null) listener.onOpenAccountCard(); }
                });
        addSettingsGroupRow(ctx, grpAccount, R.drawable.ic_trash_pro, "#2E1924", "#FB7185",
                "Local Image Cache",
                cachedCount + " cached file(s) • Tap to clear",
                cachedReadableSize, false, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { dialog.dismiss(); if (listener != null) listener.onClearLocalCache(); }
                });
        addSettingsGroupRow(ctx, grpAccount, R.drawable.ic_phone_pro, "#102B2E", "#38BDF8",
                "Contact Developer",
                ownerPhone + " • " + ownerTelegram,
                null, false, false,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { dialog.dismiss(); if (listener != null) listener.onContactSayem(); }
                });
        content.addView(grpAccount);

        // Subtle footer caption
        TextView footer = new TextView(ctx);
        footer.setText("Liya Baby  •  com.ai.app.my");
        footer.setTextColor(Color.parseColor("#475569"));
        footer.setTextSize(11f);
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = dp(ctx, 14);
        fLp.bottomMargin = dp(ctx, 4);
        content.addView(footer, fLp);

        dialog.show();
    }

    private static View buildSettingsMetaChip(Context ctx, String label, String value, String accentHex) {
        LinearLayout chip = new LinearLayout(ctx);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(ctx, 9), dp(ctx, 5), dp(ctx, 9), dp(ctx, 5));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#0B1424"));
        bg.setCornerRadius(dp(ctx, 9));
        bg.setStroke(dp(ctx, 1), Color.parseColor("#1D2D46"));
        chip.setBackground(bg);

        TextView tvL = new TextView(ctx);
        tvL.setText(label + " ");
        tvL.setTextColor(Color.parseColor(accentHex));
        tvL.setTextSize(10f);
        tvL.setTypeface(Typeface.DEFAULT_BOLD);
        chip.addView(tvL);

        TextView tvV = new TextView(ctx);
        tvV.setText(value);
        tvV.setTextColor(Color.parseColor("#E2E8F0"));
        tvV.setTextSize(11f);
        tvV.setSingleLine(true);
        tvV.setEllipsize(TextUtils.TruncateAt.END);
        chip.addView(tvV);

        return chip;
    }

    private static void addSettingsSectionHeader(Context ctx, LinearLayout parent, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#64748B"));
        tv.setTextSize(11f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        if (Build.VERSION.SDK_INT >= 21) tv.setLetterSpacing(0.08f);
        tv.setPadding(dp(ctx, 6), dp(ctx, 2), dp(ctx, 6), dp(ctx, 7));
        parent.addView(tv);
    }

    private static LinearLayout createSettingsGroup(Context ctx) {
        LinearLayout group = new LinearLayout(ctx);
        group.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#111C2E"));
        bg.setCornerRadius(dp(ctx, 18));
        bg.setStroke(dp(ctx, 1), Color.parseColor("#1C2B42"));
        group.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 15);
        group.setLayoutParams(lp);
        return group;
    }

    private static void addSettingsGroupRow(Context ctx, LinearLayout group,
                                            int iconRes, String iconBgHex, String iconTintHex,
                                            String title, String subtitle,
                                            @Nullable String trailingBadge, boolean badgePositive,
                                            boolean showDivider,
                                            View.OnClickListener clickListener) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(ctx, 13), dp(ctx, 12), dp(ctx, 12), dp(ctx, 12));
        row.setClickable(true);
        row.setFocusable(true);
        if (Build.VERSION.SDK_INT >= 21) {
            row.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(Color.parseColor("#2238BDF8")),
                    null,
                    null
            ));
        }
        row.setOnClickListener(clickListener);

        FrameLayout iconBox = new FrameLayout(ctx);
        GradientDrawable iconBg = new GradientDrawable();
        iconBg.setColor(Color.parseColor(iconBgHex));
        iconBg.setCornerRadius(dp(ctx, 11));
        iconBox.setBackground(iconBg);
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setColorFilter(Color.parseColor(iconTintHex));
        FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(dp(ctx, 19), dp(ctx, 19), Gravity.CENTER);
        iconBox.addView(iv, ivLp);
        LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(dp(ctx, 36), dp(ctx, 36));
        ibLp.rightMargin = dp(ctx, 12);
        row.addView(iconBox, ibLp);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title);
        tvTitle.setTextColor(Color.parseColor("#F1F5F9"));
        tvTitle.setTextSize(14.5f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setSingleLine(true);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(tvTitle);

        TextView tvSub = new TextView(ctx);
        tvSub.setText(subtitle);
        tvSub.setTextColor(Color.parseColor("#8296B0"));
        tvSub.setTextSize(11.8f);
        tvSub.setMaxLines(2);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = dp(ctx, 1);
        textCol.addView(tvSub, sLp);
        row.addView(textCol);

        if (trailingBadge != null && !trailingBadge.isEmpty()) {
            TextView badge = new TextView(ctx);
            badge.setText(trailingBadge);
            badge.setTextSize(10.5f);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            boolean isOnOff = "ON".equals(trailingBadge) || "OFF".equals(trailingBadge);
            if (isOnOff) {
                badge.setTextColor(Color.parseColor(badgePositive ? "#34D399" : "#FBBF24"));
                GradientDrawable bBg = new GradientDrawable();
                bBg.setColor(Color.parseColor(badgePositive ? "#0D2F27" : "#2D2310"));
                bBg.setCornerRadius(dp(ctx, 7));
                badge.setBackground(bBg);
                badge.setPadding(dp(ctx, 8), dp(ctx, 3), dp(ctx, 8), dp(ctx, 3));
            } else {
                badge.setTextColor(Color.parseColor("#94A3B8"));
                badge.setPadding(dp(ctx, 4), 0, dp(ctx, 4), 0);
            }
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.leftMargin = dp(ctx, 6);
            row.addView(badge, bLp);
        }

        TextView chev = new TextView(ctx);
        chev.setText("›");
        chev.setTextColor(Color.parseColor("#475569"));
        chev.setTextSize(20f);
        chev.setPadding(dp(ctx, 6), 0, dp(ctx, 2), 0);
        row.addView(chev);

        group.addView(row);

        if (showDivider) {
            View div = new View(ctx);
            div.setBackgroundColor(Color.parseColor("#1A293F"));
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1));
            dLp.leftMargin = dp(ctx, 61);
            group.addView(div, dLp);
        }
    }

    private static android.graphics.drawable.Drawable makePressDrawable(Context ctx, String fillHex, String strokeHex, int radiusPx, boolean hasStroke) {
        GradientDrawable base = new GradientDrawable();
        base.setColor(Color.parseColor(fillHex));
        base.setCornerRadius(radiusPx);
        if (hasStroke) base.setStroke(dp(ctx, 1), Color.parseColor(strokeHex));
        if (Build.VERSION.SDK_INT >= 21) {
            return new RippleDrawable(ColorStateList.valueOf(Color.parseColor("#2638BDF8")), base, null);
        }
        return base;
    }

    public static void showChatOptionsDialog(final Context ctx, final String title, int msgCount, final ChatActionListener listener) {
        CosmicDialogRef ref = inflateCosmicDialog(ctx, R.drawable.ic_edit_pro, title, msgCount + " messages", null, "Cancel");
        final Dialog dialog = ref.dialog;
        addStyledOptionCard(ctx, ref.body, R.drawable.ic_edit_pro, "#102438", "Rename Chat", "Change conversation title", new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); showRenameChatDialog(ctx, title, listener); }
        });
        addStyledOptionCard(ctx, ref.body, R.drawable.ic_trash_pro, "#2B141A", "Delete Chat", "Delete permanently", new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); confirmDeleteChat(ctx, title, listener); }
        });
        ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        dialog.show();
    }

    public static void showRenameChatDialog(Context ctx, String oldTitle, final ChatActionListener listener) {
        CosmicDialogRef ref = inflateCosmicDialog(ctx, R.drawable.ic_edit_pro, "Rename Chat", "Enter a new title for this chat", null, "Cancel");
        final EditText et = createStyledAuthInput(ctx, "Chat title...", InputType.TYPE_CLASS_TEXT);
        et.setText(oldTitle);
        ref.body.addView(et);
        ref.primaryBtn.setVisibility(View.VISIBLE);
        ref.primaryBtn.setText("Save Name");
        final Dialog dialog = ref.dialog;
        ref.primaryBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String n = et.getText().toString().trim();
                if (!n.isEmpty() && listener != null) {
                    listener.onRename(n);
                    dialog.dismiss();
                }
            }
        });
        ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        dialog.show();
    }

    public static void confirmDeleteChat(Context ctx, String title, final ChatActionListener listener) {
        CosmicDialogRef ref = inflateCosmicDialog(ctx, R.drawable.ic_trash_pro, "Delete Chat?", "This conversation will be permanently deleted", "\"" + title + "\"", "Cancel");
        final Dialog dialog = ref.dialog;
        addStyledOptionCard(ctx, ref.body, R.drawable.ic_trash_pro, "#33141B", "Yes, Delete", "Chat history and cached images will be removed", new View.OnClickListener() {
            @Override public void onClick(View v) {
                dialog.dismiss();
                if (listener != null) listener.onConfirmDelete();
            }
        });
        ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        dialog.show();
    }

    public static void showUserMessageOptionsDialog(final Context ctx, final String msgText, final UserMsgActionListener listener) {
        CosmicDialogRef ref = inflateCosmicDialog(ctx, R.drawable.ic_edit_pro, "Message Actions", "Copy or edit this message", msgText, "Cancel");
        final Dialog dialog = ref.dialog;
        addStyledOptionCard(ctx, ref.body, R.drawable.ic_spark_pro, "#102438", "Copy Message", "Copy to clipboard", new View.OnClickListener() {
            @Override public void onClick(View v) {
                dialog.dismiss();
                copyTextSafe(ctx, "LiyaBaby", msgText);
                Toast.makeText(ctx, "Copied!", Toast.LENGTH_SHORT).show();
            }
        });
        addStyledOptionCard(ctx, ref.body, R.drawable.ic_edit_pro, "#102822", "Edit in Prompt Box", "Edit and resend", new View.OnClickListener() {
            @Override public void onClick(View v) {
                dialog.dismiss();
                if (listener != null) listener.onEditInPrompt(msgText);
            }
        });
        ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        dialog.show();
    }

    public static void showAllFilesAccessDialog(Context ctx, final Runnable onGrant) {
        CosmicDialogRef ref = inflateCosmicDialog(
                ctx,
                R.drawable.ic_folder_modern,
                "All Files Access Required",
                "Grant storage permission for File Manager, Media & Safe Folder",
                "Please allow All Files Access on the next screen so file browsing, downloads, rename, delete, and media features work properly.",
                "Later"
        );
        final Dialog dlg = ref.dialog;
        if (ref.cancelBtn != null) {
            ref.cancelBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { dlg.dismiss(); }
            });
        }
        if (ref.primaryBtn != null) {
            ref.primaryBtn.setVisibility(View.VISIBLE);
            ref.primaryBtn.setText("Allow");
            ref.primaryBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dlg.dismiss();
                    if (onGrant != null) onGrant.run();
                }
            });
        }
        dlg.show();
    }
}
