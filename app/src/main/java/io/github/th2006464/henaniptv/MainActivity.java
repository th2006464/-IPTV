package io.github.th2006464.henaniptv;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.view.Gravity;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final String TV_PAGE = "https://static.hntv.tv/kds/";
    private final ScheduledExecutorService network = Executors.newSingleThreadScheduledExecutor();
    private WebView web;
    private Button cast;
    private String currentMedia;
    private String tvView;
    private Dlna.Device receiver;
    // The executor owns transport state and serializes start, stop, and cleanup.
    private Dlna.Device playingOnNetwork;
    private ScheduledFuture<?> deadline;

    @Override
    public void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        currentMedia = readScript("current-media.js");
        tvView = readScript("tv-view.js");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(18, 26, 35));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), 0, dp(8), 0);
        TextView title = new TextView(this);
        title.setText("河南IPTV");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1));
        title.setGravity(Gravity.CENTER_VERTICAL);
        cast = new Button(this);
        cast.setText("投屏");
        cast.setOnClickListener(view -> {
            if (receiver == null) findReceivers();
            else stopCasting();
        });
        header.addView(cast);
        root.addView(header);

        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setUseWideViewPort(true);
        web.getSettings().setLoadWithOverviewMode(true);
        web.getSettings().setBuiltInZoomControls(true);
        web.getSettings().setDisplayZoomControls(false);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        CookieManager.getInstance().setAcceptCookie(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!request.isForMainFrame()) return false;
                Uri url = request.getUrl();
                String host = url.getHost();
                return !"https".equals(url.getScheme()) || host == null
                        || !(host.equals("static.hntv.tv") || host.equals("gw.hntv.tv")
                        || host.equals("uc.hntv.tv") || host.equals("res.hntv.tv"));
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (url.startsWith(TV_PAGE)) {
                    view.evaluateJavascript(tvView, null);
                }
            }
        });
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        web.loadUrl(TV_PAGE);
    }

    private void findReceivers() {
        cast.setEnabled(false);
        cast.setText("搜索电视");
        network.execute(() -> {
            WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            WifiManager.MulticastLock lock = wifi == null ? null : wifi.createMulticastLock("henan-iptv");
            try {
                if (lock != null) lock.acquire();
                List<Dlna.Device> devices = Dlna.discover();
                runOnUiThread(() -> showReceivers(devices));
            } catch (Exception error) {
                runOnUiThread(() -> {
                    resetButton();
                    message("搜索电视失败");
                });
            } finally {
                if (lock != null && lock.isHeld()) lock.release();
            }
        });
    }

    private void showReceivers(List<Dlna.Device> devices) {
        if (isDestroyed() || isFinishing()) return;
        resetButton();
        if (devices.isEmpty()) {
            message("未找到支持 DLNA 的电视。请检查电视和手机是否在同一局域网。");
            return;
        }
        String[] names = new String[devices.size()];
        for (int i = 0; i < names.length; i++) {
            Dlna.Device device = devices.get(i);
            names[i] = (device.name.isEmpty() ? "电视" : device.name) + " · " + device.control.getHost();
        }
        new AlertDialog.Builder(this).setTitle("选择电视")
                .setItems(names, (dialog, index) -> castCurrentMedia(devices.get(index)))
                .setNegativeButton("取消", null).show();
    }

    private void castCurrentMedia(Dlna.Device device) {
        cast.setEnabled(false);
        web.evaluateJavascript(currentMedia, result -> {
            if (isDestroyed() || isFinishing()) return;
            try {
                JSONObject media = new JSONObject(result);
                String url = media.getString("url");
                String title = media.optString("title", "河南IPTV");
                long expires = android.os.SystemClock.elapsedRealtime() + 1000L * media.getInt("seconds");
                network.execute(() -> startCasting(device, url, title, expires));
            } catch (Exception error) {
                resetButton();
                message("请先在官方页面登录并播放直播或回放");
            }
        });
    }

    private void startCasting(Dlna.Device device, String url, String title, long expires) {
        try {
            if (expires <= android.os.SystemClock.elapsedRealtime()) throw new IOException("Playback expired");
            device.play(url, title);
            playingOnNetwork = device;
            long delay = Math.max(0, expires - android.os.SystemClock.elapsedRealtime());
            try {
                deadline = network.schedule(this::stopOnNetwork, delay, TimeUnit.MILLISECONDS);
            } catch (java.util.concurrent.RejectedExecutionException closing) {
                // Activity cleanup has already queued a stop.
                return;
            }
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                receiver = device;
                cast.setText("停止投屏");
                cast.setEnabled(true);
                web.evaluateJavascript("(() => { const video = document.querySelector('#vs video'); "
                        + "if (video && !video.muted) { video.dataset.henanIptvMuted = 'true'; video.muted = true; } })()", null);
                message("已向电视发送播放指令");
            });
        } catch (Exception error) {
            runOnUiThread(() -> {
                resetButton();
                message("电视拒绝播放，或不支持这个视频格式");
            });
        }
    }

    private void stopCasting() {
        if (receiver == null) return;
        cast.setEnabled(false);
        network.execute(this::stopOnNetwork);
    }

    private void stopOnNetwork() {
        if (deadline != null) deadline.cancel(false);
        if (playingOnNetwork == null) return;
        try {
            playingOnNetwork.stop();
            playingOnNetwork = null;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                receiver = null;
                web.evaluateJavascript("(() => { const video = document.querySelector('#vs video[data-henan-iptv-muted]'); "
                        + "if (video) { video.muted = false; delete video.dataset.henanIptvMuted; } })()", null);
                resetButton();
            });
        } catch (IOException error) {
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                cast.setEnabled(true);
                message("电视未确认停止，请重试或在电视上停止");
            });
        }
    }

    private String readScript(String file) {
        try (BufferedReader input = new BufferedReader(new InputStreamReader(getAssets().open(file)))) {
            StringBuilder script = new StringBuilder();
            for (String line; (line = input.readLine()) != null; ) script.append(line).append('\n');
            return script.toString();
        } catch (IOException error) {
            throw new IllegalStateException(error);
        }
    }

    private void resetButton() {
        cast.setEnabled(true);
        cast.setText("投屏");
    }

    private void message(String text) {
        if (!isDestroyed() && !isFinishing()) Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        network.execute(this::stopOnNetwork);
        network.shutdown();
        web.destroy();
        super.onDestroy();
    }
}
