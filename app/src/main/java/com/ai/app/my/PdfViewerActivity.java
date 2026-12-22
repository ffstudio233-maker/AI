package com.ai.app.my;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.io.File;
import java.util.Locale;

public class PdfViewerActivity extends AppCompatActivity {

    public static final String EXTRA_FILE_PATH = "extra_file_path";

    private File pdfFile;
    private ParcelFileDescriptor pfd;
    private PdfRenderer pdfRenderer;
    private int totalPages = 0;
    private int currentPageIndex = 0;
    private boolean isNightReading = false;

    private ImageView ivPdfPageView, ivPdfNightMode;
    private TextView tvPdfTitle, tvPdfPageBadge, tvPdfJumpPage, tvPdfZoomBadge;
    private View pdfPageContainer;

    private float zoomScale = 1.0f;
    private float transX = 0f;
    private float transY = 0f;
    private int lastPointerCount = 0;
    private ScaleGestureDetector scaleDetector;
    private Handler handler = new Handler(Looper.getMainLooper());

    private Runnable hideBadgeRunnable = new Runnable() {
        @Override
        public void run() {
            if (tvPdfZoomBadge != null) tvPdfZoomBadge.setVisibility(View.GONE);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window w = getWindow();
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(Color.parseColor("#090D1A"));
        }

        setContentView(R.layout.pdf_viewer);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        String path = getIntent().getStringExtra(EXTRA_FILE_PATH);
        if (path == null || !new File(path).exists()) {
            Toast.makeText(this, "PDF file not found", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        pdfFile = new File(path);
        initViews();
        setupActions();
        setupZoomAndPan();
        openPdfRenderer();
    }

    private void initViews() {
        ivPdfPageView = findViewById(R.id.ivPdfPageView);
        ivPdfNightMode = findViewById(R.id.ivPdfNightMode);
        tvPdfTitle = findViewById(R.id.tvPdfTitle);
        tvPdfPageBadge = findViewById(R.id.tvPdfPageBadge);
        tvPdfJumpPage = findViewById(R.id.tvPdfJumpPage);
        tvPdfZoomBadge = findViewById(R.id.tvPdfZoomBadge);
        pdfPageContainer = findViewById(R.id.pdfPageContainer);

        tvPdfTitle.setText(pdfFile.getName());
        tvPdfTitle.setSelected(true);
    }

    private void setupActions() {
        findViewById(R.id.ivPdfBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        findViewById(R.id.ivPdfShare).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Uri u = FileProvider.getUriForFile(PdfViewerActivity.this, getPackageName() + ".fileprovider", pdfFile);
                    Intent intent = new Intent(Intent.ACTION_SEND);
                    intent.setType("application/pdf");
                    intent.putExtra(Intent.EXTRA_STREAM, u);
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(intent, "Share PDF"));
                } catch (Exception e) {
                    Toast.makeText(PdfViewerActivity.this, "Unable to share PDF", Toast.LENGTH_SHORT).show();
                }
            }
        });

        ivPdfNightMode.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                isNightReading = !isNightReading;
                if (isNightReading) {
                    float[] invertMatrix = {
                            -1f, 0f, 0f, 0f, 255f,
                            0f, -1f, 0f, 0f, 255f,
                            0f, 0f, -1f, 0f, 255f,
                            0f, 0f, 0f, 1f, 0f
                    };
                    ivPdfPageView.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(invertMatrix)));
                    ivPdfNightMode.setColorFilter(Color.parseColor("#38BDF8"), PorterDuff.Mode.SRC_IN);
                    showBadge("Night Reading Mode ON");
                } else {
                    ivPdfPageView.clearColorFilter();
                    ivPdfNightMode.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
                    showBadge("Day Reading Mode ON");
                }
            }
        });

        findViewById(R.id.btnPdfPrev).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentPageIndex > 0) {
                    currentPageIndex--;
                    resetZoom();
                    renderPageAt(currentPageIndex);
                }
            }
        });

        findViewById(R.id.btnPdfNext).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentPageIndex < totalPages - 1) {
                    currentPageIndex++;
                    resetZoom();
                    renderPageAt(currentPageIndex);
                }
            }
        });

        tvPdfJumpPage.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showJumpToPageDialog();
            }
        });
    }

    private void showJumpToPageDialog() {
        if (totalPages <= 0) return;

        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.parseColor("#0F1528"));
        card.setRadius(40f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 38, 48, 38);
        box.setMinimumWidth(760);

        TextView tv = new TextView(this);
        tv.setText("Jump to Page (1 - " + totalPages + ")");
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(16);
        tv.setTypeface(null, Typeface.BOLD);
        box.addView(tv);

        final EditText etPage = new EditText(this);
        etPage.setHint("Enter page number");
        etPage.setHintTextColor(Color.parseColor("#64748B"));
        etPage.setTextColor(Color.WHITE);
        etPage.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        etPage.setPadding(24, 20, 24, 20);
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        etLp.setMargins(0, 20, 0, 24);
        etPage.setLayoutParams(etLp);
        box.addView(etPage);

        MaterialButton btnGo = new MaterialButton(this);
        btnGo.setText("Go to Page");
        btnGo.setBackgroundColor(Color.parseColor("#38BDF8"));
        btnGo.setTextColor(Color.parseColor("#020617"));
        btnGo.setCornerRadius(28);
        btnGo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String txt = etPage.getText().toString().trim();
                if (!txt.isEmpty()) {
                    int p = Integer.parseInt(txt) - 1;
                    if (p >= 0 && p < totalPages) {
                        currentPageIndex = p;
                        resetZoom();
                        renderPageAt(currentPageIndex);
                        dlg.dismiss();
                        return;
                    }
                }
                Toast.makeText(PdfViewerActivity.this, "Invalid page number", Toast.LENGTH_SHORT).show();
            }
        });
        box.addView(btnGo);

        card.addView(box);
        dlg.setContentView(card);
        dlg.show();
    }

    private void setupZoomAndPan() {
        scaleDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float raw = zoomScale * detector.getScaleFactor();
                if (raw <= 1.05f) {
                    resetZoom();
                    showBadge("Zoom: 1.0x");
                } else {
                    zoomScale = Math.min(raw, 4.0f);
                    ivPdfPageView.setScaleX(zoomScale);
                    ivPdfPageView.setScaleY(zoomScale);
                    showBadge(String.format(Locale.US, "Zoom: %.1fx", zoomScale));
                }
                return true;
            }
        });

        pdfPageContainer.setOnTouchListener(new View.OnTouchListener() {
            float lastX, lastY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                scaleDetector.onTouchEvent(event);
                int pCount = event.getPointerCount();
                float sumX = 0f, sumY = 0f;
                for (int i = 0; i < pCount; i++) {
                    sumX += event.getX(i);
                    sumY += event.getY(i);
                }
                float fx = pCount > 0 ? sumX / pCount : 0f;
                float fy = pCount > 0 ? sumY / pCount : 0f;

                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN || pCount != lastPointerCount) {
                    lastX = fx;
                    lastY = fy;
                    lastPointerCount = pCount;
                    return true;
                }

                if (action == MotionEvent.ACTION_MOVE && zoomScale > 1.05f && !scaleDetector.isInProgress()) {
                    transX += (fx - lastX);
                    transY += (fy - lastY);
                    float maxX = (pdfPageContainer.getWidth() * zoomScale) / 2f;
                    float maxY = (pdfPageContainer.getHeight() * zoomScale) / 2f;
                    transX = Math.max(-maxX, Math.min(maxX, transX));
                    transY = Math.max(-maxY, Math.min(maxY, transY));
                    ivPdfPageView.setTranslationX(transX);
                    ivPdfPageView.setTranslationY(transY);
                    lastX = fx;
                    lastY = fy;
                    return true;
                }

                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    lastPointerCount = 0;
                    return true;
                }
                return false;
            }
        });
    }

    private void resetZoom() {
        zoomScale = 1.0f;
        transX = 0f;
        transY = 0f;
        ivPdfPageView.setScaleX(1.0f);
        ivPdfPageView.setScaleY(1.0f);
        ivPdfPageView.setTranslationX(0f);
        ivPdfPageView.setTranslationY(0f);
    }

    private void openPdfRenderer() {
        try {
            pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
            pdfRenderer = new PdfRenderer(pfd);
            totalPages = pdfRenderer.getPageCount();
            renderPageAt(0);
        } catch (Exception e) {
            Toast.makeText(this, "Unable to open PDF document", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void renderPageAt(int index) {
        if (pdfRenderer == null || index < 0 || index >= totalPages) return;
        try {
            PdfRenderer.Page page = pdfRenderer.openPage(index);
            int targetW = page.getWidth() * 2;
            int targetH = page.getHeight() * 2;
            Bitmap bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(Color.WHITE);
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            page.close();

            ivPdfPageView.setImageBitmap(bitmap);
            tvPdfPageBadge.setText("Page " + (index + 1) + " of " + totalPages);
            tvPdfJumpPage.setText((index + 1) + " / " + totalPages);
        } catch (Exception e) {
            Toast.makeText(this, "Error rendering page", Toast.LENGTH_SHORT).show();
        }
    }

    private void showBadge(String msg) {
        tvPdfZoomBadge.setText(msg);
        tvPdfZoomBadge.setVisibility(View.VISIBLE);
        tvPdfZoomBadge.removeCallbacks(hideBadgeRunnable);
        tvPdfZoomBadge.postDelayed(hideBadgeRunnable, 900);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        try {
            if (pdfRenderer != null) pdfRenderer.close();
            if (pfd != null) pfd.close();
        } catch (Exception ignored) {}
    }
}
