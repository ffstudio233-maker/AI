package com.ai.app.my;

import com.google.android.material.button.MaterialButton;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.card.MaterialCardView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class ImagesActivity extends AppCompatActivity implements NexFileCommandBus.DirectUiController {

    public static final String EXTRA_IMAGE_URI = "extra_image_uri";
    public static final String EXTRA_IMAGE_PATH = "extra_image_path";
    public static final String EXTRA_IMAGE_NAME = "extra_image_name";
    public static final String EXTRA_IMAGE_SIZE = "extra_image_size";
    public static final String EXTRA_IMAGE_DATE = "extra_image_date";
    public static final String EXTRA_IMAGE_PATHS = "extra_image_paths";
    public static final String EXTRA_IMAGE_URIS = "extra_image_uris";
    public static final String EXTRA_START_INDEX = "extra_start_index";

    private static final int COLOR_PRIMARY_ACCENT = Color.parseColor("#0D9488");
    private static final int COLOR_SECONDARY_ACCENT = Color.parseColor("#6366F1");
    private static final int COLOR_DANGER_ACCENT = Color.parseColor("#E11D48");

    private static final int REQ_DELETE_IMAGES = 401;
    private static final int REQ_RENAME_IMAGE = 402;
    private static final int REQ_VIEW_IMAGES = 403;

    private LinearLayout layoutImagesNormalBar, layoutImagesSearchBar, layoutImagesSelectionBar, layoutDynamicFolderTabs;
    private TextView tvImagesSelectedCount, tvImagesSelectedSize, tvBottomBanner;
    private EditText etImagesSearch;
    private ImageView ivImagesViewToggle, ivClearImagesSearch;
    private RecyclerView recyclerImages;
    private MaterialCardView cardBottomBanner;

    private List<ImageModel> allImages = new ArrayList<ImageModel>();
    private List<ImageModel> filteredImagesOnly = new ArrayList<ImageModel>();
    private List<GalleryRow> galleryRows = new ArrayList<GalleryRow>();
    private Set<ImageModel> selectedImages = new HashSet<ImageModel>();
    private Set<String> starredPaths = new HashSet<String>();

    private boolean isSelectionMode = false;
    private boolean isGridView = false;
    private String selectedFolder = "All";
    private String searchQuery = "";
    private int sortMode = 0;

    private GridLayoutManager gridLayoutManager;
    private GalleryAdapter adapter;

    private LruCache<Long, Bitmap> thumbCache = new LruCache<Long, Bitmap>(150);
    private ExecutorService thumbExecutor = Executors.newFixedThreadPool(4);
    private Handler mainHandler = new Handler(Looper.getMainLooper());

    private ImageModel pendingRenameImage;
    private String pendingNewName;

    private final Runnable hideBannerRunnable = new Runnable() {
        @Override
        public void run() {
            if (cardBottomBanner != null) cardBottomBanner.setVisibility(View.GONE);
        }
    };

    static class WaveProgressView extends View {
        private int progressPercent = 0;
        private int activeColor = COLOR_PRIMARY_ACCENT;
        private int trackColor = Color.parseColor("#CBD5E1");
        private float phase = 0f;
        private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path wavePath = new Path();
        private final Handler animHandler = new Handler(Looper.getMainLooper());

        private final Runnable animRunnable = new Runnable() {
            @Override
            public void run() {
                phase += 0.25f;
                invalidate();
                animHandler.postDelayed(this, 45);
            }
        };

        WaveProgressView(Context context) {
            super(context);
            setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 64));
            wavePaint.setStyle(Paint.Style.STROKE);
            wavePaint.setStrokeWidth(7f);
            wavePaint.setStrokeCap(Paint.Cap.ROUND);

            trackPaint.setStyle(Paint.Style.STROKE);
            trackPaint.setStrokeWidth(5f);
            trackPaint.setStrokeCap(Paint.Cap.ROUND);

            dotPaint.setStyle(Paint.Style.FILL);
        }

        void setProgressPercent(int pct) {
            this.progressPercent = Math.max(0, Math.min(100, pct));
            invalidate();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            animHandler.removeCallbacks(animRunnable);
            animHandler.post(animRunnable);
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            animHandler.removeCallbacks(animRunnable);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float centerY = h / 2f;
            float activeEndX = (w - 16f) * (progressPercent / 100f);

            trackPaint.setColor(trackColor);
            if (activeEndX < w - 12f) {
                canvas.drawLine(Math.max(8f, activeEndX + 8f), centerY, w - 12f, centerY, trackPaint);
            }

            dotPaint.setColor(activeColor);
            canvas.drawCircle(w - 8f, centerY, 5f, dotPaint);

            wavePaint.setColor(activeColor);
            wavePath.reset();
            float amp = 6.5f;
            float freq = 0.085f;
            boolean started = false;
            for (float x = 8f; x <= Math.max(8f, activeEndX); x += 4f) {
                float y = centerY + (float) Math.sin((x * freq) + phase) * amp;
                if (!started) {
                    wavePath.moveTo(x, y);
                    started = true;
                } else {
                    wavePath.lineTo(x, y);
                }
            }
            if (started) {
                canvas.drawPath(wavePath, wavePaint);
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveActivity(this);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window window = getWindow();
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(Color.WHITE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            }
        }

        setContentView(R.layout.images);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        loadStarredSet();
        initViews();
        attachBottomBanner();
        setupListeners();
        loadAllImages();
    }

    private void loadStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        starredPaths = new HashSet<String>(prefs.getStringSet("starred_list", new HashSet<String>()));
    }

    private void saveStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        prefs.edit().putStringSet("starred_list", starredPaths).apply();
    }

    private void initViews() {
        layoutImagesNormalBar = findViewById(R.id.layoutImagesNormalBar);
        layoutImagesSearchBar = findViewById(R.id.layoutImagesSearchBar);
        layoutImagesSelectionBar = findViewById(R.id.layoutImagesSelectionBar);
        layoutDynamicFolderTabs = findViewById(R.id.layoutDynamicFolderTabs);

        tvImagesSelectedCount = findViewById(R.id.tvImagesSelectedCount);
        tvImagesSelectedSize = findViewById(R.id.tvImagesSelectedSize);
        etImagesSearch = findViewById(R.id.etImagesSearch);
        ivImagesViewToggle = findViewById(R.id.ivImagesViewToggle);
        ivClearImagesSearch = findViewById(R.id.ivClearImagesSearch);

        if (ivImagesViewToggle != null) {
            ivImagesViewToggle.setImageResource(isGridView ? R.drawable.ic_list_view : R.drawable.ic_grid_view);
        }

        recyclerImages = findViewById(R.id.recyclerImages);
        gridLayoutManager = new GridLayoutManager(this, 3);
        gridLayoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                if (!isGridView) return 3;
                return galleryRows.get(position).isHeader ? 3 : 1;
            }
        });
        recyclerImages.setLayoutManager(gridLayoutManager);
        adapter = new GalleryAdapter();
        recyclerImages.setAdapter(adapter);
    }

    private void attachBottomBanner() {
        ViewGroup contentParent = (ViewGroup) findViewById(android.R.id.content);
        if (contentParent == null || contentParent.getChildCount() == 0) return;
        View rootChild = contentParent.getChildAt(0);
        if (!(rootChild instanceof RelativeLayout)) return;
        RelativeLayout relRoot = (RelativeLayout) rootChild;

        cardBottomBanner = new MaterialCardView(this);
        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        lp.setMargins(36, 0, 36, 44);
        cardBottomBanner.setLayoutParams(lp);
        cardBottomBanner.setRadius(24f);
        cardBottomBanner.setCardElevation(8f);
        cardBottomBanner.setCardBackgroundColor(Color.parseColor("#2B2F3A"));
        cardBottomBanner.setVisibility(View.GONE);

        tvBottomBanner = new TextView(this);
        tvBottomBanner.setTextColor(Color.WHITE);
        tvBottomBanner.setTextSize(13);
        tvBottomBanner.setTypeface(null, Typeface.BOLD);
        tvBottomBanner.setPadding(36, 22, 36, 22);
        cardBottomBanner.addView(tvBottomBanner);

        relRoot.addView(cardBottomBanner);
    }

    private void showBottomBanner(String text) {
        if (cardBottomBanner == null || tvBottomBanner == null) {
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
            return;
        }
        tvBottomBanner.setText(text);
        cardBottomBanner.setVisibility(View.VISIBLE);
        cardBottomBanner.removeCallbacks(hideBannerRunnable);
        cardBottomBanner.postDelayed(hideBannerRunnable, 2800);
    }

    private void triggerInputErrorShake(final EditText editText, final TextView labelView, final int defaultBorderColor) {
        if (editText == null) return;

        GradientDrawable errBg = new GradientDrawable();
        errBg.setColor(Color.parseColor("#FFF1F2"));
        errBg.setCornerRadius(20f);
        errBg.setStroke(4, COLOR_DANGER_ACCENT);
        editText.setBackground(errBg);

        if (labelView != null) {
            labelView.setTextColor(COLOR_DANGER_ACCENT);
        }

        ObjectAnimator animator = ObjectAnimator.ofFloat(
                editText, "translationX", 0f, -18f, 18f, -14f, 14f, -8f, 8f, 0f
        );
        animator.setDuration(380);
        animator.start();

        editText.postDelayed(new Runnable() {
            @Override
            public void run() {
                GradientDrawable normalBg = new GradientDrawable();
                normalBg.setColor(Color.WHITE);
                normalBg.setCornerRadius(20f);
                normalBg.setStroke(3, defaultBorderColor);
                editText.setBackground(normalBg);
                if (labelView != null) {
                    labelView.setTextColor(defaultBorderColor);
                }
            }
        }, 1200);
    }

    private Dialog createModernDialog() {
        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        return dlg;
    }

    private LinearLayout createModernDialogBox(Dialog dlg, String title) {
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.WHITE);
        card.setRadius(52f);
        card.setCardElevation(14f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(52, 44, 52, 40);
        box.setMinimumWidth(840);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(19);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.parseColor("#1F1F1F"));
        box.addView(tvTitle);

        card.addView(box);
        dlg.setContentView(card);
        return box;
    }

    private void setupListeners() {
        findViewById(R.id.ivImagesBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        findViewById(R.id.ivImagesSearch).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                layoutImagesNormalBar.setVisibility(View.GONE);
                layoutImagesSearchBar.setVisibility(View.VISIBLE);
                etImagesSearch.requestFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(etImagesSearch, InputMethodManager.SHOW_IMPLICIT);
            }
        });

        findViewById(R.id.ivCloseImagesSearch).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeSearchBar();
            }
        });

        ivClearImagesSearch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeSearchBar();
            }
        });

        etImagesSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s.toString().toLowerCase(Locale.US).trim();
                rebuildGalleryList();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        ivImagesViewToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                isGridView = !isGridView;
                ivImagesViewToggle.setImageResource(isGridView ? R.drawable.ic_list_view : R.drawable.ic_grid_view);
                adapter.notifyDataSetChanged();
            }
        });

        findViewById(R.id.ivImagesNormalMore).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PopupMenu popup = new PopupMenu(ImagesActivity.this, v);
                popup.getMenu().add("Select all");
                popup.getMenu().add("Sort by");

                popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem item) {
                        String title = item.getTitle().toString();
                        if (title.equals("Select all")) {
                            selectedImages.clear();
                            selectedImages.addAll(filteredImagesOnly);
                            updateSelectionToolbar();
                        } else if (title.equals("Sort by")) {
                            showSortByBottomSheet();
                        }
                        return true;
                    }
                });
                popup.show();
            }
        });

        findViewById(R.id.ivCloseImagesSelection).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { exitSelectionMode(); }
        });

        findViewById(R.id.ivImgSelShare).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { shareSelectedImages(); }
        });

        findViewById(R.id.ivImgSelDelete).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmAndDeleteSelected(); }
        });

        findViewById(R.id.ivImgSelMore).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PopupMenu popup = new PopupMenu(ImagesActivity.this, v);
                final boolean allSelected = !filteredImagesOnly.isEmpty() && selectedImages.size() == filteredImagesOnly.size();
                popup.getMenu().add(allSelected ? "Deselect all" : "Select all");
                popup.getMenu().add("Add to Starred");
                popup.getMenu().add("Move to Safe folder");
                if (selectedImages.size() == 1) {
                    popup.getMenu().add("File info");
                    popup.getMenu().add("Rename");
                }

                popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem item) {
                        String title = item.getTitle().toString();
                        if (title.equals("Select all")) {
                            selectedImages.clear();
                            selectedImages.addAll(filteredImagesOnly);
                            updateSelectionToolbar();
                        } else if (title.equals("Deselect all")) {
                            exitSelectionMode();
                        } else if (title.equals("Add to Starred")) {
                            toggleStarSelectedImages();
                        } else if (title.equals("Move to Safe folder")) {
                            moveImagesToSafeFolder(new ArrayList<ImageModel>(selectedImages));
                        } else if (title.equals("File info") && selectedImages.size() == 1) {
                            showImageFileInfoBottomSheet(selectedImages.iterator().next());
                        } else if (title.equals("Rename") && selectedImages.size() == 1) {
                            showRenameDialog(selectedImages.iterator().next());
                        }
                        return true;
                    }
                });
                popup.show();
            }
        });
    }

    private void closeSearchBar() {
        searchQuery = "";
        etImagesSearch.setText("");
        layoutImagesSearchBar.setVisibility(View.GONE);
        layoutImagesNormalBar.setVisibility(View.VISIBLE);
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(etImagesSearch.getWindowToken(), 0);
        rebuildGalleryList();
    }

    private void loadAllImages() {
        Executors.newSingleThreadExecutor().execute(new Runnable() {
            @Override
            public void run() {
                List<ImageModel> tempImages = new ArrayList<ImageModel>();
                final Set<String> folderNames = new LinkedHashSet<String>();
                folderNames.add("All");

                Uri uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                String[] projection = {
                        MediaStore.Images.Media._ID,
                        MediaStore.Images.Media.DISPLAY_NAME,
                        MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                        MediaStore.Images.Media.SIZE,
                        MediaStore.Images.Media.DATA,
                        MediaStore.Images.Media.DATE_MODIFIED
                };
                String sortOrder = MediaStore.Images.Media.DATE_MODIFIED + " DESC";

                try (Cursor cursor = getContentResolver().query(uri, projection, null, null, sortOrder)) {
                    if (cursor != null) {
                        int idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID);
                        int nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME);
                        int bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME);
                        int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE);
                        int dataCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATA);
                        int dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED);

                        while (cursor.moveToNext()) {
                            long id = cursor.getLong(idCol);
                            String name = cursor.getString(nameCol);
                            String bucket = cursor.getString(bucketCol);
                            long size = cursor.getLong(sizeCol);
                            String path = cursor.getString(dataCol);
                            long dateSec = cursor.getLong(dateCol);

                            if (bucket != null && !bucket.trim().isEmpty()) {
                                folderNames.add(bucket);
                            }

                            Uri contentUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                            tempImages.add(new ImageModel(
                                    id,
                                    name,
                                    bucket != null ? bucket : "Other",
                                    size,
                                    path,
                                    dateSec * 1000L,
                                    contentUri
                            ));
                        }
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }

                allImages = tempImages;

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        buildDynamicFolderTabs(new ArrayList<String>(folderNames));
                        rebuildGalleryList();
                    }
                });
            }
        });
    }

    private void buildDynamicFolderTabs(List<String> folders) {
        layoutDynamicFolderTabs.removeAllViews();
        for (final String folder : folders) {
            final TextView tab = new TextView(this);
            tab.setText(folder);
            tab.setTextSize(14);
            tab.setPadding(32, 16, 32, 16);
            tab.setGravity(Gravity.CENTER);

            boolean isSelected = folder.equals(selectedFolder);
            tab.setTextColor(isSelected ? COLOR_PRIMARY_ACCENT : Color.parseColor("#444746"));
            tab.setTypeface(null, isSelected ? Typeface.BOLD : Typeface.NORMAL);

            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedFolder = folder;
                    for (int i = 0; i < layoutDynamicFolderTabs.getChildCount(); i++) {
                        TextView child = (TextView) layoutDynamicFolderTabs.getChildAt(i);
                        boolean active = child.getText().toString().equals(selectedFolder);
                        child.setTextColor(active ? COLOR_PRIMARY_ACCENT : Color.parseColor("#444746"));
                        child.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
                    }
                    rebuildGalleryList();
                }
            });
            layoutDynamicFolderTabs.addView(tab);
        }
    }

    private void rebuildGalleryList() {
        filteredImagesOnly.clear();
        for (ImageModel img : allImages) {
            boolean matchesFolder = selectedFolder.equals("All") || selectedFolder.equalsIgnoreCase(img.folderName);
            boolean matchesSearch = searchQuery.isEmpty() || img.name.toLowerCase(Locale.US).contains(searchQuery);
            if (matchesFolder && matchesSearch) {
                filteredImagesOnly.add(img);
            }
        }

        Collections.sort(filteredImagesOnly, new Comparator<ImageModel>() {
            @Override
            public int compare(ImageModel o1, ImageModel o2) {
                switch (sortMode) {
                    case 1: return Long.compare(o1.dateModified, o2.dateModified);
                    case 2: return Long.compare(o2.size, o1.size);
                    case 3: return Long.compare(o1.size, o2.size);
                    case 4: return o1.name.compareToIgnoreCase(o2.name);
                    case 5: return o2.name.compareToIgnoreCase(o1.name);
                    default: return Long.compare(o2.dateModified, o1.dateModified);
                }
            }
        });

        galleryRows.clear();
        String lastDateLabel = "";
        for (ImageModel img : filteredImagesOnly) {
            if (sortMode == 0 || sortMode == 1) {
                String label = getDateGroupLabel(img.dateModified);
                if (!label.equals(lastDateLabel)) {
                    galleryRows.add(new GalleryRow(true, label, null));
                    lastDateLabel = label;
                }
            }
            galleryRows.add(new GalleryRow(false, getDateGroupLabel(img.dateModified), img));
        }

        adapter.notifyDataSetChanged();
    }

    private String getDateGroupLabel(long millis) {
        if (DateUtils.isToday(millis)) return "Today";
        if (DateUtils.isToday(millis + DateUtils.DAY_IN_MILLIS)) return "Yesterday";
        return DateFormat.format("EEE, MMM dd", new Date(millis)).toString();
    }

    private void showSortByBottomSheet() {
        final BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 36, 48, 48);
        root.setBackgroundColor(Color.WHITE);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Sort by");
        tvTitle.setTextSize(16);
        tvTitle.setTextColor(Color.parseColor("#5F6368"));
        tvTitle.setPadding(0, 0, 0, 24);
        root.addView(tvTitle);

        String[] options = {"Newest date first", "Oldest date first", "Largest first", "Smallest first", "Name A → Z", "Name Z → A"};
        RadioGroup radioGroup = new RadioGroup(this);

        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            RadioButton rb = new RadioButton(this);
            rb.setText(options[i]);
            rb.setTextSize(16);
            rb.setTextColor(Color.parseColor("#1F1F1F"));
            rb.setPadding(24, 24, 24, 24);
            rb.setChecked(sortMode == i);
            rb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    sortMode = idx;
                    rebuildGalleryList();
                    sheet.dismiss();
                }
            });
            radioGroup.addView(rb);
        }

        root.addView(radioGroup);
        sheet.setContentView(root);
        sheet.show();
    }

    private Bitmap decodeSampledFromImageModel(ImageModel img, int reqW, int reqH) {
        Bitmap bmp = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && img.uri != null) {
            try {
                bmp = getContentResolver().loadThumbnail(img.uri, new Size(reqW, reqH), null);
                if (bmp != null) return bmp;
            } catch (Exception ignored) {}
        }

        if (img.path != null && new File(img.path).exists()) {
            try {
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(img.path, bounds);

                BitmapFactory.Options opts = new BitmapFactory.Options();
                int sample = 1;
                while ((bounds.outWidth / sample) > reqW || (bounds.outHeight / sample) > reqH) {
                    sample *= 2;
                }
                opts.inSampleSize = Math.max(1, sample);
                opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                bmp = BitmapFactory.decodeFile(img.path, opts);
                if (bmp != null) return bmp;
            } catch (OutOfMemoryError oom) {
                thumbCache.evictAll();
            } catch (Exception ignored) {}
        }

        if (img.uri != null) {
            try {
                InputStream isBounds = getContentResolver().openInputStream(img.uri);
                if (isBounds != null) {
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    BitmapFactory.decodeStream(isBounds, null, bounds);
                    isBounds.close();

                    int sample = 1;
                    while ((bounds.outWidth / sample) > reqW || (bounds.outHeight / sample) > reqH) {
                        sample *= 2;
                    }

                    InputStream isDecode = getContentResolver().openInputStream(img.uri);
                    if (isDecode != null) {
                        BitmapFactory.Options opts = new BitmapFactory.Options();
                        opts.inSampleSize = Math.max(1, sample);
                        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                        bmp = BitmapFactory.decodeStream(isDecode, null, opts);
                        isDecode.close();
                    }
                }
            } catch (OutOfMemoryError oom) {
                thumbCache.evictAll();
            } catch (Exception ignored) {}
        }
        return bmp;
    }

    private void loadThumbnailSafe(final ImageModel img, final ImageView iv) {
        iv.setTag(img.id);
        Bitmap cached = thumbCache.get(img.id);
        if (cached != null && !cached.isRecycled()) {
            iv.setImageBitmap(cached);
            return;
        }
        iv.setImageBitmap(null);

        thumbExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bmp = decodeSampledFromImageModel(img, 360, 360);
                if (bmp != null) {
                    thumbCache.put(img.id, bmp);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            Object tag = iv.getTag();
                            if (tag != null && tag.equals(img.id) && !bmp.isRecycled()) {
                                iv.setImageBitmap(bmp);
                            }
                        }
                    });
                }
            }
        });
    }

    private void openImageViewerActivity(ImageModel clickedImg) {
        if (clickedImg == null) return;

        int startIndex = filteredImagesOnly.indexOf(clickedImg);
        if (startIndex < 0) startIndex = 0;

        List<ImageViewerActivity.ImageItem> viewerItems = new ArrayList<ImageViewerActivity.ImageItem>();
        ArrayList<String> pathList = new ArrayList<String>();
        ArrayList<String> uriList = new ArrayList<String>();

        for (ImageModel item : filteredImagesOnly) {
            viewerItems.add(new ImageViewerActivity.ImageItem(
                    item.name,
                    item.path,
                    item.uri,
                    item.size,
                    item.dateModified
            ));
            pathList.add(item.path != null ? item.path : "");
            uriList.add(item.uri != null ? item.uri.toString() : "");
        }

        ImageViewerActivity.activeImageList = viewerItems;
        ImageViewerActivity.currentImageIndex = startIndex;
        ImageViewerActivity.imageSourceName = selectedFolder;

        Intent intent = new Intent(ImagesActivity.this, ImageViewerActivity.class);
        intent.putExtra(EXTRA_IMAGE_URI, clickedImg.uri != null ? clickedImg.uri.toString() : "");
        intent.putExtra(EXTRA_IMAGE_PATH, clickedImg.path != null ? clickedImg.path : "");
        intent.putExtra(EXTRA_IMAGE_NAME, clickedImg.name != null ? clickedImg.name : "Image.jpg");
        intent.putExtra(EXTRA_IMAGE_SIZE, clickedImg.size);
        intent.putExtra(EXTRA_IMAGE_DATE, clickedImg.dateModified);
        intent.putStringArrayListExtra(EXTRA_IMAGE_PATHS, pathList);
        intent.putStringArrayListExtra(EXTRA_IMAGE_URIS, uriList);
        intent.putExtra(EXTRA_START_INDEX, startIndex);

        if (clickedImg.uri != null) {
            intent.setData(clickedImg.uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }

        startActivityForResult(intent, REQ_VIEW_IMAGES);
    }

    private void showImageFileInfoBottomSheet(final ImageModel img) {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 36, 48, 48);
        root.setBackgroundColor(Color.WHITE);

        TextView tvName = new TextView(this);
        tvName.setText(img.name);
        tvName.setTextSize(18);
        tvName.setTypeface(null, Typeface.BOLD);
        tvName.setTextColor(Color.parseColor("#1F1F1F"));
        root.addView(tvName);

        TextView tvSize = new TextView(this);
        tvSize.setText(formatSize(img.size) + " • " + DateFormat.format("MMM dd, yyyy", new Date(img.dateModified)));
        tvSize.setTextSize(13);
        tvSize.setTextColor(Color.parseColor("#5F6368"));
        tvSize.setPadding(0, 4, 0, 24);
        root.addView(tvSize);

        MaterialCardView previewCard = new MaterialCardView(this);
        previewCard.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 420));
        previewCard.setRadius(32f);
        previewCard.setCardElevation(0f);
        final ImageView ivPreview = new ImageView(this);
        ivPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        previewCard.addView(ivPreview);
        root.addView(previewCard);

        thumbExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap finalBmp = decodeSampledFromImageModel(img, 640, 420);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (finalBmp != null && !finalBmp.isRecycled()) {
                            ivPreview.setImageBitmap(finalBmp);
                        }
                    }
                });
            }
        });

        String ext = img.name.contains(".") ? img.name.substring(img.name.lastIndexOf(".") + 1).toUpperCase(Locale.US) : "IMAGE";
        String infoText = "\nLast modified:\n" + DateFormat.format("EEE, MMM dd, yyyy • hh:mm a", new Date(img.dateModified)) +
                "\n\nKind:\n" + ext +
                "\n\nLocation:\n" + (img.path != null ? img.path : "Internal storage");

        TextView tvDetails = new TextView(this);
        tvDetails.setText(infoText);
        tvDetails.setTextSize(14);
        tvDetails.setTextColor(Color.parseColor("#1F1F1F"));
        tvDetails.setPadding(0, 24, 0, 16);
        root.addView(tvDetails);

        sheet.setContentView(root);
        sheet.show();
    }

    private void moveImagesToSafeFolder(final List<ImageModel> targets) {
        if (targets.isEmpty()) return;

        long totalBytes = 0;
        for (ImageModel img : targets) totalBytes += img.size;
        final long finalTotalBytes = Math.max(1L, totalBytes);

        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final Dialog progressDialog = createModernDialog();
        progressDialog.setCancelable(false);
        LinearLayout box = createModernDialogBox(progressDialog, "Moving images to Safe folder...");

        final TextView tvDetails = new TextView(this);
        tvDetails.setText("Photos: 0 / " + targets.size() + " • Size: " + formatSize(finalTotalBytes));
        tvDetails.setTextSize(13);
        tvDetails.setTextColor(Color.parseColor("#5F6368"));
        tvDetails.setPadding(0, 16, 0, 12);
        box.addView(tvDetails);

        final WaveProgressView waveView = new WaveProgressView(this);
        box.addView(waveView);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(COLOR_PRIMARY_ACCENT);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.gravity = Gravity.END;
        cLp.topMargin = 16;
        btnCancel.setLayoutParams(cLp);
        btnCancel.setPadding(24, 12, 12, 8);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancelled.set(true);
                progressDialog.dismiss();
            }
        });
        box.addView(btnCancel);

        progressDialog.show();

        final File safeDir = new File(getFilesDir(), ".SafeVault");
        if (!safeDir.exists()) safeDir.mkdirs();

        Executors.newSingleThreadExecutor().execute(new Runnable() {
            @Override
            public void run() {
                long movedBytes = 0;
                for (int i = 0; i < targets.size(); i++) {
                    if (cancelled.get()) break;
                    final ImageModel img = targets.get(i);
                    final int count = i + 1;
                    try {
                        File destFile = new File(safeDir, System.currentTimeMillis() + "_" + img.name);
                        InputStream in = getContentResolver().openInputStream(img.uri);
                        if (in == null && img.path != null) in = new FileInputStream(new File(img.path));
                        OutputStream out = new FileOutputStream(destFile);

                        byte[] buf = new byte[8192];
                        int len;
                        while (!cancelled.get() && in != null && (len = in.read(buf)) > 0) {
                            out.write(buf, 0, len);
                            movedBytes += len;
                            final int percent = Math.min(100, (int) ((movedBytes * 100L) / finalTotalBytes));
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    waveView.setProgressPercent(percent);
                                    tvDetails.setText("Photos: " + count + " / " + targets.size() + " • " + percent + "%");
                                }
                            });
                        }
                        if (in != null) in.close();
                        out.close();

                        if (!cancelled.get()) {
                            if (img.path != null) {
                                File orig = new File(img.path);
                                if (orig.exists()) orig.delete();
                                MediaScannerConnection.scanFile(ImagesActivity.this, new String[]{img.path}, null, null);
                            }
                            try { getContentResolver().delete(img.uri, null, null); } catch (Exception ignored) {}

                            SharedPreferences vaultPrefs = getSharedPreferences("SafeVaultPrefs", MODE_PRIVATE);
                            Set<String> vaultEntries = new HashSet<String>(vaultPrefs.getStringSet("vault_items", new HashSet<String>()));
                            vaultEntries.add(destFile.getAbsolutePath() + "|" + img.name + "|Image|0|" + img.size);
                            vaultPrefs.edit().putStringSet("vault_items", vaultEntries).apply();
                        }

                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        progressDialog.dismiss();
                        if (!cancelled.get()) {
                            allImages.removeAll(targets);
                        }
                        exitSelectionMode();
                        rebuildGalleryList();
                        showBottomBanner(cancelled.get() ? "Cancelled" : (targets.size() + " photo(s) hidden in Safe folder!"));
                    }
                });
            }
        });
    }

    private void confirmAndDeleteSelected() {
        if (selectedImages.isEmpty()) return;

        final Dialog dlg = createModernDialog();
        LinearLayout box = createModernDialogBox(dlg, "Delete " + selectedImages.size() + " photo(s)?");

        TextView tvMsg = new TextView(this);
        tvMsg.setText("Selected photos will be permanently deleted.");
        tvMsg.setTextSize(13);
        tvMsg.setTextColor(Color.parseColor("#5F6368"));
        tvMsg.setPadding(0, 14, 0, 28);
        box.addView(tvMsg);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(COLOR_PRIMARY_ACCENT);
        btnCancel.setPadding(28, 18, 40, 18);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });

        TextView btnDel = new TextView(this);
        btnDel.setText("Delete");
        btnDel.setTextSize(14);
        btnDel.setTypeface(null, Typeface.BOLD);
        btnDel.setTextColor(COLOR_DANGER_ACCENT);
        btnDel.setPadding(28, 18, 16, 18);
        btnDel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
                performScopedDelete(new ArrayList<ImageModel>(selectedImages));
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(btnDel);
        box.addView(btnRow);

        dlg.show();
    }

    private void performScopedDelete(List<ImageModel> targets) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                List<Uri> uris = new ArrayList<Uri>();
                for (ImageModel img : targets) uris.add(img.uri);
                PendingIntent pi = MediaStore.createDeleteRequest(getContentResolver(), uris);
                startIntentSenderForResult(pi.getIntentSender(), REQ_DELETE_IMAGES, null, 0, 0, 0);
                return;
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        for (ImageModel img : targets) {
            if (img.path != null) {
                File f = new File(img.path);
                if (f.exists()) f.delete();
            }
            try { getContentResolver().delete(img.uri, null, null); } catch (Exception ignored) {}
        }
        onDeleteSuccess();
    }

    private void onDeleteSuccess() {
        allImages.removeAll(selectedImages);
        exitSelectionMode();
        rebuildGalleryList();
        showBottomBanner("Deleted successfully.");
    }

    private void showRenameDialog(final ImageModel img) {
        final Dialog dlg = createModernDialog();
        LinearLayout box = createModernDialogBox(dlg, "Rename photo");

        final TextView tvFloatingLabel = new TextView(this);
        tvFloatingLabel.setText("Name");
        tvFloatingLabel.setTextSize(12);
        tvFloatingLabel.setTypeface(null, Typeface.BOLD);
        tvFloatingLabel.setTextColor(COLOR_SECONDARY_ACCENT);
        tvFloatingLabel.setPadding(12, 20, 0, 6);
        box.addView(tvFloatingLabel);

        final EditText et = new EditText(this);
        et.setText(img.name);
        et.setSelection(0, et.getText().length());
        et.setSingleLine(true);
        et.setTextColor(Color.parseColor("#1F1F1F"));
        et.setTextSize(15);
        et.setPadding(28, 24, 28, 24);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(Color.WHITE);
        inputBg.setCornerRadius(20f);
        inputBg.setStroke(3, COLOR_SECONDARY_ACCENT);
        et.setBackground(inputBg);
        box.addView(et);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.topMargin = 28;
        btnRow.setLayoutParams(rLp);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(COLOR_SECONDARY_ACCENT);
        btnCancel.setPadding(28, 20, 40, 20);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });

        MaterialButton btnOk = new MaterialButton(this);
        btnOk.setText("Rename");
        btnOk.setBackgroundColor(COLOR_SECONDARY_ACCENT);
        btnOk.setTextColor(Color.WHITE);
        btnOk.setCornerRadius(36);
        btnOk.setPadding(44, 0, 44, 0);
        btnOk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String newName = et.getText().toString().trim();
                if (newName.isEmpty()) {
                    triggerInputErrorShake(et, tvFloatingLabel, COLOR_SECONDARY_ACCENT);
                    return;
                }
                dlg.dismiss();
                performScopedRename(img, newName);
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(btnOk);
        box.addView(btnRow);

        dlg.show();
    }

    private void performScopedRename(ImageModel img, String newName) {
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, newName);
            int rows = getContentResolver().update(img.uri, values, null, null);
            if (rows > 0) {
                img.name = newName;
                exitSelectionMode();
                rebuildGalleryList();
                showBottomBanner("Renamed successfully.");
            }
        } catch (SecurityException se) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && se instanceof RecoverableSecurityException) {
                pendingRenameImage = img;
                pendingNewName = newName;
                RecoverableSecurityException rse = (RecoverableSecurityException) se;
                try {
                    startIntentSenderForResult(rse.getUserAction().getActionIntent().getIntentSender(), REQ_RENAME_IMAGE, null, 0, 0, 0);
                } catch (IntentSender.SendIntentException e) {
                    e.printStackTrace();
                }
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == Activity.RESULT_OK) {
            if (requestCode == REQ_DELETE_IMAGES) {
                onDeleteSuccess();
            } else if (requestCode == REQ_RENAME_IMAGE && pendingRenameImage != null) {
                performScopedRename(pendingRenameImage, pendingNewName);
                pendingRenameImage = null;
            } else if (requestCode == REQ_VIEW_IMAGES) {
                loadStarredSet();
                loadAllImages();
            }
        } else if (requestCode == REQ_VIEW_IMAGES) {
            loadStarredSet();
            if (adapter != null) {
                adapter.notifyDataSetChanged();
            }
        }
    }

    private void toggleSelection(ImageModel img) {
        if (selectedImages.contains(img)) selectedImages.remove(img);
        else selectedImages.add(img);
        updateSelectionToolbar();
    }

    private void updateSelectionToolbar() {
        if (selectedImages.isEmpty()) {
            exitSelectionMode();
        } else {
            isSelectionMode = true;
            layoutImagesNormalBar.setVisibility(View.GONE);
            layoutImagesSearchBar.setVisibility(View.GONE);
            layoutImagesSelectionBar.setVisibility(View.VISIBLE);
            tvImagesSelectedCount.setText(selectedImages.size() + " selected");

            long totalBytes = 0;
            for (ImageModel img : selectedImages) totalBytes += img.size;
            tvImagesSelectedSize.setText(formatSize(totalBytes));
            adapter.notifyDataSetChanged();
        }
    }

    private void exitSelectionMode() {
        isSelectionMode = false;
        selectedImages.clear();
        layoutImagesSelectionBar.setVisibility(View.GONE);
        layoutImagesNormalBar.setVisibility(View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    private void toggleStarSelectedImages() {
        int added = 0;
        for (ImageModel img : selectedImages) {
            if (starredPaths.contains(img.path)) starredPaths.remove(img.path);
            else {
                starredPaths.add(img.path);
                added++;
            }
        }
        saveStarredSet();
        showBottomBanner(added > 0 ? "Added to Starred ★" : "Removed from Starred");
        exitSelectionMode();
    }

    private void shareSelectedImages() {
        if (selectedImages.isEmpty()) return;
        ArrayList<Uri> uris = new ArrayList<Uri>();
        for (ImageModel img : selectedImages) uris.add(img.uri);
        Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
        intent.setType("image/*");
        intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(intent, "Share Photos"));
    }

    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.getDefault(), "%.1f kB", kb);
        double mb = kb / 1024.0;
        return String.format(Locale.getDefault(), "%.2f MB", mb);
    }

    @Override
    public void onBackPressed() {
        if (isSelectionMode) {
            exitSelectionMode();
        } else if (layoutImagesSearchBar.getVisibility() == View.VISIBLE) {
            closeSearchBar();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacksAndMessages(null);
        thumbExecutor.shutdownNow();
    }

    static class ImageModel {
        long id, size, dateModified;
        String name, folderName, path;
        Uri uri;

        ImageModel(long id, String name, String folderName, long size, String path, long dateModified, Uri uri) {
            this.id = id;
            this.name = name != null ? name : "Image.jpg";
            this.folderName = folderName;
            this.size = size;
            this.path = path;
            this.dateModified = dateModified;
            this.uri = uri;
        }
    }

    static class GalleryRow {
        boolean isHeader;
        String dateLabel;
        ImageModel image;

        GalleryRow(boolean isHeader, String dateLabel, ImageModel image) {
            this.isHeader = isHeader;
            this.dateLabel = dateLabel;
            this.image = image;
        }
    }

    class GalleryAdapter extends RecyclerView.Adapter<GalleryAdapter.ViewHolder> {

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_image_grid, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            final GalleryRow row = galleryRows.get(position);

            if (row.isHeader) {
                holder.layoutImgDateHeader.setVisibility(View.VISIBLE);
                holder.containerGridMode.setVisibility(View.GONE);
                holder.cardListImage.setVisibility(View.GONE);
                holder.tvImgDateHeader.setText(row.dateLabel);

                final List<ImageModel> groupImages = new ArrayList<ImageModel>();
                for (ImageModel img : filteredImagesOnly) {
                    if (getDateGroupLabel(img.dateModified).equals(row.dateLabel)) {
                        groupImages.add(img);
                    }
                }
                final boolean allGroupSelected = !groupImages.isEmpty() && selectedImages.containsAll(groupImages);
                holder.ivImgDateSelectAll.setImageResource(allGroupSelected ? R.drawable.ic_check_circle : R.drawable.ic_uncheck_circle);

                holder.ivImgDateSelectAll.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (allGroupSelected) {
                            selectedImages.removeAll(groupImages);
                        } else {
                            selectedImages.addAll(groupImages);
                        }
                        updateSelectionToolbar();
                    }
                });
                return;
            }

            holder.layoutImgDateHeader.setVisibility(View.GONE);
            final ImageModel img = row.image;
            final boolean isSelected = selectedImages.contains(img);

            if (isGridView) {
                holder.containerGridMode.setVisibility(View.VISIBLE);
                holder.cardListImage.setVisibility(View.GONE);

                loadThumbnailSafe(img, holder.ivGridPhoto);
                holder.tvGridSizeBadge.setText(formatSize(img.size));
                holder.ivGridStarBadge.setVisibility(starredPaths.contains(img.path) ? View.VISIBLE : View.GONE);

                if (isSelectionMode) {
                    holder.ivGridCheck.setVisibility(View.VISIBLE);
                    if (isSelected) {
                        holder.viewImgSelectOverlay.setVisibility(View.VISIBLE);
                        holder.ivGridCheck.setImageResource(R.drawable.ic_check_circle);
                        holder.cardGridImage.setStrokeWidth(6);
                    } else {
                        holder.viewImgSelectOverlay.setVisibility(View.GONE);
                        holder.ivGridCheck.setImageResource(R.drawable.ic_uncheck_circle);
                        holder.cardGridImage.setStrokeWidth(0);
                    }
                } else {
                    holder.ivGridCheck.setVisibility(View.GONE);
                    holder.viewImgSelectOverlay.setVisibility(View.GONE);
                    holder.cardGridImage.setStrokeWidth(0);
                }

                holder.cardGridImage.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (isSelectionMode) toggleSelection(img);
                        else openImageViewerActivity(img);
                    }
                });

                holder.cardGridImage.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        toggleSelection(img);
                        return true;
                    }
                });

            } else {
                holder.containerGridMode.setVisibility(View.GONE);
                holder.cardListImage.setVisibility(View.VISIBLE);

                loadThumbnailSafe(img, holder.ivListPhoto);
                holder.tvListImgName.setText(img.name);
                holder.tvListImgMeta.setText(formatSize(img.size) + " • " + DateFormat.format("MMM dd", new Date(img.dateModified)));
                holder.ivListStarBadge.setVisibility(starredPaths.contains(img.path) ? View.VISIBLE : View.GONE);

                if (isSelectionMode) {
                    holder.ivListImgMore.setVisibility(View.GONE);
                    holder.ivListImgCheck.setVisibility(View.VISIBLE);
                    if (isSelected) {
                        holder.cardListImage.setCardBackgroundColor(Color.parseColor("#CCFBF1"));
                        holder.ivListImgCheck.setImageResource(R.drawable.ic_check_circle);
                    } else {
                        holder.cardListImage.setCardBackgroundColor(Color.WHITE);
                        holder.ivListImgCheck.setImageResource(R.drawable.ic_uncheck_circle);
                    }
                } else {
                    holder.cardListImage.setCardBackgroundColor(Color.WHITE);
                    holder.ivListImgMore.setVisibility(View.VISIBLE);
                    holder.ivListImgCheck.setVisibility(View.GONE);
                }

                holder.cardListImage.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (isSelectionMode) toggleSelection(img);
                        else openImageViewerActivity(img);
                    }
                });

                holder.cardListImage.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        toggleSelection(img);
                        return true;
                    }
                });

                holder.ivListImgMore.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        PopupMenu popup = new PopupMenu(ImagesActivity.this, v);
                        popup.getMenu().add("Select");
                        popup.getMenu().add("Share");
                        popup.getMenu().add("Add to Starred");
                        popup.getMenu().add("Move to Safe folder");
                        popup.getMenu().add("File info");
                        popup.getMenu().add("Rename");
                        popup.getMenu().add("Delete");

                        popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                            @Override
                            public boolean onMenuItemClick(MenuItem item) {
                                String choice = item.getTitle().toString();
                                if (choice.equals("Select")) {
                                    toggleSelection(img);
                                } else if (choice.equals("Share")) {
                                    selectedImages.clear();
                                    selectedImages.add(img);
                                    shareSelectedImages();
                                    selectedImages.clear();
                                } else if (choice.equals("Add to Starred")) {
                                    selectedImages.clear();
                                    selectedImages.add(img);
                                    toggleStarSelectedImages();
                                } else if (choice.equals("Move to Safe folder")) {
                                    List<ImageModel> single = new ArrayList<ImageModel>();
                                    single.add(img);
                                    moveImagesToSafeFolder(single);
                                } else if (choice.equals("File info")) {
                                    showImageFileInfoBottomSheet(img);
                                } else if (choice.equals("Rename")) {
                                    showRenameDialog(img);
                                } else if (choice.equals("Delete")) {
                                    selectedImages.clear();
                                    selectedImages.add(img);
                                    confirmAndDeleteSelected();
                                }
                                return true;
                            }
                        });
                        popup.show();
                    }
                });
            }
        }

        @Override
        public int getItemCount() {
            return galleryRows.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            LinearLayout layoutImgDateHeader;
            TextView tvImgDateHeader, tvGridSizeBadge, tvListImgName, tvListImgMeta;
            ImageView ivImgDateSelectAll, ivGridPhoto, ivGridCheck, ivGridStarBadge;
            ImageView ivListPhoto, ivListStarBadge, ivListImgMore, ivListImgCheck;
            FrameLayout containerGridMode;
            MaterialCardView cardGridImage, cardListImage;
            View viewImgSelectOverlay;

            ViewHolder(View itemView) {
                super(itemView);
                layoutImgDateHeader = itemView.findViewById(R.id.layoutImgDateHeader);
                tvImgDateHeader = itemView.findViewById(R.id.tvImgDateHeader);
                ivImgDateSelectAll = itemView.findViewById(R.id.ivImgDateSelectAll);

                containerGridMode = itemView.findViewById(R.id.containerGridMode);
                cardGridImage = itemView.findViewById(R.id.cardGridImage);
                ivGridPhoto = itemView.findViewById(R.id.ivGridPhoto);
                tvGridSizeBadge = itemView.findViewById(R.id.tvGridSizeBadge);
                viewImgSelectOverlay = itemView.findViewById(R.id.viewImgSelectOverlay);
                ivGridCheck = itemView.findViewById(R.id.ivGridCheck);
                ivGridStarBadge = itemView.findViewById(R.id.ivGridStarBadge);

                cardListImage = itemView.findViewById(R.id.cardListImage);
                ivListPhoto = itemView.findViewById(R.id.ivListPhoto);
                tvListImgName = itemView.findViewById(R.id.tvListImgName);
                tvListImgMeta = itemView.findViewById(R.id.tvListImgMeta);
                ivListStarBadge = itemView.findViewById(R.id.ivListStarBadge);
                ivListImgMore = itemView.findViewById(R.id.ivListImgMore);
                ivListImgCheck = itemView.findViewById(R.id.ivListImgCheck);
            }
        }
    }


    @Override
    protected void onResume() {
        super.onResume();
        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveActivity(this);
    }

    @Override
    public boolean onDirectUiCommand(String cmd, Intent intent, boolean speakResult) {
        if ("back".equals(cmd)) {
            finish();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "পিছনে যাওয়া হয়েছে।", speakResult);
            return true;
        }
        if ("scroll".equals(cmd)) {
            if (recyclerImages != null) {
                String dir = intent != null ? intent.getStringExtra("direction") : "down";
                recyclerImages.smoothScrollBy(0, "up".equalsIgnoreCase(dir) ? -900 : 900);
            }
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "স্ক্রল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_all".equals(cmd)) {
            selectedImages.clear();
            selectedImages.addAll(filteredImagesOnly);
            updateSelectionToolbar();
            if (adapter != null) adapter.notifyDataSetChanged();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সব " + selectedImages.size() + "টি ছবি সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("clear_selection".equals(cmd)) {
            exitSelectionMode();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সিলেকশন বাতিল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_items".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, filteredImagesOnly.size());
            String itemName = intent != null ? intent.getStringExtra("item_name") : null;
            selectedImages.clear();
            if (!idxs.isEmpty()) {
                for (int pos : idxs) selectedImages.add(filteredImagesOnly.get(pos));
            } else if (itemName != null && !itemName.trim().isEmpty()) {
                String q = itemName.trim().toLowerCase(Locale.US);
                for (ImageModel im : filteredImagesOnly) {
                    if (im.name != null && im.name.toLowerCase(Locale.US).contains(q)) {
                        selectedImages.add(im);
                    }
                }
            }
            updateSelectionToolbar();
            if (adapter != null) adapter.notifyDataSetChanged();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), selectedImages.size() + "টি ছবি সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("open_item".equals(cmd) || "click_item".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, filteredImagesOnly.size());
            ImageModel target = null;
            if (!idxs.isEmpty()) {
                target = filteredImagesOnly.get(idxs.get(0));
            } else if (intent != null && intent.getStringExtra("item_name") != null) {
                String q = intent.getStringExtra("item_name").trim().toLowerCase(Locale.US);
                for (ImageModel im : filteredImagesOnly) {
                    if (im.name != null && im.name.toLowerCase(Locale.US).contains(q)) {
                        target = im;
                        break;
                    }
                }
            }
            if (target != null) {
                openImageViewerActivity(target);
                NexFileCommandBus.sendResultToLiya(getApplicationContext(), target.name + " ওপেন করা হয়েছে।", speakResult);
                return true;
            }
            return false;
        }
        if ("rename_item".equals(cmd)) {
            ImageModel target = !selectedImages.isEmpty() ? selectedImages.iterator().next() : null;
            if (target == null) return false;
            String newName = intent != null ? intent.getStringExtra("new_name") : null;
            if (newName != null && !newName.trim().isEmpty()) {
                performScopedRename(target, newName.trim());
                exitSelectionMode();
                NexFileCommandBus.sendResultToLiya(getApplicationContext(), "রিনেম সম্পন্ন হয়েছে: " + newName.trim(), speakResult);
                return true;
            }
            showRenameDialog(target);
            return true;
        }
        if ("delete_selected".equals(cmd)) {
            if (selectedImages.isEmpty()) return false;
            confirmAndDeleteSelected();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "ছবি ডিলিট করা হচ্ছে।", speakResult);
            return true;
        }
        if ("share_selected".equals(cmd)) {
            if (selectedImages.isEmpty()) return false;
            shareSelectedImages();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "শেয়ার অপশন খোলা হয়েছে।", speakResult);
            return true;
        }
        if ("star_selected".equals(cmd)) {
            if (selectedImages.isEmpty()) return false;
            toggleStarSelectedImages();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "Starred আপডেট করা হয়েছে।", speakResult);
            return true;
        }
        if ("move_to_safe_folder".equals(cmd) || "safe_folder_move".equals(cmd)) {
            if (selectedImages.isEmpty()) return false;
            moveImagesToSafeFolder(new ArrayList<ImageModel>(selectedImages));
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "ছবি Safe Folder-এ সরানো হচ্ছে।", speakResult);
            return true;
        }
        return false;
    }

    @Override
    public String getDirectScreenSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("Images: মোট ").append(filteredImagesOnly.size()).append("টি ছবি");
        if (!selectedImages.isEmpty()) sb.append(", সিলেক্টেড ").append(selectedImages.size()).append("টি");
        sb.append("। তালিকা: ");
        int lim = Math.min(12, filteredImagesOnly.size());
        for (int i = 0; i < lim; i++) {
            sb.append(i + 1).append(". ").append(filteredImagesOnly.get(i).name).append("; ");
        }
        return sb.toString();
    }

}