package com.wjnocal.novelreader.online;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.Toast;

import android.app.Dialog;
import com.wjnocal.novelreader.Ink;

import com.wjnocal.novelreader.MainActivity;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** One timer for the foreground session, including time spent inside the reader. */
public final class ReaderApplication extends Application implements Application.ActivityLifecycleCallbacks {
    private static final long HOUR = TimeUnit.HOURS.toMillis(1);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService checks = Executors.newSingleThreadExecutor();
    private final ExecutorService downloads = Executors.newSingleThreadExecutor();
    private final ArrayDeque<OriginUpdate> pending = new ArrayDeque<>();
    private final Set<Long> downloading = new HashSet<>();
    private Activity foreground;
    private Dialog dialog;
    private int started;
    private boolean active;
    private OnlineDownloadCancelToken scan;
    private final Runnable hourly = this::check;
    private final Runnable leave = this::endSession;

    @Override public void onCreate() {
        super.onCreate();
        Ink.configure(this);
        registerActivityLifecycleCallbacks(this);
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        Ink.configure(this);
    }

    @Override public void onActivityStarted(Activity activity) {
        started++;
        main.removeCallbacks(leave);
        if (active) return;
        active = true;
        check();
    }

    @Override public void onActivityStopped(Activity activity) {
        if (--started == 0) {
            // An Activity change or configuration recreation isn't a new app launch.
            main.postDelayed(leave, 1000);
        }
    }

    private void endSession() {
        active = false;
        main.removeCallbacks(hourly);
        if (scan != null) scan.cancel();
        scan = null;
        pending.clear();
        // Already approved downloads may finish; no periodic scans in the background.
    }

    private void check() {
        if (!active) return;
        main.postDelayed(hourly, HOUR);
        if (scan != null || started == 0) return;
        OnlineDownloadCancelToken token = new OnlineDownloadCancelToken();
        scan = token;
        Set<Long> skip = new HashSet<>(downloading);
        for (OriginUpdate queued : pending) skip.add(queued.book.id);
        checks.execute(() -> {
            try {
                OriginUpdate.scan(this, token, skip, update -> main.post(() -> {
                    if (token.isCancelled() || downloading.contains(update.book.id)) return;
                    for (OriginUpdate queued : pending) {
                        if (queued.book.id == update.book.id) return;
                    }
                    if (update.origin.automatic) {
                        download(update, false);
                    } else {
                        pending.addLast(update);
                        prompt();
                    }
                }));
            } catch (Exception unavailable) {
                // No immediate retries; the next foreground check can try again.
            } finally {
                main.post(() -> { if (scan == token) scan = null; });
            }
        });
    }

    @Override public void onActivityResumed(Activity activity) {
        foreground = activity;
        prompt();
    }

    @Override public void onActivityPaused(Activity activity) {
        if (foreground != activity) return;
        foreground = null;
        if (dialog != null) {
            dialog.dismiss();
            dialog = null;
        }
    }

    private void prompt() {
        Activity host = foreground;
        if (dialog != null || pending.isEmpty() || host == null || host.isDestroyed() || host.isFinishing()) return;
        OriginUpdate update = pending.getFirst();
        CheckBox automatic = new CheckBox(host);
        automatic.setTextColor(Ink.TEXT);
        automatic.setButtonTintList(android.content.res.ColorStateList.valueOf(Ink.ACCENT));
        automatic.setText("以后自动更新本书（仅限" + update.source.name + "）");
        int pad = Math.round(20 * host.getResources().getDisplayMetrics().density);
        FrameLayout option = new FrameLayout(host);
        option.setPadding(pad, pad / 2, pad, 0);
        option.addView(automatic);
        Dialog current = new Ink.Prompt(host)
                .setTitle("《" + update.book.title + "》有更新")
                .setMessage("原书源：" + update.source.name + "\n新增 " + update.count + " 章，是否更新？"
                        + "\n最新章节：" + update.latest())
                .setView(option)
                .setPositiveButton("立即更新", (d, which) -> {
                    pending.remove(update);
                    download(update, automatic.isChecked());
                })
                .setNegativeButton("暂不更新", (d, which) -> pending.remove(update))
                .setOnCancelListener(d -> pending.remove(update))
                .create();
        dialog = current;
        current.setOnDismissListener(d -> {
            if (dialog == current) {
                dialog = null;
                prompt();
            }
        });
        current.show();
    }

    private void download(OriginUpdate update, boolean remember) {
        if (!downloading.add(update.book.id)) return;
        boolean requested = !update.origin.automatic;
        downloads.execute(() -> {
            int count;
            try {
                count = update.apply(this, remember);
            } catch (Exception unavailable) {
                count = -1;
            }
            int added = count;
            main.post(() -> {
                downloading.remove(update.book.id);
                if (added > 0 && foreground instanceof MainActivity) {
                    ((MainActivity) foreground).onShelfUpdated();
                }
                if (foreground == null || !requested) return;
                String status = added > 0 ? "已更新 " + added + " 章"
                        : added == 0 ? "已是最新" : "原书源更新失败，已保留本地内容";
                Toast.makeText(this, "《" + update.book.title + "》" + status, Toast.LENGTH_SHORT).show();
            });
        });
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
    @Override public void onActivityDestroyed(Activity activity) { }
}
