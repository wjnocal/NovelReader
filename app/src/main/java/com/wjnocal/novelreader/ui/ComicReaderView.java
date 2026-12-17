package com.wjnocal.novelreader.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Window;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.wjnocal.novelreader.R;
import com.wjnocal.novelreader.data.BookEntity;
import com.wjnocal.novelreader.data.ChapterEntity;

import java.io.File;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Read a single page from the original archive; chapter files hold only its ZIP path. */
final class ComicReaderView extends FrameLayout {
    private static final int ACCENT = 0xFFFFAB8F;
    private static final int MUTED = 0xFFC8C6C8;
    private Dialog directory;
    private final ImageButton previous, next;
    private boolean barsVisible = true;
    private final Activity host;
    private final File archive;
    private final List<ChapterEntity> pages;
    private final IntConsumer onPage;
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private final ImageView image;
    private final TextView caption, counter, message;
    private final ScrollView textPage;
    private final LinearLayout top, bottom;
    private final SeekBar seek;
    private final Matrix matrix = new Matrix();
    private Bitmap bitmap;
    private Future<?> task;
    private int index, generation;
    private float scale, fit, x, y;
    private boolean multiTouch;

    ComicReaderView(Activity host, BookEntity book, List<ChapterEntity> pages, IntConsumer onPage) {
        super(host);
        this.host = host;
        archive = new File(book.originalFilePath);
        this.pages = pages;
        this.onPage = onPage;
        setBackgroundColor(0xFF0D0D10);
        image = new ImageView(host);
        image.setScaleType(ImageView.ScaleType.MATRIX);
        addView(image, new LayoutParams(-1, -1));
        textPage = new ScrollView(host);
        message = text("", 16, Color.WHITE);
        message.setSingleLine(false);
        message.setEllipsize(null);
        message.setLineSpacing(dp(6), 1f);
        message.setGravity(Gravity.CENTER);
        message.setPadding(dp(24), dp(88), dp(24), dp(100));
        textPage.addView(message);
        textPage.setFillViewport(true);
        textPage.setOnClickListener(v -> toggleBars());
        addView(textPage, new LayoutParams(-1, -1));

        top = bar();
        top.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xF5131317, 0xDC131317, 0x00131317}));
        top.addView(icon(R.drawable.comic_back, "返回", host::finish));
        LinearLayout titles = new LinearLayout(host);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(10), 0, dp(10), 0);
        TextView title = text(book.title, 17, Color.WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titles.addView(title);
        caption = text("", 12, MUTED);
        caption.setPadding(0, dp(3), 0, 0);
        titles.addView(caption);
        top.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(icon(R.drawable.comic_grid, "漫画目录", this::catalog));
        addView(top, new LayoutParams(-1, -2, Gravity.TOP));

        bottom = bar();
        bottom.setBackground(rounded(0xF21E1E23, 26, 0x32FFFFFF));
        bottom.setElevation(dp(8));
        bottom.setPadding(dp(4), dp(4), dp(4), dp(4));
        previous = icon(R.drawable.comic_back, "上一页", () -> turn(-1));
        next = icon(R.drawable.comic_back, "下一页", () -> turn(1));
        next.setRotation(180);
        bottom.addView(previous);
        seek = new SeekBar(host);
        seek.setMax(pages.size() - 1);
        seek.setProgressTintList(ColorStateList.valueOf(ACCENT));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF57575F));
        seek.setThumbTintList(ColorStateList.valueOf(ACCENT));
        bottom.addView(seek, new LinearLayout.LayoutParams(0, dp(48), 1));
        counter = text("", 14, Color.WHITE);
        counter.setGravity(Gravity.CENTER);
        counter.setTypeface(Typeface.DEFAULT_BOLD);
        counter.setPadding(dp(6), 0, dp(8), 0);
        counter.setOnClickListener(v -> catalog());
        bottom.addView(counter, new LinearLayout.LayoutParams(-2, dp(48)));
        bottom.addView(next);
        addView(bottom, new LayoutParams(-1, -2, Gravity.BOTTOM));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) { }
            public void onProgressChanged(SeekBar bar, int progress, boolean user) {
                if (user) updateLabels(progress);
            }
            public void onStopTrackingTouch(SeekBar bar) { show(bar.getProgress()); }
        });
        ViewCompat.setOnApplyWindowInsetsListener(this, (v, insets) -> {
            Insets safe = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            top.setPadding(safe.left + dp(12), safe.top + dp(6), safe.right + dp(12), dp(30));
            LayoutParams lp = (LayoutParams) bottom.getLayoutParams();
            lp.setMargins(safe.left + dp(16), 0, safe.right + dp(16), safe.bottom + dp(12));
            bottom.setLayoutParams(lp);
            return insets;
        });

        gestures();
        index = Math.max(0, Math.min(book.currentChapterIndex, pages.size() - 1));
        post(() -> { if (!decoder.isShutdown() && task == null) show(index); });
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private LinearLayout bar() {
        LinearLayout row = new LinearLayout(host);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private GradientDrawable rounded(int fill, int radius, int stroke) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(radius));
        bg.setColor(fill);
        if (stroke != 0) bg.setStroke(dp(1), stroke);
        return bg;
    }

    private TextView text(String value, int size, int color) {
        TextView label = new TextView(host);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setSingleLine();
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return label;
    }

    private ImageButton icon(int drawable, String name, Runnable tap) {
        ImageButton button = new ImageButton(host);
        button.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        button.setImageResource(drawable);
        button.setContentDescription(name);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x35FFFFFF), null,
                rounded(Color.WHITE, 24, 0)));
        button.setOnClickListener(v -> tap.run());
        return button;
    }

    private void updateLabels(int page) {
        counter.setText((page + 1) + " / " + pages.size());
        caption.setText(pages.get(page).title + "   ·   " + Math.round(100f * (page + 1) / pages.size()) + "%");
    }

    private void toggleBars() {
        barsVisible = !barsVisible;
        for (View view : new View[]{top, bottom}) {
            view.animate().cancel();
            view.setVisibility(VISIBLE);
            view.animate().translationY(barsVisible ? 0 : view == top ? -dp(20) : dp(20))
                    .alpha(barsVisible ? 1f : 0f).setDuration(170)
                    .withEndAction(() -> { if (!barsVisible) view.setVisibility(GONE); }).start();
        }
    }

    private void catalog() {
        if (directory != null || decoder.isShutdown()) return;
        Dialog sheet = new Dialog(host);
        directory = sheet;
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = new LinearLayout(host);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable surface = rounded(0xFF1B1C21, 0, 0);
        float r = dp(24);
        surface.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});
        panel.setBackground(surface);
        panel.setPadding(dp(12), dp(12), dp(12), dp(8));
        LinearLayout header = bar();
        header.setPadding(dp(8), 0, 0, dp(8));
        TextView title = text("漫画目录", 19, Color.WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView locate = text("定位当前页", 14, ACCENT);
        locate.setGravity(Gravity.CENTER);
        locate.setPadding(dp(12), 0, dp(12), 0);
        header.addView(locate, new LinearLayout.LayoutParams(-2, dp(48)));
        header.addView(icon(R.drawable.comic_close, "关闭目录", sheet::dismiss));
        panel.addView(header);

        RecyclerView grid = new RecyclerView(host);
        int columns = Math.max(2, getWidth() / dp(112));
        GridLayoutManager layout = new GridLayoutManager(host, columns);
        grid.setLayoutManager(layout);
        int height = Math.min(dp(180), (getWidth() - dp(24)) * 4 / (3 * columns));
        PreviewAdapter previews = new PreviewAdapter(sheet, height);
        grid.setAdapter(previews);
        panel.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        locate.setOnClickListener(v -> layout.scrollToPositionWithOffset(index, 0));
        layout.scrollToPositionWithOffset(index, 0);
        sheet.setContentView(panel);
        Window window = sheet.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM);
        window.setDimAmount(.6f);
        sheet.setOnDismissListener(d -> {
            grid.setAdapter(null);
            previews.worker.shutdownNow();
            directory = null;
        });
        sheet.show();
        window.setLayout(-1, (int) (getHeight() * .78f));
    }

    private final class PreviewHolder extends RecyclerView.ViewHolder {
        final FrameLayout cover = new FrameLayout(host);
        final ImageView picture = new ImageView(host);
        final TextView label = text("", 13, MUTED);
        final TextView badge = text("正在读", 11, 0xFF351E18);
        Future<?> pending;
        int bound = -1;

        PreviewHolder(LinearLayout card, int height) {
            super(card);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(6), dp(5), dp(6), dp(10));
            cover.setPadding(dp(2), dp(2), dp(2), dp(2));
            card.addView(cover, new LinearLayout.LayoutParams(-1, height));
            TextView placeholder = text("暂无预览", 12, MUTED);
            placeholder.setGravity(Gravity.CENTER);
            cover.addView(placeholder, new LayoutParams(-1, -1));
            picture.setBackground(rounded(Color.TRANSPARENT, 9, 0));
            picture.setClipToOutline(true);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.addView(picture, new LayoutParams(-1, -1));
            badge.setBackground(rounded(ACCENT, 7, 0));
            badge.setPadding(dp(6), dp(3), dp(6), dp(3));
            LayoutParams tag = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
            tag.setMargins(dp(5), 0, dp(5), dp(5));
            cover.addView(badge, tag);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, dp(6), 0, 0);
            card.addView(label, new LinearLayout.LayoutParams(-1, -2));
        }

        void clear() {
            bound = -1;
            if (pending != null) pending.cancel(true);
            picture.setImageDrawable(null);
            picture.setBackground(rounded(Color.TRANSPARENT, 9, 0));
        }
    }

    private final class PreviewAdapter extends RecyclerView.Adapter<PreviewHolder> {
        final ExecutorService worker = Executors.newSingleThreadExecutor();
        final Dialog sheet;
        final int height;

        PreviewAdapter(Dialog sheet, int height) {
            this.sheet = sheet;
            this.height = height;
        }

        @Override public int getItemCount() { return pages.size(); }

        @Override public PreviewHolder onCreateViewHolder(ViewGroup parent, int type) {
            return new PreviewHolder(new LinearLayout(host), height);
        }

        @Override public void onViewRecycled(PreviewHolder holder) { holder.clear(); }

        @Override public void onBindViewHolder(PreviewHolder holder, int page) {
            holder.clear();
            holder.bound = page;
            boolean current = page == index;
            holder.cover.setBackground(rounded(0xFF303138, 11, current ? ACCENT : 0));
            holder.badge.setVisibility(current ? VISIBLE : GONE);
            holder.label.setText(pages.get(page).title);
            holder.label.setTextColor(current ? ACCENT : MUTED);
            holder.itemView.setOnClickListener(v -> {
                sheet.dismiss();
                if (page != index) show(page);
            });
            holder.pending = worker.submit(() -> {
                try {
                    String ref = ReaderActivity.readText(new File(pages.get(page).contentPath));
                    if (!ref.startsWith("image:")) return;
                    Bitmap preview = decode(ref.substring(6), 384, 100000);
                    if (preview == null) return;
                    host.runOnUiThread(() -> {
                        if (!worker.isShutdown() && holder.bound == page) {
                            holder.picture.setBackground(rounded(0xFF303138, 9, 0));
                            holder.picture.setImageBitmap(preview);
                        }
                        else preview.recycle();
                    });
                } catch (Exception | OutOfMemoryError ignored) {
                    // Keep the page label usable even if the preview cannot be decoded.
                }
            });
        }
    }

    void turn(int delta) { show(index + delta); }

    private void show(int page) {
        if (page < 0 || page >= pages.size() || decoder.isShutdown()) return;
        if (task != null) task.cancel(true);
        int ticket = ++generation;
        index = page;
        updateLabels(page);
        previous.setEnabled(page > 0);
        next.setEnabled(page < pages.size() - 1);
        previous.setAlpha(previous.isEnabled() ? 1f : .32f);
        next.setAlpha(next.isEnabled() ? 1f : .32f);
        seek.setProgress(page);

        image.setImageDrawable(null);
        bitmap = null;
        message.setText("加载中…");
        textPage.setVisibility(VISIBLE);
        textPage.scrollTo(0, 0);
        onPage.accept(page);
        task = decoder.submit(() -> {
            try {
                String ref = ReaderActivity.readText(new File(pages.get(page).contentPath));
                if (ref.startsWith("text:")) {
                    note(ticket, ref.substring(5));
                    return;
                }
                if (!ref.startsWith("image:")) throw new java.io.IOException();
                Bitmap picture = decode(ref.substring(6), 4096, 6000000);
                if (picture == null) throw new java.io.IOException();
                host.runOnUiThread(() -> {
                    if (ticket != generation) { picture.recycle(); return; }
                    textPage.setVisibility(GONE);
                    bitmap = picture;
                    image.setImageBitmap(picture);
                    reset();
                });
            } catch (Exception | OutOfMemoryError unavailable) {
                note(ticket, "此页图片无法读取，可继续翻页");
            }
        });
    }

    private void note(int ticket, String text) {
        host.runOnUiThread(() -> {
            if (ticket != generation) return;
            message.setText(text);
            if (!barsVisible) toggleBars();
        });
    }

    private Bitmap decode(String path, int edge, int pixels) throws Exception {
        try (ZipFile zip = new ZipFile(archive)) {
            ZipEntry entry = zip.getEntry(path);
            if (entry == null) return null;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            try (InputStream input = zip.getInputStream(entry)) {
                BitmapFactory.decodeStream(input, null, options);
            }
            if (options.outWidth <= 0 || options.outHeight <= 0) return null;
            options.inJustDecodeBounds = false;
            options.inSampleSize = 1;
            while ((long) (options.outWidth / options.inSampleSize) * (options.outHeight / options.inSampleSize) > pixels
                    || Math.max(options.outWidth, options.outHeight) / options.inSampleSize > edge) {
                options.inSampleSize *= 2;
            }
            if (Thread.currentThread().isInterrupted()) return null;
            try (InputStream input = zip.getInputStream(entry)) {
                return BitmapFactory.decodeStream(input, null, options);
            }
        }
    }

    private void reset() {
        if (bitmap == null || getWidth() == 0 || getHeight() == 0) return;
        float width = (float) getWidth() / bitmap.getWidth();
        float height = (float) getHeight() / bitmap.getHeight();
        fit = width > height * 1.6f ? width : Math.min(width, height);
        scale = fit;
        x = y = 0;
        position();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        reset();
    }

    private void position() {
        float dx = getWidth() - bitmap.getWidth() * scale;
        float dy = getHeight() - bitmap.getHeight() * scale;
        x = dx >= 0 ? dx / 2 : Math.max(dx, Math.min(0, x));
        y = dy >= 0 ? dy / 2 : Math.max(dy, Math.min(0, y));
        matrix.setScale(scale, scale);
        matrix.postTranslate(x, y);
        image.setImageMatrix(matrix);
    }

    private void zoom(float factor, float focusX, float focusY) {
        if (bitmap == null || scale <= 0) return;
        float next = Math.max(fit, Math.min(fit * 5, scale * factor));
        x = focusX - (focusX - x) * next / scale;
        y = focusY - (focusY - y) * next / scale;
        scale = next;
        position();
    }

    private void gestures() {
        ScaleGestureDetector pinch = new ScaleGestureDetector(host, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                zoom(d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        GestureDetector taps = new GestureDetector(host, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (e.getX() < getWidth() / 3f) turn(-1);
                else if (e.getX() > getWidth() * 2f / 3f) turn(1);
                else toggleBars();
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (scale > fit) reset();
                else zoom(2.5f, e.getX(), e.getY());
                return true;
            }
            @Override public boolean onScroll(MotionEvent start, MotionEvent end, float dx, float dy) {
                if (bitmap != null && !multiTouch) {
                    x -= dx;
                    y -= dy;
                    position();
                }
                return true;
            }
            @Override public boolean onFling(MotionEvent start, MotionEvent end, float vx, float vy) {
                if (start == null || multiTouch || scale > fit || Math.abs(vx) <= Math.abs(vy)
                        || Math.abs(end.getX() - start.getX()) < dp(40)) return false;
                turn(vx < 0 ? 1 : -1);
                return true;
            }
        });
        image.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) multiTouch = false;
            if (event.getPointerCount() > 1) multiTouch = true;
            pinch.onTouchEvent(event);
            taps.onTouchEvent(event);
            return true;
        });
    }

    void close() {
        if (directory != null) directory.dismiss();
        generation++;
        decoder.shutdownNow();
        bitmap = null;
        image.setImageDrawable(null);
    }
}
