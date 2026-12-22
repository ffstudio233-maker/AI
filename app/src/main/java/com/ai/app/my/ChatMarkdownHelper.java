package com.ai.app.my;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.method.LinkMovementMethod;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.URLSpan;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ChatMarkdownHelper {

    public interface FooterListener {
        void onToggleSpeak(String fullText, TextView btnSpeak);
        void onRetryLast();
    }

    private static final Handler defaultHandler = new Handler(Looper.getMainLooper());

    public static int dp(Context ctx, int dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    public static void renderMarkdownBlocks(Context ctx, LinearLayout container, String raw) {
        if (ctx == null || container == null) return;
        container.removeAllViews();
        if (raw == null || raw.isEmpty()) return;
        Matcher m = Pattern.compile("```([a-zA-Z0-9_+-]*)[ \\t]*\\r?\\n([\\s\\S]*?)(?:```|$)").matcher(raw);
        int lastEnd = 0;
        while (m.find()) {
            if (m.start() > lastEnd) {
                renderTextAndTables(ctx, container, raw.substring(lastEnd, m.start()));
            }
            addCodeBlockView(ctx, container,
                    m.group(1) != null ? m.group(1).trim() : "",
                    m.group(2) != null ? m.group(2) : "");
            lastEnd = m.end();
        }
        if (lastEnd < raw.length()) {
            renderTextAndTables(ctx, container, raw.substring(lastEnd));
        }
    }

    public static void addAiActionFooter(final Context ctx, LinearLayout container,
                                         final String fullText, final boolean isLastMessage,
                                         boolean isLiveActive, Handler mainHandler,
                                         final FooterListener listener) {
        if (ctx == null || container == null || fullText == null || fullText.trim().isEmpty()) return;
        final Handler h = mainHandler != null ? mainHandler : defaultHandler;

        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout footer = new LinearLayout(ctx);
        footer.setOrientation(LinearLayout.HORIZONTAL);

        final TextView btnCopy = buildFooterChip(ctx, "Copy", "#7CC4FF", "#3300D9F5");
        btnCopy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copyToClipboard(ctx, "LiyaBaby", fullText);
                btnCopy.setText("Copied");
                h.postDelayed(new Runnable() {
                    @Override public void run() { btnCopy.setText("Copy"); }
                }, 1500);
            }
        });
        footer.addView(btnCopy);

        final TextView btnSpeak = buildFooterChip(ctx, "Listen", "#00F5A0", "#3300F5A0");
        btnSpeak.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) listener.onToggleSpeak(fullText, btnSpeak);
            }
        });
        footer.addView(btnSpeak);

        if (isLastMessage && !isLiveActive) {
            TextView btnRetry = buildFooterChip(ctx, "Retry", "#EAF2F8", "#337CC4FF");
            btnRetry.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (listener != null) listener.onRetryLast();
                }
            });
            footer.addView(btnRetry);
        }

        hsv.addView(footer);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, 8);
        container.addView(hsv, lp);
    }

    private static void copyToClipboard(Context ctx, String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, text));
        } catch (Exception ignored) {}
    }

    private static TextView buildFooterChip(Context ctx, String label, String textColorHex, String strokeHex) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(Color.parseColor(textColorHex));
        tv.setTextSize(12f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 12), dp(ctx, 6));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#101D30"));
        gd.setCornerRadius(dp(ctx, 16));
        gd.setStroke(dp(ctx, 1), Color.parseColor(strokeHex));
        tv.setBackground(gd);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(ctx, 8);
        tv.setLayoutParams(lp);
        return tv;
    }

    private static void renderTextAndTables(Context ctx, LinearLayout container, String segment) {
        String[] lines = segment.split("\\n", -1);
        StringBuilder textBuf = new StringBuilder();
        List<String> tableLines = new ArrayList<>();
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("|") && trimmed.endsWith("|") && trimmed.length() > 2) {
                if (textBuf.length() > 0) {
                    addMarkdownTextView(ctx, container, textBuf.toString());
                    textBuf.setLength(0);
                }
                tableLines.add(trimmed);
            } else {
                if (!tableLines.isEmpty()) {
                    addTableView(ctx, container, tableLines);
                    tableLines.clear();
                }
                if (textBuf.length() > 0) textBuf.append("\n");
                textBuf.append(line);
            }
        }
        if (!tableLines.isEmpty()) addTableView(ctx, container, tableLines);
        if (textBuf.length() > 0) addMarkdownTextView(ctx, container, textBuf.toString());
    }

    private static void addMarkdownTextView(Context ctx, LinearLayout container, String text) {
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return;
        TextView tv = new TextView(ctx);
        tv.setTextColor(Color.parseColor("#EAF2F8"));
        tv.setLinkTextColor(Color.parseColor("#00D9F5"));
        tv.setTextSize(15.5f);
        tv.setLineSpacing(dp(ctx, 4), 1.05f);
        tv.setTextIsSelectable(true);
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        tv.setText(parseMarkdownSpannable(trimmed));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 6);
        container.addView(tv, lp);
    }

    private static SpannableStringBuilder parseMarkdownSpannable(String text) {
        SpannableStringBuilder ssb = new SpannableStringBuilder();
        String[] lines = text.split("\\n", -1);
        Pattern numListPat = Pattern.compile("^(\\d+\\.)\\s+(.*)$");
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) ssb.append("\n");
            String tr = lines[i].trim();
            Matcher numM = numListPat.matcher(tr);
            if (tr.startsWith("### ")) {
                int st = ssb.length();
                appendInlineMarkdown(ssb, tr.substring(4));
                ssb.setSpan(new StyleSpan(Typeface.BOLD), st, ssb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new RelativeSizeSpan(1.12f), st, ssb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new ForegroundColorSpan(Color.parseColor("#7CC4FF")), st, ssb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (tr.startsWith("## ")) {
                int st = ssb.length();
                appendInlineMarkdown(ssb, tr.substring(3));
                ssb.setSpan(new StyleSpan(Typeface.BOLD), st, ssb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new ForegroundColorSpan(Color.parseColor("#00F5A0")), st, ssb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (tr.startsWith("- ") || tr.startsWith("* ")) {
                int bStart = ssb.length();
                ssb.append("  •  ");
                ssb.setSpan(new ForegroundColorSpan(Color.parseColor("#00F5A0")), bStart, ssb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                appendInlineMarkdown(ssb, tr.substring(2));
            } else if (numM.matches()) {
                int nStart = ssb.length();
                ssb.append("  ").append(numM.group(1)).append(" ");
                ssb.setSpan(new StyleSpan(Typeface.BOLD), nStart, ssb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                appendInlineMarkdown(ssb, numM.group(2));
            } else {
                appendInlineMarkdown(ssb, lines[i]);
            }
        }
        Matcher tgM = Pattern.compile("@sayemvai1234", Pattern.CASE_INSENSITIVE).matcher(ssb);
        while (tgM.find()) {
            ssb.setSpan(new URLSpan("https://t.me/sayemvai1234"), tgM.start(), tgM.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            ssb.setSpan(new StyleSpan(Typeface.BOLD), tgM.start(), tgM.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            ssb.setSpan(new ForegroundColorSpan(Color.parseColor("#38BDF8")), tgM.start(), tgM.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return ssb;
    }

    private static void appendInlineMarkdown(SpannableStringBuilder ssb, String line) {
        Pattern pat = Pattern.compile("(\\[([^\\]]+?)\\]\\((https?://[^\\s)]+)\\)|\\*\\*(.+?)\\*\\*|`([^`]+?)`|\\*([^*]+?)\\*)");
        Matcher m = pat.matcher(line);
        int last = 0;
        while (m.find()) {
            if (m.start() > last) ssb.append(line.substring(last, m.start()));
            int st = ssb.length();
            if (m.group(2) != null && m.group(3) != null) {
                ssb.append(m.group(2));
                ssb.setSpan(new URLSpan(m.group(3)), st, ssb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(4) != null) {
                ssb.append(m.group(4));
                ssb.setSpan(new StyleSpan(Typeface.BOLD), st, ssb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new ForegroundColorSpan(Color.WHITE), st, ssb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(5) != null) {
                ssb.append(" ").append(m.group(5)).append(" ");
                ssb.setSpan(new TypefaceSpan("monospace"), st, ssb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new ForegroundColorSpan(Color.parseColor("#00F5A0")), st, ssb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new BackgroundColorSpan(Color.parseColor("#182B45")), st, ssb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(6) != null) {
                ssb.append(m.group(6));
                ssb.setSpan(new StyleSpan(Typeface.ITALIC), st, ssb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            last = m.end();
        }
        if (last < line.length()) ssb.append(line.substring(last));
    }

    private static void addCodeBlockView(final Context ctx, LinearLayout container, String lang, final String code) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipToOutline(true);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#070D18"));
        gd.setCornerRadius(dp(ctx, 14));
        gd.setStroke(dp(ctx, 1), Color.parseColor("#3300D9F5"));
        box.setBackground(gd);

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8));
        GradientDrawable headerBg = new GradientDrawable();
        headerBg.setColor(Color.parseColor("#0D1829"));
        headerBg.setCornerRadii(new float[]{
                dp(ctx, 14), dp(ctx, 14),
                dp(ctx, 14), dp(ctx, 14),
                0f, 0f, 0f, 0f
        });
        header.setBackground(headerBg);

        TextView tvLang = new TextView(ctx);
        tvLang.setText(lang.isEmpty() ? "CODE" : lang.toUpperCase(Locale.getDefault()));
        tvLang.setTextColor(Color.parseColor("#00D9F5"));
        tvLang.setTextSize(11f);
        tvLang.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        header.addView(tvLang, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final TextView btnCopy = new TextView(ctx);
        btnCopy.setText("Copy");
        btnCopy.setTextColor(Color.parseColor("#00F5A0"));
        btnCopy.setTextSize(11.5f);
        btnCopy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copyToClipboard(ctx, "LiyaCode", code);
                btnCopy.setText("Copied");
                defaultHandler.postDelayed(new Runnable() {
                    @Override public void run() { btnCopy.setText("Copy"); }
                }, 1500);
            }
        });
        header.addView(btnCopy);
        box.addView(header);

        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 12));
        TextView tvCode = new TextView(ctx);
        tvCode.setTypeface(Typeface.MONOSPACE);
        tvCode.setTextSize(12.5f);
        tvCode.setTextColor(Color.parseColor("#DCE8FA"));
        tvCode.setTextIsSelectable(true);
        tvCode.setText(code);
        hsv.addView(tvCode);
        box.addView(hsv);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, 6);
        lp.bottomMargin = dp(ctx, 8);
        container.addView(box, lp);
    }

    private static void addTableView(Context ctx, LinearLayout container, List<String> rows) {
        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setClipToOutline(true);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#08101D"));
        gd.setCornerRadius(dp(ctx, 12));
        gd.setStroke(dp(ctx, 1), Color.parseColor("#2A4B7C"));
        hsv.setBackground(gd);

        TableLayout table = new TableLayout(ctx);
        boolean isHeader = true;
        for (String r : rows) {
            if (r.replaceAll("[|\\-:\\s]", "").isEmpty()) continue;
            String inner = r.substring(1, r.length() - 1);
            String[] cols = inner.split("\\|", -1);
            TableRow tr = new TableRow(ctx);
            tr.setBackgroundColor(Color.parseColor(isHeader ? "#122238" : "#08101D"));
            for (String c : cols) {
                TextView cell = new TextView(ctx);
                cell.setText(c.trim());
                cell.setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8));
                cell.setTextSize(13f);
                cell.setTextColor(Color.parseColor(isHeader ? "#00F5A0" : "#DCE8FA"));
                if (isHeader) cell.setTypeface(null, Typeface.BOLD);
                tr.addView(cell);
            }
            table.addView(tr);
            isHeader = false;
        }
        hsv.addView(table);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, 6);
        lp.bottomMargin = dp(ctx, 8);
        container.addView(hsv, lp);
    }
}
