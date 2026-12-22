package com.ai.app.my;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.media.ExifInterface;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.card.MaterialCardView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ImageViewerActivity extends AppCompatActivity {

    private static final int REQ_DELETE_IMAGE = 801;

    public static class ImageItem {
        public String title;
        public String path;
        public Uri uri;
        public long sizeBytes;
        public long dateModifiedMs;

        public ImageItem(String title, String path, Uri uri, long sizeBytes, long dateModifiedMs) {
            this.title = title;
            this.path = path;
            this.uri = uri;
            this.sizeBytes = sizeBytes;
            this.dateModifiedMs = dateModifiedMs;
        }
    }

    public static List<ImageItem> activeImageList = new ArrayList<ImageItem>();
    public static int currentImageIndex = 0;
    public static String imageSourceName = "Images";

    private ViewPager2 viewPager;
    private LinearLayout topBar;
    private TextView tvTopTitle;
    private ImageView ivStar;
    private RecyclerView.Adapter<RecyclerView.ViewHolder> pagerAdapter;

    private Set<String> starredPaths = new HashSet<String>();
    private ImageItem pendingDeleteItem;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService workerExecutor = Executors.newFixedThreadPool(2);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window window = getWindow();
        if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(Color.BLACK);
            window.setNavigationBarColor(Color.BLACK);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                window.getDecorView().setSystemUiVisibility(0);
            }
        }

        if (getSupportActionBar() != null) getSupportActionBar().hide();

        if (activeImageList == null || activeImageList.isEmpty()) {
            finish();
            return;
        }

        if (currentImageIndex < 0 || currentImageIndex >= activeImageList.size()) {
            currentImageIndex = 0;
        }

        loadStarredSet();
        buildViewerUi();
    }

    private void loadStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        starredPaths = new HashSet<String>(prefs.getStringSet("starred_list", new HashSet<String>()));
    }

    private void saveStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        prefs.edit().putStringSet("starred_list", starredPaths).apply();
    }

    private void buildViewerUi() {
        RelativeLayout root = new RelativeLayout(this);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.setBackgroundColor(Color.BLACK);

        viewPager = new ViewPager2(this);
        viewPager.setOffscreenPageLimit(1);
        viewPager.setLayoutParams(new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        topBar = new LinearLayout(this);
        RelativeLayout.LayoutParams topParams = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topParams.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        topBar.setLayoutParams(topParams);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.parseColor("#99000000"));
        topBar.setPadding(20, 24, 20, 20);

        ImageView ivBack = new ImageView(this);
        ivBack.setLayoutParams(new LinearLayout.LayoutParams(96, 96));
        ivBack.setImageResource(R.drawable.ic_back_modern);
        ivBack.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        ivBack.setPadding(22, 22, 22, 22);
        ivBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        tvTopTitle = new TextView(this);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.setMargins(12, 0, 12, 0);
        tvTopTitle.setLayoutParams(titleLp);
        tvTopTitle.setTextColor(Color.WHITE);
        tvTopTitle.setTextSize(16);
        tvTopTitle.setTypeface(null, Typeface.BOLD);
        tvTopTitle.setSingleLine(true);
        tvTopTitle.setEllipsize(TextUtils.TruncateAt.END);

        ImageView ivShare = createViewerTopIcon(R.drawable.ic_share_modern);
        ivStar = createViewerTopIcon(R.drawable.ic_star);
        ImageView ivMore = createViewerTopIcon(R.drawable.ic_more_vert);

        topBar.addView(ivBack);
        topBar.addView(tvTopTitle);
        topBar.addView(ivShare);
        topBar.addView(ivStar);
        topBar.addView(ivMore);

        pagerAdapter = new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                FrameLayout pageContainer = new FrameLayout(parent.getContext());
                pageContainer.setLayoutParams(new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                pageContainer.setBackgroundColor(Color.BLACK);

                ZoomImageView ziv = new ZoomImageView(parent.getContext());
                ziv.setId(android.R.id.icon);
                ziv.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                ziv.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        topBar.setVisibility(topBar.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                    }
                });

                ProgressBar loader = new ProgressBar(parent.getContext());
                loader.setId(android.R.id.progress);
                FrameLayout.LayoutParams loaderLp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
                loader.setLayoutParams(loaderLp);

                TextView tvError = new TextView(parent.getContext());
                tvError.setId(android.R.id.text1);
                FrameLayout.LayoutParams errLp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
                errLp.setMargins(48, 0, 48, 0);
                tvError.setLayoutParams(errLp);
                tvError.setText("পিক লোড হতে সমস্যা হচ্ছে");
                tvError.setTextColor(Color.parseColor("#E2E8F0"));
                tvError.setTextSize(15);
                tvError.setTypeface(null, Typeface.BOLD);
                tvError.setGravity(Gravity.CENTER);
                tvError.setPadding(36, 22, 36, 22);
                tvError.setBackgroundColor(Color.parseColor("#33FFFFFF"));
                tvError.setVisibility(View.GONE);
                tvError.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        topBar.setVisibility(topBar.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                    }
                });

                pageContainer.addView(ziv);
                pageContainer.addView(loader);
                pageContainer.addView(tvError);
                return new RecyclerView.ViewHolder(pageContainer) {};
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, final int position) {
                final FrameLayout container = (FrameLayout) holder.itemView;
                final ZoomImageView ziv = container.findViewById(android.R.id.icon);
                final ProgressBar loader = container.findViewById(android.R.id.progress);
                final TextView tvError = container.findViewById(android.R.id.text1);

                final ImageItem item = activeImageList.get(position);
                final String bindKey = item.path != null ? item.path : (item.uri != null ? item.uri.toString() : String.valueOf(position));

                container.setTag(bindKey);
                ziv.setImageDrawable(null);
                ziv.resetZoom();
                ziv.setVisibility(View.VISIBLE);
                loader.setVisibility(View.VISIBLE);
                tvError.setVisibility(View.GONE);

                workerExecutor.execute(new Runnable() {
                    @Override
                    public void run() {
                        Bitmap decoded = null;
                        boolean loadFailed = false;
                        try {
                            int safeMaxDim = getSafeMaxBitmapDimension();
                            decoded = decodeFullHdSafeBitmap(item.path, item.uri, safeMaxDim, safeMaxDim);
                            if (decoded == null) {
                                loadFailed = true;
                            }
                        } catch (Throwable t) {
                            decoded = null;
                            loadFailed = true;
                        }

                        final Bitmap finalBmp = decoded;
                        final boolean finalFailed = loadFailed;

                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!bindKey.equals(container.getTag())) {
                                    if (finalBmp != null && !finalBmp.isRecycled()) {
                                        finalBmp.recycle();
                                    }
                                    return;
                                }

                                loader.setVisibility(View.GONE);

                                if (finalBmp != null && !finalBmp.isRecycled()) {
                                    try {
                                        tvError.setVisibility(View.GONE);
                                        ziv.setVisibility(View.VISIBLE);
                                        ziv.setImageBitmap(finalBmp);
                                        ziv.resetZoom();
                                    } catch (Throwable t) {
                                        showLoadErrorState(ziv, tvError);
                                    }
                                } else {
                                    showLoadErrorState(ziv, tvError);
                                }
                            }
                        });
                    }
                });
            }

            @Override
            public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
                super.onViewRecycled(holder);
                FrameLayout container = (FrameLayout) holder.itemView;
                ZoomImageView ziv = container.findViewById(android.R.id.icon);
                if (ziv != null) {
                    ziv.setImageDrawable(null);
                }
            }

            @Override
            public int getItemCount() {
                return activeImageList.size();
            }
        };

        viewPager.setAdapter(pagerAdapter);
        viewPager.setCurrentItem(currentImageIndex, false);
        updateTopBarForPosition(currentImageIndex);

        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                currentImageIndex = position;
                updateTopBarForPosition(position);
            }
        });

        ivShare.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ImageItem cur = getCurrentItem();
                if (cur != null) shareSingleImage(cur);
            }
        });

        ivStar.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ImageItem cur = getCurrentItem();
                if (cur != null && cur.path != null) {
                    if (starredPaths.contains(cur.path)) {
                        starredPaths.remove(cur.path);
                        Toast.makeText(ImageViewerActivity.this, "Removed from Starred", Toast.LENGTH_SHORT).show();
                    } else {
                        starredPaths.add(cur.path);
                        Toast.makeText(ImageViewerActivity.this, "Added to Starred ★", Toast.LENGTH_SHORT).show();
                    }
                    saveStarredSet();
                    updateTopBarForPosition(viewPager.getCurrentItem());
                }
            }
        });

        ivMore.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final ImageItem cur = getCurrentItem();
                if (cur == null) return;

                PopupMenu popup = new PopupMenu(ImageViewerActivity.this, v);
                popup.getMenu().add("Use as");
                popup.getMenu().add("Open with");
                popup.getMenu().add("Move to Safe folder");
                popup.getMenu().add("File info");
                popup.getMenu().add("Delete");

                popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem item) {
                        String choice = item.getTitle().toString();
                        Uri safeUri = getSharableUri(cur);

                        if (choice.equals("Use as")) {
                            try {
                                Intent intent = new Intent(Intent.ACTION_ATTACH_DATA);
                                intent.addCategory(Intent.CATEGORY_DEFAULT);
                                intent.setDataAndType(safeUri, "image/*");
                                intent.putExtra("mimeType", "image/*");
                                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                startActivity(Intent.createChooser(intent, "Set image as"));
                            } catch (Exception e) {
                                Toast.makeText(ImageViewerActivity.this, "Unable to set image", Toast.LENGTH_SHORT).show();
                            }
                        } else if (choice.equals("Open with")) {
                            try {
                                Intent intent = new Intent(Intent.ACTION_VIEW);
                                intent.setDataAndType(safeUri, "image/*");
                                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                startActivity(Intent.createChooser(intent, "Open with"));
                            } catch (Exception e) {
                                Toast.makeText(ImageViewerActivity.this, "No app found to open image", Toast.LENGTH_SHORT).show();
                            }
                        } else if (choice.equals("Move to Safe folder")) {
                            moveImageToSafeFolder(cur);
                        } else if (choice.equals("File info")) {
                            showImageFileInfoBottomSheet(cur);
                        } else if (choice.equals("Delete")) {
                            confirmAndDeleteSingle(cur);
                        }
                        return true;
                    }
                });
                popup.show();
            }
        });

        root.addView(viewPager);
        root.addView(topBar);
        setContentView(root);
    }

    private void showLoadErrorState(ZoomImageView ziv, TextView tvError) {
        if (ziv != null) {
            ziv.setImageDrawable(null);
            ziv.setVisibility(View.GONE);
        }
        if (tvError != null) {
            tvError.setVisibility(View.VISIBLE);
        }
        Toast.makeText(ImageViewerActivity.this, "পিক লোড হতে সমস্যা হচ্ছে", Toast.LENGTH_SHORT).show();
    }

    private int getSafeMaxBitmapDimension() {
        Runtime rt = Runtime.getRuntime();
        long maxMem = rt.maxMemory();
        long usedMem = rt.totalMemory() - rt.freeMemory();
        long availMem = maxMem - usedMem;

        if (availMem < 35L * 1024L * 1024L) {
            return 1600;
        } else if (availMem < 70L * 1024L * 1024L) {
            return 2560;
        }
        return 3840;
    }

    private Bitmap decodeFullHdSafeBitmap(String path, Uri uri, int reqWidth, int reqHeight) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;

        boolean hasFile = (path != null && new File(path).exists());

        try {
            if (hasFile) {
                BitmapFactory.decodeFile(path, options);
            } else if (uri != null) {
                InputStream is = getContentResolver().openInputStream(uri);
                if (is != null) {
                    BitmapFactory.decodeStream(is, null, options);
                    is.close();
                }
            } else {
                return null;
            }
        } catch (Throwable t) {
            return null;
        }

        if (options.outWidth <= 0 || options.outHeight <= 0) {
            return null;
        }

        int sampleSize = calculateInSampleSize(options, reqWidth, reqHeight);
        Bitmap decodedBmp = null;

        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
                decodeOpts.inJustDecodeBounds = false;
                decodeOpts.inSampleSize = sampleSize;
                decodeOpts.inPreferredConfig = (attempt == 0) ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;

                if (hasFile) {
                    decodedBmp = BitmapFactory.decodeFile(path, decodeOpts);
                } else if (uri != null) {
                    InputStream is = getContentResolver().openInputStream(uri);
                    if (is != null) {
                        decodedBmp = BitmapFactory.decodeStream(is, null, decodeOpts);
                        is.close();
                    }
                }

                if (decodedBmp != null) {
                    decodedBmp = applyExifRotationSafe(decodedBmp, path, uri);
                    return decodedBmp;
                }
            } catch (OutOfMemoryError oom) {
                System.gc();
                sampleSize *= 2;
            } catch (Throwable t) {
                break;
            }
        }

        return null;
    }

    private Bitmap applyExifRotationSafe(Bitmap bitmap, String path, Uri uri) {
        if (bitmap == null) return null;
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try {
            ExifInterface exif = null;
            if (path != null && new File(path).exists()) {
                exif = new ExifInterface(path);
            } else if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                InputStream is = getContentResolver().openInputStream(uri);
                if (is != null) {
                    exif = new ExifInterface(is);
                    is.close();
                }
            }
            if (exif != null) {
                orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            }
        } catch (Throwable ignored) {
            return bitmap;
        }

        int rotationDegrees = 0;
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90:
                rotationDegrees = 90;
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                rotationDegrees = 180;
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                rotationDegrees = 270;
                break;
            default:
                return bitmap;
        }

        try {
            Matrix matrix = new Matrix();
            matrix.postRotate(rotationDegrees);
            Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            if (rotated != bitmap && !bitmap.isRecycled()) {
                bitmap.recycle();
            }
            return rotated;
        } catch (Throwable t) {
            return bitmap;
        }
    }

    private int calculateInSampleSize(BitmapFactory.Options options, int reqWidth, int reqHeight) {
        final int height = options.outHeight;
        final int width = options.outWidth;
        int inSampleSize = 1;

        if (height > reqHeight || width > reqWidth) {
            final int halfHeight = height / 2;
            final int halfWidth = width / 2;
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2;
            }
        }
        return Math.max(1, inSampleSize);
    }

    private ImageItem getCurrentItem() {
        int pos = viewPager.getCurrentItem();
        if (pos >= 0 && pos < activeImageList.size()) {
            return activeImageList.get(pos);
        }
        return null;
    }

    private void updateTopBarForPosition(int pos) {
        if (pos < 0 || pos >= activeImageList.size()) return;
        ImageItem cur = activeImageList.get(pos);
        tvTopTitle.setText(cur.title != null ? cur.title : "Image");

        if (cur.path != null && starredPaths.contains(cur.path)) {
            ivStar.setImageResource(R.drawable.ic_star_filled);
            ivStar.clearColorFilter();
        } else {
            ivStar.setImageResource(R.drawable.ic_star);
            ivStar.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        }
    }

    private ImageView createViewerTopIcon(int resId) {
        ImageView iv = new ImageView(this);
        iv.setLayoutParams(new LinearLayout.LayoutParams(96, 96));
        iv.setPadding(22, 22, 22, 22);
        iv.setImageResource(resId);
        iv.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        return iv;
    }

    private Uri getSharableUri(ImageItem item) {
        if (item.path != null && new File(item.path).exists()) {
            try {
                return FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", new File(item.path));
            } catch (Exception ignored) {}
        }
        return item.uri;
    }

    private void shareSingleImage(ImageItem item) {
        try {
            Uri uri = getSharableUri(item);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("image/*");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Share Photo"));
        } catch (Exception e) {
            Toast.makeText(this, "Unable to share image", Toast.LENGTH_SHORT).show();
        }
    }

    private void showImageFileInfoBottomSheet(final ImageItem img) {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 36, 48, 48);
        root.setBackgroundColor(Color.WHITE);

        File f = img.path != null ? new File(img.path) : null;
        long sz = (f != null && f.exists()) ? f.length() : img.sizeBytes;
        long mod = (f != null && f.exists()) ? f.lastModified() : img.dateModifiedMs;

        TextView tvName = new TextView(this);
        tvName.setText(img.title != null ? img.title : "Image");
        tvName.setTextSize(18);
        tvName.setTypeface(null, Typeface.BOLD);
        tvName.setTextColor(Color.parseColor("#1F1F1F"));
        root.addView(tvName);

        TextView tvSize = new TextView(this);
        tvSize.setText(formatSize(sz) + " • " + DateFormat.format("MMM dd, yyyy", new Date(mod)));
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

        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bmp = decodeFullHdSafeBitmap(img.path, img.uri, 600, 600);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (bmp != null && !bmp.isRecycled()) {
                            ivPreview.setImageBitmap(bmp);
                        }
                    }
                });
            }
        });

        String titleStr = img.title != null ? img.title : "Image.jpg";
        String ext = titleStr.contains(".") ? titleStr.substring(titleStr.lastIndexOf(".") + 1).toUpperCase(Locale.US) : "IMAGE";
        String infoText = "\nLast modified:\n" + DateFormat.format("EEE, MMM dd, yyyy • hh:mm a", new Date(mod)) +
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

    private void moveImageToSafeFolder(final ImageItem img) {
        if (img.path == null) return;
        final File orig = new File(img.path);
        if (!orig.exists()) return;

        final long totalBytes = orig.length();
        final Dialog progressDialog = new Dialog(this);
        progressDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        progressDialog.setCancelable(false);
        if (progressDialog.getWindow() != null) {
            progressDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.WHITE));
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(56, 48, 56, 48);
        box.setBackgroundColor(Color.WHITE);
        box.setMinimumWidth(820);

        TextView tvHeader = new TextView(this);
        tvHeader.setText("Moving image to Safe folder...");
        tvHeader.setTextSize(18);
        tvHeader.setTextColor(Color.parseColor("#1F1F1F"));
        box.addView(tvHeader);

        final TextView tvDetails = new TextView(this);
        tvDetails.setText("Size: " + formatSize(totalBytes));
        tvDetails.setTextSize(13);
        tvDetails.setTextColor(Color.parseColor("#5F6368"));
        tvDetails.setPadding(0, 16, 0, 24);
        box.addView(tvDetails);

        final ProgressBar progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        box.addView(progressBar);

        progressDialog.setContentView(box);
        progressDialog.show();

        final File safeDir = new File(getFilesDir(), ".SafeVault");
        if (!safeDir.exists()) safeDir.mkdirs();

        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    File destFile = new File(safeDir, System.currentTimeMillis() + "_" + orig.getName());
                    InputStream in = new FileInputStream(orig);
                    OutputStream out = new FileOutputStream(destFile);

                    byte[] buf = new byte[8192];
                    long movedBytes = 0;
                    int len;
                    while ((len = in.read(buf)) > 0) {
                        out.write(buf, 0, len);
                        movedBytes += len;
                        final int percent = totalBytes > 0 ? (int) ((movedBytes * 100) / totalBytes) : 100;
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                progressBar.setProgress(percent);
                                tvDetails.setText("Moving... " + percent + "%");
                            }
                        });
                    }
                    in.close();
                    out.close();

                    if (orig.delete()) {
                        MediaScannerConnection.scanFile(ImageViewerActivity.this, new String[]{img.path}, null, null);
                    }
                    if (img.uri != null) {
                        try { getContentResolver().delete(img.uri, null, null); } catch (Exception ignored) {}
                    }

                    starredPaths.remove(img.path);
                    saveStarredSet();

                    SharedPreferences vaultPrefs = getSharedPreferences("SafeVaultPrefs", MODE_PRIVATE);
                    Set<String> vaultEntries = new HashSet<String>(vaultPrefs.getStringSet("vault_items", new HashSet<String>()));
                    vaultEntries.add(destFile.getAbsolutePath() + "|" + img.title + "|Image|0|" + totalBytes);
                    vaultPrefs.edit().putStringSet("vault_items", vaultEntries).apply();

                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            progressDialog.dismiss();
                            Toast.makeText(ImageViewerActivity.this, "Photo hidden in Safe folder!", Toast.LENGTH_LONG).show();
                            removeCurrentFromPager(img);
                        }
                    });
                } catch (Exception e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            progressDialog.dismiss();
                            Toast.makeText(ImageViewerActivity.this, "Failed to move photo", Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }
        });
    }

    private void confirmAndDeleteSingle(final ImageItem img) {
        new AlertDialog.Builder(this)
                .setTitle("Delete photo?")
                .setMessage("This photo will be permanently deleted.")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        performScopedDelete(img);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void performScopedDelete(ImageItem img) {
        pendingDeleteItem = img;
        if (img.path != null) {
            File f = new File(img.path);
            if (f.exists() && f.delete()) {
                MediaScannerConnection.scanFile(this, new String[]{img.path}, null, null);
                onDeleteSuccess();
                return;
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && img.uri != null) {
            try {
                List<Uri> uris = new ArrayList<Uri>();
                uris.add(img.uri);
                PendingIntent pi = MediaStore.createDeleteRequest(getContentResolver(), uris);
                startIntentSenderForResult(pi.getIntentSender(), REQ_DELETE_IMAGE, null, 0, 0, 0);
                return;
            } catch (Exception ignored) {}
        }
        if (img.uri != null) {
            try {
                getContentResolver().delete(img.uri, null, null);
                onDeleteSuccess();
            } catch (Exception ignored) {}
        }
    }

    private void onDeleteSuccess() {
        if (pendingDeleteItem != null) {
            if (pendingDeleteItem.path != null) {
                starredPaths.remove(pendingDeleteItem.path);
                saveStarredSet();
            }
            ImageItem deleted = pendingDeleteItem;
            pendingDeleteItem = null;
            Toast.makeText(this, "Deleted successfully!", Toast.LENGTH_SHORT).show();
            removeCurrentFromPager(deleted);
        }
    }

    private void removeCurrentFromPager(ImageItem item) {
        int idx = activeImageList.indexOf(item);
        if (idx >= 0) {
            activeImageList.remove(idx);
            pagerAdapter.notifyItemRemoved(idx);
        }
        if (activeImageList.isEmpty()) {
            finish();
        } else {
            int nextPos = Math.min(viewPager.getCurrentItem(), activeImageList.size() - 1);
            currentImageIndex = nextPos;
            updateTopBarForPosition(nextPos);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == Activity.RESULT_OK && requestCode == REQ_DELETE_IMAGE) {
            onDeleteSuccess();
        }
    }

    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.getDefault(), "%.1f kB", kb);
        double mb = kb / 1024.0;
        return String.format(Locale.getDefault(), "%.2f MB", mb);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacksAndMessages(null);
        workerExecutor.shutdownNow();
    }

    static class ZoomImageView extends androidx.appcompat.widget.AppCompatImageView {
        private Matrix matrix = new Matrix();
        private float baseScale = 1f;
        private float currentScale = 1f;
        private ScaleGestureDetector scaleDetector;
        private GestureDetector gestureDetector;
        private PointF lastTouch = new PointF();
        private int lastPointerCount = 0;

        public ZoomImageView(Context context) {
            super(context);
            setScaleType(ScaleType.MATRIX);

            scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector detector) {
                    float factor = detector.getScaleFactor();
                    float targetScale = currentScale * factor;
                    if (targetScale < 1f) {
                        factor = 1f / currentScale;
                        targetScale = 1f;
                    } else if (targetScale > 5.0f) {
                        factor = 5.0f / currentScale;
                        targetScale = 5.0f;
                    }
                    currentScale = targetScale;
                    matrix.postScale(factor, factor, detector.getFocusX(), detector.getFocusY());
                    fixTranslationBounds();
                    setImageMatrix(matrix);
                    return true;
                }
            });

            gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onDoubleTap(MotionEvent e) {
                    if (currentScale > 1.15f) {
                        resetZoom();
                    } else {
                        float target = 2.8f;
                        float factor = target / currentScale;
                        currentScale = target;
                        matrix.postScale(factor, factor, e.getX(), e.getY());
                        fixTranslationBounds();
                        setImageMatrix(matrix);
                    }
                    return true;
                }

                @Override
                public boolean onSingleTapConfirmed(MotionEvent e) {
                    performClick();
                    return true;
                }
            });
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            fitImageToCenter();
        }

        @Override
        public void setImageBitmap(Bitmap bm) {
            super.setImageBitmap(bm);
            fitImageToCenter();
        }

        @Override
        public void setImageURI(@Nullable Uri uri) {
            super.setImageURI(uri);
            fitImageToCenter();
        }

        public void resetZoom() {
            fitImageToCenter();
        }

        private void fitImageToCenter() {
            Drawable d = getDrawable();
            int viewW = getWidth();
            int viewH = getHeight();
            if (d == null || viewW <= 0 || viewH <= 0) return;

            int imgW = d.getIntrinsicWidth();
            int imgH = d.getIntrinsicHeight();
            if (imgW <= 0 || imgH <= 0) return;

            matrix.reset();
            baseScale = Math.min((float) viewW / imgW, (float) viewH / imgH);
            currentScale = 1f;

            float dx = (viewW - imgW * baseScale) / 2f;
            float dy = (viewH - imgH * baseScale) / 2f;

            matrix.postScale(baseScale, baseScale);
            matrix.postTranslate(dx, dy);
            setImageMatrix(matrix);
        }

        private void fixTranslationBounds() {
            Drawable d = getDrawable();
            if (d == null) return;

            RectF rect = new RectF(0, 0, d.getIntrinsicWidth(), d.getIntrinsicHeight());
            matrix.mapRect(rect);

            float viewW = getWidth();
            float viewH = getHeight();
            float deltaX = 0f, deltaY = 0f;

            if (rect.width() <= viewW) {
                deltaX = (viewW - rect.width()) / 2f - rect.left;
            } else if (rect.left > 0) {
                deltaX = -rect.left;
            } else if (rect.right < viewW) {
                deltaX = viewW - rect.right;
            }

            if (rect.height() <= viewH) {
                deltaY = (viewH - rect.height()) / 2f - rect.top;
            } else if (rect.top > 0) {
                deltaY = -rect.top;
            } else if (rect.bottom < viewH) {
                deltaY = viewH - rect.bottom;
            }

            matrix.postTranslate(deltaX, deltaY);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (currentScale > 1.02f || event.getPointerCount() > 1) {
                getParent().requestDisallowInterceptTouchEvent(true);
            } else {
                getParent().requestDisallowInterceptTouchEvent(false);
            }

            scaleDetector.onTouchEvent(event);
            gestureDetector.onTouchEvent(event);

            int pointerCount = event.getPointerCount();
            float sumX = 0f, sumY = 0f;
            for (int i = 0; i < pointerCount; i++) {
                sumX += event.getX(i);
                sumY += event.getY(i);
            }
            float focusX = pointerCount > 0 ? sumX / pointerCount : 0f;
            float focusY = pointerCount > 0 ? sumY / pointerCount : 0f;

            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN || pointerCount != lastPointerCount) {
                lastTouch.set(focusX, focusY);
                lastPointerCount = pointerCount;
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (currentScale > 1.02f && !scaleDetector.isInProgress()) {
                    float dx = focusX - lastTouch.x;
                    float dy = focusY - lastTouch.y;
                    matrix.postTranslate(dx, dy);
                    fixTranslationBounds();
                    setImageMatrix(matrix);
                }
                lastTouch.set(focusX, focusY);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                lastPointerCount = 0;
            }
            return true;
        }
    }
}
