package com.ai.app.my;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;

public class HtmlViewerActivity extends AppCompatActivity {

    public static final String EXTRA_FILE_PATH = "extra_file_path";

    private static final int COLOR_TOP_BAR = Color.parseColor("#131929");
    private static final int COLOR_ACCENT = Color.parseColor("#38BDF8");

    private String filePath;
    private File targetFile;
    private WebView webView;
    private ProgressBar progressBar;
    private TextView tvFileName, tvSubtitle;
    private ImageView ivRightEditIcon;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        applyMatchingStatusBar();
        setContentView(R.layout.html_viewer);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        filePath = getIntent().getStringExtra(EXTRA_FILE_PATH);
        if (filePath == null || !new File(filePath).exists()) {
            Toast.makeText(this, "HTML file not found", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        targetFile = new File(filePath);
        tvFileName = findViewById(R.id.tvHtmlFileName);
        if (tvFileName != null) {
            tvFileName.setText(targetFile.getName());
        }

        enhanceHeaderAndProgress();
        setupListeners();
        setupWebView();
    }

    private void applyMatchingStatusBar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window window = getWindow();
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(COLOR_TOP_BAR);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                window.getDecorView().setSystemUiVisibility(0);
            }
        }
    }

    private void enhanceHeaderAndProgress() {
        View btnOpenCode = findViewById(R.id.btnOpenCodeEditor);
        if (btnOpenCode != null) {
            btnOpenCode.setVisibility(View.GONE);
        }

        if (tvFileName != null && tvFileName.getParent() instanceof LinearLayout) {
            LinearLayout headerBar = (LinearLayout) tvFileName.getParent();
            headerBar.setBackgroundColor(COLOR_TOP_BAR);
            tvFileName.setTextColor(Color.WHITE);

            if (tvSubtitle == null) {
                tvSubtitle = new TextView(this);
                tvSubtitle.setTextSize(11);
                tvSubtitle.setTextColor(Color.parseColor("#94A3B8"));
                tvSubtitle.setSingleLine(true);
                tvSubtitle.setText("HTML Viewer");
                headerBar.addView(tvSubtitle);
            }

            if (ivRightEditIcon == null) {
                ivRightEditIcon = new ImageView(this);
                LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(40), dp(40));
                iconLp.setMargins(dp(8), 0, dp(4), 0);
                ivRightEditIcon.setLayoutParams(iconLp);
                ivRightEditIcon.setPadding(dp(8), dp(8), dp(8), dp(8));
                ivRightEditIcon.setImageResource(R.drawable.ic_edit_code);
                ivRightEditIcon.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
                ivRightEditIcon.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openInCodeEditor();
                    }
                });
                headerBar.addView(ivRightEditIcon);
            }
        }

        ViewGroup contentParent = (ViewGroup) findViewById(android.R.id.content);
        if (contentParent != null && contentParent.getChildCount() > 0) {
            View rootChild = contentParent.getChildAt(0);
            if (rootChild instanceof RelativeLayout && progressBar == null) {
                RelativeLayout rel = (RelativeLayout) rootChild;
                progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
                progressBar.setId(8001);
                RelativeLayout.LayoutParams pbLp = new RelativeLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(3));
                pbLp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
                progressBar.setLayoutParams(pbLp);
                progressBar.setMax(100);
                progressBar.setProgress(0);
                progressBar.getProgressDrawable().setColorFilter(COLOR_ACCENT, PorterDuff.Mode.SRC_IN);
                rel.addView(progressBar);
            }
        }
    }

    private void setupListeners() {
        View backBtn = findViewById(R.id.ivHtmlBack);
        if (backBtn != null) {
            backBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { finish(); }
            });
        }
    }

    private void openInCodeEditor() {
        Intent intent = new Intent(HtmlViewerActivity.this, CodeEditorActivity.class);
        intent.putExtra(CodeEditorActivity.EXTRA_FILE_PATH, filePath);
        startActivity(intent);
    }

    private void setupWebView() {
        webView = findViewById(R.id.htmlWebView);
        if (webView == null) return;

        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (progressBar != null) progressBar.setVisibility(View.GONE);
                String pageTitle = view.getTitle();
                if (tvSubtitle != null && pageTitle != null && !pageTitle.trim().isEmpty()
                        && !pageTitle.equals(targetFile.getName())) {
                    tvSubtitle.setText(pageTitle.trim());
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                super.onProgressChanged(view, newProgress);
                if (progressBar != null) {
                    progressBar.setVisibility(newProgress < 100 ? View.VISIBLE : View.GONE);
                    progressBar.setProgress(newProgress);
                }
            }
        });

        webView.loadUrl(Uri.fromFile(targetFile).toString());
    }

    private int dp(int val) {
        return Math.round(val * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyMatchingStatusBar();
        if (webView != null && filePath != null) {
            webView.reload();
        }
    }
}
