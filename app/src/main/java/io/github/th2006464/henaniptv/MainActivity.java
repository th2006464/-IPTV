package io.github.th2006464.henaniptv;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;
import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.util.Collections;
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
    private LinearLayout liveRoot;
    private LinearLayout liveContent;
    private FrameLayout playerFrame;
    private Button fullscreenButton;
    private boolean fullscreen;
    private int previousOrientation;
    private View liveCover;
    private ImageView liveDisplay;
    private LiveChannels.Channel liveChannel;
    private Button cityButton;
    private Button civilButton;
    private Button programmes;
    private TextView liveTitle;
    private TextView liveState;
    private TextView liveStatus;
    private CastSheet castSheet;
    private String castProgramme;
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
        root.setBackgroundColor(PlayerUi.BACKGROUND);
        getWindow().setStatusBarColor(PlayerUi.BACKGROUND);
        getWindow().setNavigationBarColor(PlayerUi.BACKGROUND);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(8), dp(16), dp(12));
        boolean showingProgrammes = getIntent().getBooleanExtra(SHOW_PROGRAMMES, false);
        TextView title = PlayerUi.text(this, showingProgrammes ? "节目回看" : "河南 IPTV", 21, PlayerUi.TEXT, true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        title.setGravity(Gravity.CENTER_VERTICAL);
        cast = PlayerUi.button(this, "投屏", true);
        programmes = PlayerUi.button(this, "回看", false);
        programmes.setVisibility(View.GONE);
        programmes.setOnClickListener(view ->
                startActivity(new Intent(this, MainActivity.class).putExtra(SHOW_PROGRAMMES, true)));
        programmes.setMinimumHeight(dp(48));
        header.addView(programmes, new LinearLayout.LayoutParams(-2, -2));
        cast.setMinimumHeight(dp(48));
        cast.setOnClickListener(view -> {
            if (receiver == null) findReceivers();
            else showCastControls();
        });
        LinearLayout.LayoutParams castLayout = new LinearLayout.LayoutParams(-2, -2);
        castLayout.leftMargin = dp(8);
        header.addView(cast, castLayout);
        root.addView(header);
        setContentView(root);

        if (showingProgrammes) {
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
            root.addView(PlayerUi.text(this, "直播源配置无效", 18, PlayerUi.TEXT, true));
        }
    }

    private void addLiveView(LinearLayout root, LiveChannels channels) {
        liveChannel = channels.city;
        programmes.setVisibility(View.VISIBLE);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), 0, dp(16), dp(24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        liveRoot = root;
        liveContent = content;
        playerFrame = new FrameLayout(this);
        playerFrame.setBackground(PlayerUi.surface(this, Color.BLACK, 18, Color.TRANSPARENT));
        playerFrame.setClipToOutline(true);
        liveVideo = new VideoView(this);
        liveVideo.setKeepScreenOn(true);
        playerFrame.addView(liveVideo, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        liveCover = new View(this);
        liveCover.setBackgroundColor(Color.BLACK);
        playerFrame.addView(liveCover, new FrameLayout.LayoutParams(-1, -1));
        liveDisplay = new ImageView(this);
        liveDisplay.setImageDrawable(PlayerUi.displayIcon(PlayerUi.ACCENT));
        liveDisplay.setVisibility(View.GONE);
        playerFrame.addView(liveDisplay, new FrameLayout.LayoutParams(dp(54), dp(54), Gravity.CENTER));
        android.util.DisplayMetrics display = getResources().getDisplayMetrics();
        int playerHeight = Math.min((display.widthPixels - dp(32)) * 9 / 16, display.heightPixels / 2);
        content.addView(playerFrame, new LinearLayout.LayoutParams(-1, playerHeight));
        fullscreenButton = PlayerUi.button(this, "全屏", false);
        fullscreenButton.setMinimumHeight(dp(48));
        FrameLayout.LayoutParams fullscreenLayout = new FrameLayout.LayoutParams(-2, -2,
                Gravity.BOTTOM | Gravity.END);
        fullscreenLayout.setMargins(dp(8), dp(8), dp(8), dp(8));
        playerFrame.addView(fullscreenButton, fullscreenLayout);
        fullscreenButton.setOnClickListener(view -> setFullscreen(!fullscreen));
        root.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, oright, ob) -> resizePlayer());

        LinearLayout metadata = new LinearLayout(this);
        metadata.setGravity(Gravity.CENTER_VERTICAL);
        liveTitle = PlayerUi.text(this, liveChannel.name, 27, PlayerUi.TEXT, true);
        metadata.addView(liveTitle, new LinearLayout.LayoutParams(0, -2, 1));
        liveState = PlayerUi.text(this, "连接中", 14, PlayerUi.ACCENT, true);
        liveState.setPadding(dp(10), dp(5), dp(10), dp(5));
        liveState.setBackground(PlayerUi.surface(this, 0xff3b3020, 20, Color.TRANSPARENT));
        metadata.addView(liveState);
        LinearLayout.LayoutParams metadataLayout = new LinearLayout.LayoutParams(-1, -2);
        metadataLayout.topMargin = dp(16);
        content.addView(metadata, metadataLayout);
        liveStatus = PlayerUi.text(this, "", 16, PlayerUi.MUTED, false);
        liveStatus.setPadding(0, dp(8), 0, 0);
        content.addView(liveStatus);
        liveVideo.setOnPreparedListener(player -> {
            liveCover.setVisibility(View.GONE);
            updateLiveStatus("直播", "");
        });
        liveVideo.setOnErrorListener((player, what, detail) -> {
            liveCover.setVisibility(View.VISIBLE);
            updateLiveStatus("播放中断", "点频道按钮重试");
            return true;
        });
        liveVideo.setOnCompletionListener(player -> {
            liveCover.setVisibility(View.VISIBLE);
            updateLiveStatus("播放中断", "点频道按钮重试");
        });

        TextView channelLabel = PlayerUi.text(this, "频道", 18, PlayerUi.TEXT, true);
        channelLabel.setPadding(0, dp(24), 0, dp(10));
        content.addView(channelLabel);
        LinearLayout buttons = new LinearLayout(this);
        cityButton = addChannelButton(buttons, channels.city);
        civilButton = addChannelButton(buttons, channels.civil);
        LinearLayout.LayoutParams cityLayout = (LinearLayout.LayoutParams) cityButton.getLayoutParams();
        cityLayout.rightMargin = dp(10);
        content.addView(buttons);
    }

    private void setFullscreen(boolean enabled) {
        fullscreen = enabled;
        if (enabled) previousOrientation = getRequestedOrientation();
        getWindow().setFlags(enabled ? android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN : 0,
                android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(enabled
                ? View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : 0);
        liveRoot.getChildAt(0).setVisibility(enabled ? View.GONE : View.VISIBLE);
        for (int i = 1; i < liveContent.getChildCount(); i++) {
            View child = liveContent.getChildAt(i);
            child.setVisibility(enabled || (child == liveStatus && liveStatus.length() == 0)
                    ? View.GONE : View.VISIBLE);
        }
        liveContent.setPadding(enabled ? 0 : dp(16), 0, enabled ? 0 : dp(16), enabled ? 0 : dp(24));
        playerFrame.setClipToOutline(!enabled);
        fullscreenButton.setText(enabled ? "退出全屏" : "全屏");
        setRequestedOrientation(enabled ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : previousOrientation);
        resizePlayer();
    }

    private void resizePlayer() {
        int height = fullscreen ? liveRoot.getHeight() - liveRoot.getPaddingTop() - liveRoot.getPaddingBottom()
                : Math.min(Math.max(0, liveRoot.getWidth() - dp(32)) * 9 / 16, liveRoot.getHeight() / 2);
        if (height > 0 && playerFrame.getLayoutParams().height != height) {
            playerFrame.getLayoutParams().height = height;
            playerFrame.requestLayout();
        }
    }

    @Override
    public void onBackPressed() {
        if (fullscreen) setFullscreen(false);
        else super.onBackPressed();
    }

    private void updateLiveStatus(String state, String detail) {
        liveTitle.setText(liveChannel.name);
        liveState.setText(state);
        liveStatus.setText(detail);
        liveStatus.setVisibility(fullscreen || detail.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private Button addChannelButton(LinearLayout buttons, LiveChannels.Channel channel) {
        Button button = PlayerUi.button(this, channel.name, false);
        button.setTextSize(18);
        button.setMinimumHeight(dp(64));
        button.setSelected(channel == liveChannel);
        button.setOnClickListener(view -> {
            liveChannel = channel;
            cityButton.setSelected(button == cityButton);
            civilButton.setSelected(button == civilButton);
            playLiveChannel();
        });
        buttons.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        return button;
    }

    private void playLiveChannel() {
        cancelLiveResolution();
        int request = liveRequest;
        LiveChannels.Channel selected = liveChannel;
        liveCover.setVisibility(View.VISIBLE);
        liveDisplay.setVisibility(View.GONE);
        liveVideo.stopPlayback();
        updateLiveStatus("连接中", "");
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
                        updateLiveStatus("连接失败", "直播源暂不可用。点频道按钮重试。");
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
        cast.setText("搜索中");
        CastSheet sheet = visibleCastSheet();
        sheet.searching();
        network.execute(() -> {
            WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            WifiManager.MulticastLock lock = wifi == null ? null : wifi.createMulticastLock("henan-iptv");
            try {
                if (lock != null) lock.acquire();
                List<Dlna.Device> devices = Dlna.discover();
                runOnUiThread(() -> showReceivers(devices));
            } catch (Exception error) {
                runOnUiThread(() -> showReceivers(Collections.emptyList()));
            } finally {
                if (lock != null && lock.isHeld()) lock.release();
            }
        });
    }

    private void showReceivers(List<Dlna.Device> devices) {
        if (isDestroyed() || isFinishing()) return;
        resetButton();
        if (castSheet != null && castSheet.isShowing()) {
            castSheet.devices(devices, this::castCurrentMedia, this::findReceivers);
        }
    }

    private CastSheet visibleCastSheet() {
        if (castSheet == null || !castSheet.isShowing()) {
            castSheet = new CastSheet(this);
            castSheet.show();
        }
        return castSheet;
    }

    private void showCastControls() {
        visibleCastSheet().connected(receiver, castProgramme, this::stopCasting);
    }

    private void castCurrentMedia(Dlna.Device device) {
        cast.setEnabled(false);
        cast.setText("连接中");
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
                castProgramme = title;
                cast.setText("已投屏");
                cast.setSelected(true);
                cast.setEnabled(true);
                if (liveVideo != null) {
                    cancelLiveResolution();
                    liveCover.setVisibility(View.VISIBLE);
                    liveDisplay.setVisibility(View.VISIBLE);
                    liveVideo.stopPlayback();
                    updateLiveStatus("已投屏", "已发送至 " + CastSheet.deviceName(device));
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
        cast.setSelected(false);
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
        if (castSheet != null) castSheet.dismiss();
        network.execute(this::stopOnNetwork);
        network.shutdown();
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
