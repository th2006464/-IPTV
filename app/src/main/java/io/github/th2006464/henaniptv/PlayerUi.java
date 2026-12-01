package io.github.th2006464.henaniptv;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.TextView;

final class PlayerUi {
    static final int BACKGROUND = 0xff101318;
    static final int PANEL = 0xff1d222b;
    static final int BORDER = 0xff343d49;
    static final int TEXT = 0xfff5f7fa;
    static final int MUTED = 0xffb1bac8;
    static final int ACCENT = 0xffffd174;
    static final int ON_ACCENT = 0xff251b08;

    private PlayerUi() {}

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable surface(Context context, int color, int radius, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(context, radius));
        if (stroke != Color.TRANSPARENT) shape.setStroke(dp(context, 1), stroke);
        return shape;
    }

    static TextView text(Context context, CharSequence value, int size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    static Button button(Context context, String value, boolean prominent) {
        Button button = new Button(context);
        button.setText(value);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setStateListAnimator(null);
        button.setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8));
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[] {-android.R.attr.state_enabled}, surface(context, 0xff252a32, 14, Color.TRANSPARENT));
        states.addState(new int[] {android.R.attr.state_selected}, surface(context, 0xff413520, 14, ACCENT));
        states.addState(new int[0], surface(context, prominent ? ACCENT : PANEL, 14, prominent ? Color.TRANSPARENT : BORDER));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff), states, null));
        button.setTextColor(new ColorStateList(
                new int[][] {{-android.R.attr.state_enabled}, {android.R.attr.state_selected}, {}},
                new int[] {MUTED, ACCENT, prominent ? ON_ACCENT : TEXT}));
        return button;
    }

    static Drawable displayIcon(int color) {
        return new Drawable() {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            {
                paint.setColor(color);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.6f);
                paint.setStrokeCap(Paint.Cap.ROUND);
            }

            @Override
            public void draw(Canvas canvas) {
                canvas.save();
                canvas.translate(getBounds().left, getBounds().top);
                canvas.scale(getBounds().width() / 24f, getBounds().height() / 24f);
                canvas.drawRoundRect(2.5f, 4.5f, 21.5f, 17.5f, 2.5f, 2.5f, paint);
                canvas.drawLine(8.5f, 21, 15.5f, 21, paint);
                canvas.restore();
            }

            @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
            @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }
}
