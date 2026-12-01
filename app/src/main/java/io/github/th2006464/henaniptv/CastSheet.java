package io.github.th2006464.henaniptv;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;
import java.util.function.Consumer;

final class CastSheet {
    private final Activity activity;
    private final Dialog dialog;
    private final LinearLayout panel;

    CastSheet(Activity activity) {
        this.activity = activity;
        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(18), dp(20), dp(24));
        panel.setBackground(PlayerUi.surface(activity, PlayerUi.PANEL, 24, PlayerUi.BORDER));
        dialog.setContentView(panel);
    }

    boolean isShowing() {
        return dialog.isShowing();
    }

    void dismiss() {
        dialog.dismiss();
    }

    void show() {
        dialog.show();
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setLayout(-1, -2);
        window.setGravity(Gravity.BOTTOM);
    }

    void searching() {
        begin("选择电视");
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ProgressBar progress = new ProgressBar(activity);
        progress.setIndeterminateTintList(ColorStateList.valueOf(PlayerUi.ACCENT));
        row.addView(progress, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView status = PlayerUi.text(activity, "正在搜索同一网络中的电视", 16, PlayerUi.MUTED, false);
        status.setPadding(dp(12), dp(14), 0, dp(14));
        row.addView(status);
        panel.addView(row);
    }

    void devices(List<Dlna.Device> devices, Consumer<Dlna.Device> select, Runnable retry) {
        begin("选择电视");
        addText(panel, devices.isEmpty() ? "未找到电视。请确认手机和电视在同一个 Wi-Fi，并打开电视的投屏功能。"
                : "点选设备，将当前节目投到电视。", 16, PlayerUi.MUTED, false);
        if (!devices.isEmpty()) {
            ScrollView scroll = new ScrollView(activity);
            LinearLayout rows = new LinearLayout(activity);
            rows.setOrientation(LinearLayout.VERTICAL);
            for (Dlna.Device device : devices) {
                Button button = addButton(rows, deviceName(device) + " · " + device.control.getHost(), false, () -> {
                    dismiss();
                    select.accept(device);
                });
                button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            }
            scroll.addView(rows);
            panel.addView(scroll, new LinearLayout.LayoutParams(-1,
                    dp(Math.min(devices.size() * 64, 256))));
        }
        addButton(panel, "重新搜索", false, retry);
    }

    void connected(Dlna.Device device, String programme, Runnable stop) {
        begin("投屏控制");
        addText(panel, deviceName(device), 22, PlayerUi.TEXT, true);
        addText(panel, programme, 16, PlayerUi.MUTED, false);
        addButton(panel, "停止投屏", true, () -> {
            dismiss();
            stop.run();
        });
    }

    static String deviceName(Dlna.Device device) {
        return device.name.isEmpty() ? "电视" : device.name;
    }

    private void begin(String title) {
        panel.removeAllViews();
        addText(panel, title, 24, PlayerUi.TEXT, true);
    }

    private void addText(LinearLayout parent, String value, int size, int color, boolean bold) {
        TextView text = PlayerUi.text(activity, value, size, color, bold);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        parent.addView(text, params);
    }

    private Button addButton(LinearLayout parent, String label, boolean prominent, Runnable action) {
        Button button = PlayerUi.button(activity, label, prominent);
        button.setMinHeight(dp(56));
        button.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        parent.addView(button, params);
        return button;
    }

    private int dp(int value) {
        return PlayerUi.dp(activity, value);
    }
}
