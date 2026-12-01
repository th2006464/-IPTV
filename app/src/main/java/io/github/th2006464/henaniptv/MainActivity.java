package io.github.th2006464.henaniptv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;
import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final String TV_PAGE = "https://static.hntv.tv/kds/";
    private static final String SHOW_PROGRAMMES = "io.github.th2006464.henaniptv.SHOW_PROGRAMMES";
    private final ScheduledExecutorService network = Executors.newSingleThreadScheduledExecutor();
    private WebView web;
    private Button cast;
    private String currentMedia;
    private String tvView;
    private VideoView liveVideo;
    private View liveCover;
    private LiveChannels.Channel liveChannel;
    private Button cityButton;
    private Button civilButton;
    private Button programmes;
    private TextView liveStatus;
    private boolean foreground;
    private int liveRequest;
    private Future<?> liveResolution;
    private Dlna.Device receiver;
    // The executor owns transport state and serializes start, stop, and cleanup.
    private Dlna.Device playingOnNetwork;
    private ScheduledFuture<?> deadline;

    @Override
    public void onCreate(Bundle savedState) {
        super.onCreate(savedState);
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
        programmes = new Button(this);
        programmes.setVisibility(View.GONE);
        programmes.setText("回看");
        programmes.setOnClickListener(view ->
                startActivity(new Intent(this, MainActivity.class).putExtra(SHOW_PROGRAMMES, true)));
        header.addView(programmes);
        cast.setText("投屏");
        cast.setOnClickListener(view -> {
            if (receiver == null) findReceivers();
            else stopCasting();
        });
        header.addView(cast);
        root.addView(header);
        setContentView(root);

        if (getIntent().getBooleanExtra(SHOW_PROGRAMMES, false)) {
            addWebView(root);
            return;
        }
        try (InputStreamReader source = new InputStreamReader(getAssets().open(LiveChannels.ASSET), StandardCharsets.UTF_8)) {
            addLiveView(root, LiveChannels.read(source));
            return;
        } catch (FileNotFoundException noLiveConfiguration) {
            addWebView(root);
        } catch (IOException invalidConfiguration) {
            cast.setEnabled(false);
            addStatus(root).setText("直播源配置无效");
        }
    }

    private void addLiveView(LinearLayout root, LiveChannels channels) {
        liveChannel = channels.city;
        programmes.setVisibility(View.VISIBLE);
        FrameLayout playerFrame = new FrameLayout(this);
        liveVideo = new VideoView(this);
        liveVideo.setKeepScreenOn(true);
        playerFrame.addView(liveVideo, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        liveCover = new View(this);
        liveCover.setBackgroundColor(Color.BLACK);
        playerFrame.addView(liveCover, new FrameLayout.LayoutParams(-1, -1));
        android.util.DisplayMetrics display = getResources().getDisplayMetrics();
        int playerHeight = Math.min(display.widthPixels * 9 / 16, display.heightPixels / 2);
        root.addView(playerFrame, new LinearLayout.LayoutParams(-1, playerHeight));
        liveStatus = addStatus(root);
        liveVideo.setOnPreparedListener(player -> {
            liveCover.setVisibility(View.GONE);
            liveStatus.setText(liveChannel.name + " · 直播");
        });
        liveVideo.setOnErrorListener((player, what, detail) -> {
            liveCover.setVisibility(View.VISIBLE);
            liveStatus.setText(liveChannel.name + "暂时无法播放，点频道重试");
            return true;
        });
        liveVideo.setOnCompletionListener(player -> {
            liveCover.setVisibility(View.VISIBLE);
            liveStatus.setText("直播已中断，点频道重试");
        });

        LinearLayout buttons = new LinearLayout(this);
        buttons.setPadding(dp(12), 0, dp(12), dp(12));
        cityButton = addChannelButton(buttons, channels.city);
        civilButton = addChannelButton(buttons, channels.civil);
        root.addView(buttons);
    }

    private TextView addStatus(LinearLayout root) {
        TextView status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setPadding(dp(16), dp(8), dp(16), dp(8));
        status.setTextSize(18);
        root.addView(status);
        return status;
    }

    private Button addChannelButton(LinearLayout buttons, LiveChannels.Channel channel) {
        Button button = new Button(this);
        button.setText(channel.name);
        button.setTextSize(18);
        button.setOnClickListener(view -> {
            liveChannel = channel;
            playLiveChannel();
        });
        buttons.addView(button, new LinearLayout.LayoutParams(0, dp(56), 1));
        return button;
    }

    private void playLiveChannel() {
        cancelLiveResolution();
        int request = liveRequest;
        LiveChannels.Channel selected = liveChannel;
        liveCover.setVisibility(View.VISIBLE);
        liveVideo.stopPlayback();
        liveStatus.setText("正在连接" + selected.name);
        liveResolution = network.submit(() -> {
            try {
                URI resolved = selected.resolve();
                runOnUiThread(() -> {
                    if (!foreground || request != liveRequest) return;
                    liveVideo.setVideoURI(Uri.parse(resolved.toASCIIString()));
                    liveVideo.start();
                });
            } catch (IOException error) {
                runOnUiThread(() -> {
                    if (foreground && request == liveRequest) {
                        liveStatus.setText(selected.name + "直播源暂不可用，点频道重试");
                    }
                });
            }
        });
    }

    private void cancelLiveResolution() {
        liveRequest++;
        if (liveResolution != null) liveResolution.cancel(false);
    }

    private void setChannelButtonsEnabled(boolean enabled) {
        if (liveVideo != null) {
            cityButton.setEnabled(enabled);
            civilButton.setEnabled(enabled);
            programmes.setEnabled(enabled);
        }
    }

    private void addWebView(LinearLayout root) {
        currentMedia = readScript("current-media.js");
        tvView = readScript("tv-view.js");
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
        if (liveVideo != null) {
            LiveChannels.Channel selected = liveChannel;
            setChannelButtonsEnabled(false);
            network.execute(() -> {
                try {
                    startCasting(device, selected.resolve().toASCIIString(), selected.name, null);
                } catch (IOException error) {
                    runOnUiThread(() -> {
                        if (isDestroyed() || isFinishing()) return;
                        resetButton();
                        message("直播源暂不可用，请重新投屏");
                    });
                }
            });
            return;
        }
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

    private void startCasting(Dlna.Device device, String url, String title, Long trialDeadline) {
        try {
            if (trialDeadline != null && trialDeadline <= android.os.SystemClock.elapsedRealtime()) {
                throw new IOException("Playback expired");
            }
            device.play(url, title);
            playingOnNetwork = device;
            if (trialDeadline != null) {
                long delay = Math.max(0, trialDeadline - android.os.SystemClock.elapsedRealtime());
                try {
                    deadline = network.schedule(this::stopOnNetwork, delay, TimeUnit.MILLISECONDS);
                } catch (java.util.concurrent.RejectedExecutionException closing) {
                    // Activity cleanup has already queued a stop.
                    return;
                }
            }
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                receiver = device;
                cast.setText("停止投屏");
                cast.setEnabled(true);
                if (liveVideo != null) {
                    cancelLiveResolution();
                    liveCover.setVisibility(View.VISIBLE);
                    liveVideo.stopPlayback();
                    liveStatus.setText("已发送至电视 · " + title);
                } else {
                    web.evaluateJavascript("(() => { const video = document.querySelector('#vs video'); "
                            + "if (video && !video.muted) { video.dataset.henanIptvMuted = 'true'; video.muted = true; } })()", null);
                }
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
                if (liveVideo != null) {
                    if (foreground) playLiveChannel();
                } else {
                    web.evaluateJavascript("(() => { const video = document.querySelector('#vs video[data-henan-iptv-muted]'); "
                            + "if (video) { video.muted = false; delete video.dataset.henanIptvMuted; } })()", null);
                }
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
        setChannelButtonsEnabled(true);
    }

    private void message(String text) {
        if (!isDestroyed() && !isFinishing()) Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onStart() {
        super.onStart();
        foreground = true;
        if (liveVideo != null && receiver == null) playLiveChannel();
    }

    @Override
    protected void onStop() {
        foreground = false;
        if (liveVideo != null) {
            cancelLiveResolution();
            liveVideo.stopPlayback();
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        network.execute(this::stopOnNetwork);
        network.shutdown();
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
