package com.ai.app.my;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.media.MediaScannerConnection;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Layout;
import android.text.Spannable;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CodeEditorActivity extends AppCompatActivity {

    public static final String EXTRA_FILE_PATH = "extra_file_path";

    private static final String[] JAVA_KEYWORDS = {
            "package", "import", "public", "private", "protected", "class", "interface",
            "extends", "implements", "static", "final", "void", "return", "if", "else",
            "for", "while", "do", "switch", "case", "break", "continue", "new", "try",
            "catch", "finally", "throw", "throws", "boolean", "int", "long", "float",
            "double", "char", "byte", "short", "true", "false", "null", "this", "super",
            "instanceof", "synchronized", "volatile", "transient"
    };

    private static final Pattern STRING_PATTERN = Pattern.compile("\"(\\\\.|[^\"\\\\])*\"|'(\\\\.|[^'\\\\])*'");
    private static final Pattern COMMENT_PATTERN = Pattern.compile("//[^\\n]*|/\\*[\\s\\S]*?\\*/");
    private static final Pattern ANNOTATION_PATTERN = Pattern.compile("@[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern NUMBER_PATTERN = Pattern.compile("\\b\\d+(\\.\\d+)?[fFLdD]?\\b");
    private static final Pattern XML_TAG_PATTERN = Pattern.compile("</?[A-Za-z0-9_.:-]+|\\s+[A-Za-z0-9_.:-]+(?==)");

    private File targetFile;
    private String fileExt = "";
    private EditText etCode;
    private TextView tvLineNumbers, tvFileName, tvEditorStatus;
    private ScrollView scrollEditorBody;
    private HorizontalScrollView hScrollCode;

    private LinearLayout layoutSearchBar, layoutSymbolBar, topEditorBar;
    private View rootCodeEditor;
    private EditText etSearchQuery, etEditorReplace;
    private TextView tvSearchCount, tvSearchNext;

    private float currentTextSizeSp = 13.5f;
    private float pendingZoomSp = 13.5f;
    private ScaleGestureDetector scaleDetector;
    private View.OnTouchListener zoomTouchListener;
    private boolean isPinching = false;

    private boolean autoSymbolPair = true;
    private boolean autoIndent = true;
    private boolean showIndentGuides = true;
    private boolean darkTheme = false;
    private boolean hasUnsavedChanges = false;

    private final List<String> undoStack = new ArrayList<>();
    private final List<String> redoStack = new ArrayList<>();
    private boolean isApplyingHistory = false;
    private boolean isHighlighting = false;
    private String lastRecordedText = "";
    private String savedSnapshot = "";

    private final List<Integer> matchIndices = new ArrayList<>();
    private int currentMatchIndex = -1;
    private String activeSearchTerm = "";

    private final Paint indentGuidePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable highlightRunnable = new Runnable() {
        @Override
        public void run() {
            applySyntaxHighlighting();
            updateStatusBar();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SharedPreferences prefs = getSharedPreferences("CodeEditorPrefs", MODE_PRIVATE);
        darkTheme = prefs.getBoolean("dark_theme", false);
        autoSymbolPair = prefs.getBoolean("auto_pair", true);
        autoIndent = prefs.getBoolean("auto_indent", true);
        showIndentGuides = prefs.getBoolean("indent_guides", true);

        setContentView(R.layout.code_editor);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        String path = getIntent().getStringExtra(EXTRA_FILE_PATH);
        if (path == null || !new File(path).exists()) {
            Toast.makeText(this, "File not found", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        targetFile = new File(path);
        String nameLower = targetFile.getName().toLowerCase(Locale.US);
        int dot = nameLower.lastIndexOf('.');
        fileExt = dot >= 0 ? nameLower.substring(dot + 1) : "";

        rootCodeEditor = findViewById(R.id.rootCodeEditor);
        topEditorBar = findViewById(R.id.topEditorBar);
        tvFileName = findViewById(R.id.tvEditorFileName);
        tvEditorStatus = findViewById(R.id.tvEditorStatus);
        tvLineNumbers = findViewById(R.id.tvLineNumbers);
        scrollEditorBody = findViewById(R.id.scrollEditorBody);
        hScrollCode = findViewById(R.id.hScrollCode);
        etCode = findViewById(R.id.etCodeContent);
        layoutSearchBar = findViewById(R.id.layoutEditorSearchBar);
        layoutSymbolBar = findViewById(R.id.layoutSymbolBar);
        etSearchQuery = findViewById(R.id.etEditorSearch);
        etEditorReplace = findViewById(R.id.etEditorReplace);
        tvSearchCount = findViewById(R.id.tvEditorSearchCount);
        tvSearchNext = findViewById(R.id.tvEditorSearchNext);

        if (tvFileName != null) {
            tvFileName.setText(targetFile.getName());
        }

        etCode.setTypeface(Typeface.MONOSPACE);
        tvLineNumbers.setTypeface(Typeface.MONOSPACE);
        indentGuidePaint.setStyle(Paint.Style.STROKE);
        indentGuidePaint.setStrokeWidth(2f);

        setupIndentGuideOverlay();
        applyEditorTheme();
        setupPinchZoom();
        loadFileContent();
        setupListeners();
        setupBackHandler();
    }

    private void setupIndentGuideOverlay() {
        if (etCode == null) return;
        etCode.getOverlay().clear();
        etCode.getOverlay().add(new android.graphics.drawable.Drawable() {
            @Override
            public void draw(Canvas canvas) {
                if (!showIndentGuides || etCode == null) return;
                Layout layout = etCode.getLayout();
                if (layout == null) return;

                String text = etCode.getText().toString();
                if (text.isEmpty()) return;

                indentGuidePaint.setColor(darkTheme
                        ? Color.parseColor("#334155")
                        : Color.parseColor("#CBD5E1"));

                float spaceWidth = etCode.getPaint().measureText(" ");
                if (spaceWidth <= 0f) spaceWidth = 14f;
                float indentStep = spaceWidth * 4f;
                float leftOffset = etCode.getPaddingLeft();

                int firstLine = 0;
                int lastLine = Math.max(0, layout.getLineCount() - 1);
                if (scrollEditorBody != null) {
                    int scrollY = scrollEditorBody.getScrollY();
                    firstLine = Math.max(0, layout.getLineForVertical(scrollY) - 2);
                    lastLine = Math.min(layout.getLineCount() - 1, layout.getLineForVertical(scrollY + scrollEditorBody.getHeight()) + 2);
                }

                for (int line = firstLine; line <= lastLine; line++) {
                    int lineStart = layout.getLineStart(line);
                    int lineEnd = layout.getLineEnd(line);
                    String lineStr = text.substring(lineStart, Math.min(text.length(), lineEnd));
                    if (lineStr.trim().isEmpty()) continue;

                    int spaces = 0;
                    for (int i = 0; i < lineStr.length(); i++) {
                        char c = lineStr.charAt(i);
                        if (c == ' ') spaces++;
                        else if (c == '\t') spaces += 4;
                        else break;
                    }

                    int levels = spaces / 4;
                    float topY = layout.getLineTop(line) + etCode.getPaddingTop();
                    float bottomY = layout.getLineBottom(line) + etCode.getPaddingTop();

                    for (int lvl = 1; lvl <= levels; lvl++) {
                        float x = leftOffset + (lvl - 1) * indentStep + (spaceWidth * 0.5f);
                        canvas.drawLine(x, topY, x, bottomY, indentGuidePaint);
                    }
                }
            }

            @Override
            public void setAlpha(int alpha) {
                indentGuidePaint.setAlpha(alpha);
            }

            @Override
            public void setColorFilter(android.graphics.ColorFilter colorFilter) {
                indentGuidePaint.setColorFilter(colorFilter);
            }

            @Override
            public int getOpacity() {
                return android.graphics.PixelFormat.TRANSLUCENT;
            }
        });
    }

    private void setupBackHandler() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (layoutSearchBar != null && layoutSearchBar.getVisibility() == View.VISIBLE) {
                    closeSearchBar();
                    return;
                }
                if (hasUnsavedChanges) {
                    showUnsavedChangesDialog();
                } else {
                    finish();
                }
            }
        });
    }

    private void showUnsavedChangesDialog() {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(darkTheme ? Color.parseColor("#1E293B") : Color.WHITE);
        card.setRadius(32f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(44, 36, 44, 28);
        box.setMinimumWidth(760);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Unsaved changes");
        tvTitle.setTextSize(18);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(darkTheme ? Color.WHITE : Color.parseColor("#1F1F1F"));
        box.addView(tvTitle);

        TextView tvMsg = new TextView(this);
        tvMsg.setText("Do you want to save your changes before leaving?");
        tvMsg.setTextSize(13);
        tvMsg.setTextColor(darkTheme ? Color.parseColor("#94A3B8") : Color.parseColor("#475569"));
        tvMsg.setPadding(0, 14, 0, 24);
        box.addView(tvMsg);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END);

        TextView btnDiscard = new TextView(this);
        btnDiscard.setText("Discard");
        btnDiscard.setTextSize(14);
        btnDiscard.setTypeface(null, Typeface.BOLD);
        btnDiscard.setTextColor(Color.parseColor("#E11D48"));
        btnDiscard.setPadding(24, 14, 32, 14);
        btnDiscard.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); finish(); }
        });

        MaterialButton btnSave = new MaterialButton(this);
        btnSave.setText("Save");
        btnSave.setBackgroundColor(Color.parseColor("#0D9488"));
        btnSave.setTextColor(Color.WHITE);
        btnSave.setCornerRadius(24);
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
                if (saveFileContent()) {
                    finish();
                }
            }
        });

        row.addView(btnDiscard);
        row.addView(btnSave);
        box.addView(row);

        card.addView(box);
        dlg.setContentView(card);
        dlg.show();
    }

    private void buildQuickSymbolBar() {
        if (layoutSymbolBar == null) return;
        layoutSymbolBar.removeAllViews();

        String[] quickActions = {"TAB", "DUP", "DEL", "//"};
        for (final String act : quickActions) {
            TextView tvAct = new TextView(this);
            tvAct.setText(act);
            tvAct.setTextSize(11);
            tvAct.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            tvAct.setTextColor(Color.parseColor("#0D9488"));
            tvAct.setGravity(Gravity.CENTER);
            tvAct.setPadding(18, 8, 18, 8);
            tvAct.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if ("TAB".equals(act)) insertTextAtCursor("    ");
                    else if ("DUP".equals(act)) duplicateCurrentLine();
                    else if ("DEL".equals(act)) deleteCurrentLine();
                    else if ("//".equals(act)) toggleLineComment();
                }
            });
            layoutSymbolBar.addView(tvAct);
        }

        String[] symbols = {"{", "}", "(", ")", ";", "\"", "'", "=", "+", "-", "/", "*", "<", ">", "[", "]", ":", "."};
        for (final String sym : symbols) {
            TextView tvSym = new TextView(this);
            tvSym.setText(sym);
            tvSym.setTextSize(15);
            tvSym.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            tvSym.setTextColor(darkTheme ? Color.parseColor("#E2E8F0") : Color.parseColor("#1F1F1F"));
            tvSym.setGravity(Gravity.CENTER);
            tvSym.setPadding(22, 8, 22, 8);
            tvSym.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    insertTextAtCursor(sym);
                }
            });
            layoutSymbolBar.addView(tvSym);
        }
    }

    private void insertTextAtCursor(String str) {
        etCode.requestFocus();
        int start = Math.max(0, etCode.getSelectionStart());
        int end = Math.max(start, etCode.getSelectionEnd());
        etCode.getText().replace(start, end, str);
        etCode.setSelection(Math.min(etCode.getText().length(), start + str.length()));
    }

    private int[] getCurrentLineBounds(String text, int cursorPos) {
        int lineStart = text.lastIndexOf('\n', Math.max(0, cursorPos - 1));
        lineStart = lineStart < 0 ? 0 : lineStart + 1;
        int lineEnd = text.indexOf('\n', cursorPos);
        if (lineEnd < 0) lineEnd = text.length();
        return new int[]{lineStart, lineEnd};
    }

    private void duplicateCurrentLine() {
        Editable ed = etCode.getText();
        String text = ed.toString();
        int cursor = Math.max(0, Math.min(text.length(), etCode.getSelectionStart()));
        int[] bounds = getCurrentLineBounds(text, cursor);
        String line = text.substring(bounds[0], bounds[1]);
        ed.insert(bounds[1], "\n" + line);
        etCode.setSelection(Math.min(ed.length(), bounds[1] + 1 + line.length()));
    }

    private void deleteCurrentLine() {
        Editable ed = etCode.getText();
        String text = ed.toString();
        if (text.isEmpty()) return;
        int cursor = Math.max(0, Math.min(text.length(), etCode.getSelectionStart()));
        int[] bounds = getCurrentLineBounds(text, cursor);
        int delStart = bounds[0];
        int delEnd = bounds[1];
        if (delEnd < text.length()) {
            delEnd += 1;
        } else if (delStart > 0) {
            delStart -= 1;
        }
        ed.delete(delStart, delEnd);
        etCode.setSelection(Math.min(ed.length(), delStart));
    }

    private void toggleLineComment() {
        Editable ed = etCode.getText();
        String text = ed.toString();
        int cursor = Math.max(0, Math.min(text.length(), etCode.getSelectionStart()));
        int[] bounds = getCurrentLineBounds(text, cursor);
        String line = text.substring(bounds[0], bounds[1]);
        String trimmed = line.trim();
        if (trimmed.startsWith("//")) {
            int idx = line.indexOf("//");
            String uncommented = line.substring(0, idx) + line.substring(idx + 2);
            if (uncommented.length() > idx && uncommented.charAt(idx) == ' ') {
                uncommented = uncommented.substring(0, idx) + uncommented.substring(idx + 1);
            }
            ed.replace(bounds[0], bounds[1], uncommented);
        } else {
            int indentEnd = bounds[0];
            while (indentEnd < bounds[1] && (text.charAt(indentEnd) == ' ' || text.charAt(indentEnd) == '\t')) {
                indentEnd++;
            }
            ed.insert(indentEnd, "// ");
        }
    }

    private void setParentsDisallowIntercept(boolean disallow) {
        if (hScrollCode != null) hScrollCode.requestDisallowInterceptTouchEvent(disallow);
        if (scrollEditorBody != null) scrollEditorBody.requestDisallowInterceptTouchEvent(disallow);
        ViewParent p = etCode != null ? etCode.getParent() : null;
        while (p != null) {
            if (p instanceof ViewGroup) {
                ((ViewGroup) p).requestDisallowInterceptTouchEvent(disallow);
            }
            p = p.getParent();
        }
    }

    private void setupPinchZoom() {
        pendingZoomSp = currentTextSizeSp;

        scaleDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScaleBegin(ScaleGestureDetector detector) {
                isPinching = true;
                pendingZoomSp = currentTextSizeSp;
                setParentsDisallowIntercept(true);
                return true;
            }

            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float factor = detector.getScaleFactor();
                // অতিরিক্ত জাম্প ঠেকাতে ফ্যাক্টর স্মুথ করা হয়েছে
                float smoothFactor = 1.0f + (factor - 1.0f) * 0.65f;
                float nextSize = Math.max(10f, Math.min(26f, pendingZoomSp * smoothFactor));
                if (Math.abs(nextSize - pendingZoomSp) >= 0.15f) {
                    pendingZoomSp = nextSize;
                    currentTextSizeSp = nextSize;
                    etCode.setTextSize(TypedValue.COMPLEX_UNIT_SP, currentTextSizeSp);
                    tvLineNumbers.setTextSize(TypedValue.COMPLEX_UNIT_SP, currentTextSizeSp);
                    etCode.invalidate();
                }
                return true;
            }

            @Override
            public void onScaleEnd(ScaleGestureDetector detector) {
                isPinching = false;
                currentTextSizeSp = pendingZoomSp;
                applyFontSize(currentTextSizeSp);
                setParentsDisallowIntercept(false);
            }
        });

        zoomTouchListener = new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getPointerCount() >= 2) {
                    setParentsDisallowIntercept(true);
                    if (scaleDetector != null) scaleDetector.onTouchEvent(event);
                    return true;
                }
                if (isPinching) {
                    if (scaleDetector != null) scaleDetector.onTouchEvent(event);
                    int action = event.getActionMasked();
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_UP) {
                        isPinching = false;
                        currentTextSizeSp = pendingZoomSp;
                        applyFontSize(currentTextSizeSp);
                        setParentsDisallowIntercept(false);
                    }
                    return true;
                }
                return false;
            }
        };

        etCode.setOnTouchListener(zoomTouchListener);
        if (scrollEditorBody != null) {
            scrollEditorBody.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    if ((event.getPointerCount() >= 2 || isPinching) && zoomTouchListener != null) {
                        return zoomTouchListener.onTouch(v, event);
                    }
                    return false;
                }
            });
            scrollEditorBody.getViewTreeObserver().addOnScrollChangedListener(new android.view.ViewTreeObserver.OnScrollChangedListener() {
                @Override
                public void onScrollChanged() {
                    if (etCode != null) etCode.invalidate();
                }
            });
        }

        etCode.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void sendAccessibilityEvent(View host, int eventType) {
                super.sendAccessibilityEvent(host, eventType);
                updateStatusBar();
            }
        });
    }

    private void applyFontSize(float spSize) {
        etCode.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSize);
        tvLineNumbers.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSize);
        syncLineNumbersHeight();
        etCode.invalidate();
    }

    private void loadFileContent() {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(targetFile), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append("\n");
            }
        } catch (Exception e) {
            sb.append("// Unable to read file");
        }

        String initialText = sb.toString();
        if (initialText.endsWith("\n")) {
            initialText = initialText.substring(0, initialText.length() - 1);
        }

        isApplyingHistory = true;
        etCode.setText(initialText);
        updateLineNumbers(initialText);
        applySyntaxHighlighting();
        lastRecordedText = initialText;
        savedSnapshot = initialText;
        hasUnsavedChanges = false;
        undoStack.clear();
        redoStack.clear();
        undoStack.add(initialText);
        isApplyingHistory = false;
        updateStatusBar();
    }

    private void updateLineNumbers(String content) {
        if (tvLineNumbers == null) return;
        int lineCount = 1;
        for (int i = 0; i < content.length(); i++) {
            if (content.charAt(i) == '\n') {
                lineCount++;
            }
        }
        StringBuilder nums = new StringBuilder();
        for (int i = 1; i <= lineCount; i++) {
            nums.append(i);
            if (i < lineCount) {
                nums.append('\n');
            }
        }
        tvLineNumbers.setText(nums.toString());
        syncLineNumbersHeight();
    }

    private void updateStatusBar() {
        if (tvEditorStatus == null || etCode == null) return;
        String text = etCode.getText().toString();
        int pos = Math.max(0, Math.min(text.length(), etCode.getSelectionStart()));
        int line = 1;
        int lastNewLine = -1;
        for (int i = 0; i < pos; i++) {
            if (text.charAt(i) == '\n') {
                line++;
                lastNewLine = i;
            }
        }
        int col = pos - lastNewLine;
        String lang = fileExt.isEmpty() ? "TEXT" : fileExt.toUpperCase(Locale.US);
        String dirtyDot = hasUnsavedChanges ? " • Unsaved" : "";
        tvEditorStatus.setText(lang + " • Ln " + line + ", Col " + col + dirtyDot);
    }

    private void applySyntaxHighlighting() {
        if (isHighlighting || etCode == null) return;
        Editable ed = etCode.getText();
        if (ed == null || ed.length() > 120000) return;

        isHighlighting = true;
        try {
            ForegroundColorSpan[] oldSpans = ed.getSpans(0, ed.length(), ForegroundColorSpan.class);
            for (ForegroundColorSpan sp : oldSpans) {
                ed.removeSpan(sp);
            }

            String text = ed.toString();
            int kwColor = darkTheme ? Color.parseColor("#C084FC") : Color.parseColor("#7C3AED");
            int strColor = darkTheme ? Color.parseColor("#4ADE80") : Color.parseColor("#15803D");
            int cmtColor = darkTheme ? Color.parseColor("#64748B") : Color.parseColor("#94A3B8");
            int annColor = darkTheme ? Color.parseColor("#FBBF24") : Color.parseColor("#D97706");
            int numColor = darkTheme ? Color.parseColor("#38BDF8") : Color.parseColor("#0284C7");

            if ("java".equals(fileExt) || "kt".equals(fileExt) || "js".equals(fileExt) || "py".equals(fileExt) || "c".equals(fileExt) || "cpp".equals(fileExt)) {
                for (String kw : JAVA_KEYWORDS) {
                    Matcher m = Pattern.compile("\\b" + kw + "\\b").matcher(text);
                    while (m.find()) {
                        ed.setSpan(new ForegroundColorSpan(kwColor), m.start(), m.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                }
                Matcher annM = ANNOTATION_PATTERN.matcher(text);
                while (annM.find()) {
                    ed.setSpan(new ForegroundColorSpan(annColor), annM.start(), annM.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }

            if ("xml".equals(fileExt) || "html".equals(fileExt) || "htm".equals(fileExt)) {
                Matcher tagM = XML_TAG_PATTERN.matcher(text);
                while (tagM.find()) {
                    ed.setSpan(new ForegroundColorSpan(kwColor), tagM.start(), tagM.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }

            Matcher numM = NUMBER_PATTERN.matcher(text);
            while (numM.find()) {
                ed.setSpan(new ForegroundColorSpan(numColor), numM.start(), numM.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            Matcher strM = STRING_PATTERN.matcher(text);
            while (strM.find()) {
                ed.setSpan(new ForegroundColorSpan(strColor), strM.start(), strM.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            Matcher cmtM = COMMENT_PATTERN.matcher(text);
            while (cmtM.find()) {
                ed.setSpan(new ForegroundColorSpan(cmtColor), cmtM.start(), cmtM.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        } catch (Exception ignored) {
        } finally {
            isHighlighting = false;
        }
    }

    private void syncLineNumbersHeight() {
        etCode.post(new Runnable() {
            @Override
            public void run() {
                if (etCode.getHeight() > 0 && tvLineNumbers != null) {
                    tvLineNumbers.setMinHeight(etCode.getHeight());
                }
            }
        });
    }

    private void setupListeners() {
        findViewById(R.id.ivEditorBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { getOnBackPressedDispatcher().onBackPressed(); }
        });

        findViewById(R.id.ivEditorUndo).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { performUndo(); }
        });

        findViewById(R.id.ivEditorRedo).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { performRedo(); }
        });

        findViewById(R.id.btnSaveCode).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveFileContent(); }
        });

        findViewById(R.id.ivEditorMore).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showEditorMoreMenu(v); }
        });

        findViewById(R.id.ivCloseEditorSearch).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeSearchBar(); }
        });

        findViewById(R.id.tvReplaceOne).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { replaceCurrentMatch(); }
        });

        findViewById(R.id.tvReplaceAll).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { replaceAllMatches(); }
        });

        etSearchQuery.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                clearMatchHighlights();
                matchIndices.clear();
                currentMatchIndex = -1;
                activeSearchTerm = s.toString();
                tvSearchCount.setText("");
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        etSearchQuery.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH
                        || actionId == EditorInfo.IME_ACTION_DONE
                        || actionId == EditorInfo.IME_ACTION_NEXT
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    triggerSearchNext();
                    return true;
                }
                return false;
            }
        });

        tvSearchNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                triggerSearchNext();
            }
        });

        etCode.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (isHighlighting) return;
                final String currentText = s.toString();
                updateLineNumbers(currentText);
                hasUnsavedChanges = !currentText.equals(savedSnapshot);
                updateStatusBar();
                etCode.invalidate();

                if (!isApplyingHistory) {
                    if (autoSymbolPair && count == 1 && before == 0 && start >= 0 && start < currentText.length()) {
                        char typed = currentText.charAt(start);
                        String pair = null;
                        if (typed == '{') pair = "}";
                        else if (typed == '(') pair = ")";
                        else if (typed == '[') pair = "]";
                        else if (typed == '"') pair = "\"";

                        if (pair != null) {
                            isApplyingHistory = true;
                            etCode.getText().insert(start + 1, pair);
                            etCode.setSelection(start + 1);
                            isApplyingHistory = false;
                            updateLineNumbers(etCode.getText().toString());
                        }
                    } else if (autoIndent && count == 1 && before == 0 && start >= 0 && start < currentText.length() && currentText.charAt(start) == '\n') {
                        int prevLineStart = currentText.lastIndexOf('\n', Math.max(0, start - 1));
                        prevLineStart = prevLineStart < 0 ? 0 : prevLineStart + 1;
                        StringBuilder indent = new StringBuilder();
                        for (int i = prevLineStart; i < start; i++) {
                            char c = currentText.charAt(i);
                            if (c == ' ' || c == '\t') indent.append(c);
                            else break;
                        }
                        if (start > 0 && currentText.charAt(start - 1) == '{') {
                            indent.append("    ");
                        }
                        if (indent.length() > 0) {
                            isApplyingHistory = true;
                            etCode.getText().insert(start + 1, indent.toString());
                            etCode.setSelection(Math.min(etCode.getText().length(), start + 1 + indent.length()));
                            isApplyingHistory = false;
                        }
                    }

                    if (!currentText.equals(lastRecordedText)) {
                        mainHandler.removeCallbacksAndMessages(null);
                        mainHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                String latest = etCode.getText().toString();
                                if (!latest.equals(lastRecordedText)) {
                                    undoStack.add(latest);
                                    if (undoStack.size() > 80) undoStack.remove(0);
                                    redoStack.clear();
                                    lastRecordedText = latest;
                                }
                            }
                        }, 250);
                        mainHandler.postDelayed(highlightRunnable, 180);
                    }
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void triggerSearchNext() {
        String query = etSearchQuery.getText().toString();
        if (query.isEmpty()) {
            clearMatchHighlights();
            matchIndices.clear();
            currentMatchIndex = -1;
            activeSearchTerm = "";
            tvSearchCount.setText("");
            return;
        }

        if (!query.equals(activeSearchTerm) || matchIndices.isEmpty()) {
            activeSearchTerm = query;
            findAllMatches(activeSearchTerm, true);
        } else {
            currentMatchIndex = (currentMatchIndex + 1) % matchIndices.size();
            highlightAndScrollToMatch();
        }
    }

    private void replaceCurrentMatch() {
        if (matchIndices.isEmpty() || currentMatchIndex < 0 || activeSearchTerm.isEmpty()) return;
        String replacement = etEditorReplace != null ? etEditorReplace.getText().toString() : "";
        int pos = matchIndices.get(currentMatchIndex);
        int end = Math.min(etCode.getText().length(), pos + activeSearchTerm.length());
        etCode.getText().replace(pos, end, replacement);
        findAllMatches(activeSearchTerm, false);
    }

    private void replaceAllMatches() {
        if (activeSearchTerm.isEmpty()) return;
        String replacement = etEditorReplace != null ? etEditorReplace.getText().toString() : "";
        String current = etCode.getText().toString();
        String updated = current.replace(activeSearchTerm, replacement);
        if (!current.equals(updated)) {
            etCode.setText(updated);
            updateLineNumbers(updated);
            applySyntaxHighlighting();
            findAllMatches(activeSearchTerm, false);
            Toast.makeText(this, "Replaced all occurrences", Toast.LENGTH_SHORT).show();
        }
    }

    private void performUndo() {
        if (undoStack.size() <= 1) {
            Toast.makeText(this, "Nothing to undo", Toast.LENGTH_SHORT).show();
            return;
        }
        String current = undoStack.remove(undoStack.size() - 1);
        redoStack.add(current);
        String previous = undoStack.get(undoStack.size() - 1);

        isApplyingHistory = true;
        etCode.setText(previous);
        updateLineNumbers(previous);
        applySyntaxHighlighting();
        etCode.setSelection(Math.min(previous.length(), etCode.getSelectionStart()));
        lastRecordedText = previous;
        hasUnsavedChanges = !previous.equals(savedSnapshot);
        isApplyingHistory = false;
        updateStatusBar();
    }

    private void performRedo() {
        if (redoStack.isEmpty()) {
            Toast.makeText(this, "Nothing to redo", Toast.LENGTH_SHORT).show();
            return;
        }
        String nextText = redoStack.remove(redoStack.size() - 1);
        undoStack.add(nextText);

        isApplyingHistory = true;
        etCode.setText(nextText);
        updateLineNumbers(nextText);
        applySyntaxHighlighting();
        etCode.setSelection(Math.min(nextText.length(), etCode.getSelectionStart()));
        lastRecordedText = nextText;
        hasUnsavedChanges = !nextText.equals(savedSnapshot);
        isApplyingHistory = false;
        updateStatusBar();
    }

    private void openSearchBar() {
        if (layoutSearchBar == null) return;
        layoutSearchBar.setVisibility(View.VISIBLE);
        etSearchQuery.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(etSearchQuery, InputMethodManager.SHOW_IMPLICIT);
    }

    private void closeSearchBar() {
        clearMatchHighlights();
        matchIndices.clear();
        currentMatchIndex = -1;
        activeSearchTerm = "";
        etSearchQuery.setText("");
        tvSearchCount.setText("");
        layoutSearchBar.setVisibility(View.GONE);
        applySyntaxHighlighting();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && etSearchQuery != null) {
            imm.hideSoftInputFromWindow(etSearchQuery.getWindowToken(), 0);
        }
    }

    private void clearMatchHighlights() {
        Editable editable = etCode.getText();
        if (editable == null) return;
        BackgroundColorSpan[] spans = editable.getSpans(0, editable.length(), BackgroundColorSpan.class);
        for (BackgroundColorSpan span : spans) {
            editable.removeSpan(span);
        }
    }

    private void findAllMatches(String query, boolean jumpToFirst) {
        clearMatchHighlights();
        matchIndices.clear();
        currentMatchIndex = -1;

        if (query == null || query.isEmpty()) {
            tvSearchCount.setText("");
            return;
        }

        String fullText = etCode.getText().toString();
        String lowerFull = fullText.toLowerCase(Locale.US);
        String lowerQuery = query.toLowerCase(Locale.US);

        int idx = lowerFull.indexOf(lowerQuery);
        while (idx >= 0) {
            matchIndices.add(idx);
            idx = lowerFull.indexOf(lowerQuery, idx + Math.max(1, lowerQuery.length()));
        }

        Editable editable = etCode.getText();
        for (int i = 0; i < matchIndices.size(); i++) {
            int pos = matchIndices.get(i);
            int spanColor = (i == 0 && jumpToFirst)
                    ? Color.parseColor("#86EFAC")
                    : Color.parseColor("#FEF08A");
            editable.setSpan(
                    new BackgroundColorSpan(spanColor),
                    pos,
                    Math.min(editable.length(), pos + query.length()),
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            );
        }

        if (matchIndices.isEmpty()) {
            tvSearchCount.setText("0/0");
        } else {
            currentMatchIndex = jumpToFirst ? 0 : Math.min(currentMatchIndex, matchIndices.size() - 1);
            highlightAndScrollToMatch();
        }
    }

    private void highlightAndScrollToMatch() {
        if (matchIndices.isEmpty() || currentMatchIndex < 0) return;
        clearMatchHighlights();
        Editable editable = etCode.getText();
        for (int i = 0; i < matchIndices.size(); i++) {
            int pos = matchIndices.get(i);
            int color = (i == currentMatchIndex)
                    ? Color.parseColor("#86EFAC")
                    : Color.parseColor("#FEF08A");
            editable.setSpan(
                    new BackgroundColorSpan(color),
                    pos,
                    Math.min(editable.length(), pos + activeSearchTerm.length()),
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            );
        }

        int startPos = matchIndices.get(currentMatchIndex);
        tvSearchCount.setText((currentMatchIndex + 1) + "/" + matchIndices.size());

        Layout layout = etCode.getLayout();
        if (layout != null && scrollEditorBody != null) {
            int line = layout.getLineForOffset(startPos);
            int y = layout.getLineTop(line) + etCode.getPaddingTop() - (scrollEditorBody.getHeight() / 3);
            scrollEditorBody.smoothScrollTo(0, Math.max(0, y));
        }
    }

    private void showEditorMoreMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add("Find & Replace");
        popup.getMenu().add("Duplicate line");
        popup.getMenu().add("Toggle comment (//)");
        popup.getMenu().add("Select all");
        popup.getMenu().add("Copy");
        popup.getMenu().add("Paste");
        popup.getMenu().add("Zoom in (+)");
        popup.getMenu().add("Zoom out (-)");
        popup.getMenu().add((showIndentGuides ? "✓ " : "") + "Indent guide lines");
        popup.getMenu().add((autoSymbolPair ? "✓ " : "") + "Auto pair symbols");
        popup.getMenu().add((autoIndent ? "✓ " : "") + "Auto indent");
        popup.getMenu().add(darkTheme ? "Light mode" : "Dark mode");
        popup.getMenu().add("File info");

        popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                String title = item.getTitle().toString();
                SharedPreferences prefs = getSharedPreferences("CodeEditorPrefs", MODE_PRIVATE);
                if (title.equals("Find & Replace")) {
                    openSearchBar();
                } else if (title.equals("Duplicate line")) {
                    duplicateCurrentLine();
                } else if (title.contains("comment")) {
                    toggleLineComment();
                } else if (title.equals("Select all")) {
                    etCode.requestFocus();
                    etCode.selectAll();
                } else if (title.equals("Copy")) {
                    copySelectionOrAll();
                } else if (title.equals("Paste")) {
                    pasteFromClipboard();
                } else if (title.equals("Zoom in (+)")) {
                    currentTextSizeSp = Math.min(26f, currentTextSizeSp + 2f);
                    pendingZoomSp = currentTextSizeSp;
                    applyFontSize(currentTextSizeSp);
                } else if (title.equals("Zoom out (-)")) {
                    currentTextSizeSp = Math.max(10f, currentTextSizeSp - 2f);
                    pendingZoomSp = currentTextSizeSp;
                    applyFontSize(currentTextSizeSp);
                } else if (title.contains("Indent guide")) {
                    showIndentGuides = !showIndentGuides;
                    prefs.edit().putBoolean("indent_guides", showIndentGuides).apply();
                    etCode.invalidate();
                    Toast.makeText(CodeEditorActivity.this, showIndentGuides ? "Indent lines ON" : "Indent lines OFF", Toast.LENGTH_SHORT).show();
                } else if (title.contains("Auto pair")) {
                    autoSymbolPair = !autoSymbolPair;
                    prefs.edit().putBoolean("auto_pair", autoSymbolPair).apply();
                    Toast.makeText(CodeEditorActivity.this, autoSymbolPair ? "Auto pair ON" : "Auto pair OFF", Toast.LENGTH_SHORT).show();
                } else if (title.contains("Auto indent")) {
                    autoIndent = !autoIndent;
                    prefs.edit().putBoolean("auto_indent", autoIndent).apply();
                    Toast.makeText(CodeEditorActivity.this, autoIndent ? "Auto indent ON" : "Auto indent OFF", Toast.LENGTH_SHORT).show();
                } else if (title.contains("mode")) {
                    darkTheme = !darkTheme;
                    prefs.edit().putBoolean("dark_theme", darkTheme).apply();
                    applyEditorTheme();
                    applySyntaxHighlighting();
                } else if (title.equals("File info")) {
                    showFileStatsDialog();
                }
                return true;
            }
        });
        popup.show();
    }

    private void applyEditorTheme() {
        int barColor = darkTheme ? Color.parseColor("#131929") : Color.WHITE;
        int primaryText = darkTheme ? Color.WHITE : Color.parseColor("#1F1F1F");

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window window = getWindow();
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(barColor);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                window.getDecorView().setSystemUiVisibility(darkTheme ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            }
        }

        if (rootCodeEditor != null) rootCodeEditor.setBackgroundColor(darkTheme ? Color.parseColor("#0F172A") : Color.WHITE);
        if (topEditorBar != null) topEditorBar.setBackgroundColor(barColor);
        if (tvFileName != null) tvFileName.setTextColor(primaryText);

        if (darkTheme) {
            etCode.setBackgroundColor(Color.parseColor("#0F172A"));
            etCode.setTextColor(Color.parseColor("#E2E8F0"));
            tvLineNumbers.setBackgroundColor(Color.parseColor("#1E293B"));
            tvLineNumbers.setTextColor(Color.parseColor("#94A3B8"));
            if (layoutSymbolBar != null) layoutSymbolBar.setBackgroundColor(Color.parseColor("#1E293B"));
            if (layoutSearchBar != null) layoutSearchBar.setBackgroundColor(Color.parseColor("#131929"));
        } else {
            etCode.setBackgroundColor(Color.WHITE);
            etCode.setTextColor(Color.parseColor("#1F1F1F"));
            tvLineNumbers.setBackgroundColor(Color.parseColor("#F3F4F6"));
            tvLineNumbers.setTextColor(Color.parseColor("#9CA3AF"));
            if (layoutSymbolBar != null) layoutSymbolBar.setBackgroundColor(Color.parseColor("#F8FAFC"));
            if (layoutSearchBar != null) layoutSearchBar.setBackgroundColor(Color.parseColor("#F8FAFC"));
        }
        buildQuickSymbolBar();
        if (etCode != null) etCode.invalidate();
    }

    private void copySelectionOrAll() {
        int start = etCode.getSelectionStart();
        int end = etCode.getSelectionEnd();
        String full = etCode.getText().toString();
        String textToCopy = (start != end && start >= 0 && end <= full.length())
                ? full.substring(Math.min(start, end), Math.max(start, end))
                : full;

        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("code", textToCopy));
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
        }
    }

    private void pasteFromClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
            CharSequence pasteData = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            if (pasteData != null) {
                insertTextAtCursor(pasteData.toString());
                Toast.makeText(this, "Pasted", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void showFileStatsDialog() {
        String text = etCode.getText().toString();
        int lines = text.isEmpty() ? 0 : text.split("\n", -1).length;
        int chars = text.length();

        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(darkTheme ? Color.parseColor("#1E293B") : Color.WHITE);
        card.setRadius(28f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 32, 40, 32);
        box.setMinimumWidth(720);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(targetFile.getName());
        tvTitle.setTextSize(17);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(darkTheme ? Color.WHITE : Color.parseColor("#1F1F1F"));
        box.addView(tvTitle);

        TextView tvStats = new TextView(this);
        tvStats.setText("\nLines: " + lines + "\nCharacters: " + chars + "\nPath: " + targetFile.getAbsolutePath());
        tvStats.setTextSize(13);
        tvStats.setTextColor(darkTheme ? Color.parseColor("#CBD5E1") : Color.parseColor("#475569"));
        box.addView(tvStats);

        card.addView(box);
        dlg.setContentView(card);
        dlg.show();
    }

    private boolean saveFileContent() {
        String latest = etCode.getText().toString();
        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(targetFile), StandardCharsets.UTF_8)) {
            writer.write(latest);
            writer.flush();
            savedSnapshot = latest;
            hasUnsavedChanges = false;
            updateStatusBar();
            MediaScannerConnection.scanFile(CodeEditorActivity.this, new String[]{targetFile.getAbsolutePath()}, null, null);
            Toast.makeText(CodeEditorActivity.this, "Saved successfully!", Toast.LENGTH_SHORT).show();
            return true;
        } catch (Exception e) {
            Toast.makeText(CodeEditorActivity.this, "Failed to save file", Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacksAndMessages(null);
    }
}
