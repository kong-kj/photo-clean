package com.kongkj.photoclean;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 다크 프리미엄 화면 부품 (샴페인 골드) */
public class Ui {
    public static final int BG_TOP = 0xFF0C0D12, BG_BOTTOM = 0xFF171A22,
            CARD = 0xFF1A1D25, CARD_TOP = 0xFF1E212A, CARD_STROKE = 0xFF2A2E39,
            TEXT = 0xFFF4F4F7, SUB = 0xFF9AA0AC, ON_ACCENT = 0xFF15120C,
            ACC_L = 0xFFF3D592, ACC_D = 0xFFB8873D, DANGER = 0xFFFF8A80, TRACK = 0xFF4A505D;

    final Activity a;
    final float density;

    public Ui(Activity a) {
        this.a = a;
        density = a.getResources().getDisplayMetrics().density;
        a.getWindow().setStatusBarColor(BG_TOP);
        a.getWindow().setNavigationBarColor(BG_BOTTOM);
    }

    public int dp(float v) { return (int) (v * density); }

    /** 화면을 붙이면서 상태 표시줄·내비게이션 바만큼 안쪽으로 띄움 */
    public void setContent(View v) {
        final int l = v.getPaddingLeft(), t = v.getPaddingTop(), r = v.getPaddingRight(), b = v.getPaddingBottom();
        v.setOnApplyWindowInsetsListener((view, in) -> {
            android.graphics.Insets s = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(l + s.left, t + s.top, r + s.right, b + s.bottom);
            return in;
        });
        v.setBackground(background());
        a.setContentView(v);
        v.requestApplyInsets();
    }

    public GradientDrawable background() {
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{BG_TOP, BG_BOTTOM});
    }

    public LinearLayout column() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public GradientDrawable cardBg() {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{CARD_TOP, CARD});
        g.setCornerRadius(dp(22));
        g.setStroke(dp(1), CARD_STROKE);
        return g;
    }

    /** 둥근 카드 */
    public LinearLayout card(LinearLayout parent, String title) {
        LinearLayout c = column();
        c.setBackground(cardBg());
        c.setPadding(dp(18), dp(16), dp(18), dp(18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(14));
        parent.addView(c, lp);
        if (title != null) {
            TextView t = text(c, title, 13, ACC_L);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setLetterSpacing(0.12f);
            t.setPadding(0, 0, 0, dp(8));
        }
        return c;
    }

    public TextView text(LinearLayout parent, String s, float sp, int color) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.15f);
        if (parent != null) parent.addView(t);
        return t;
    }

    public TextView body(LinearLayout parent, String s) {
        TextView t = text(parent, s, 14.5f, SUB);
        t.setPadding(0, dp(2), 0, dp(6));
        return t;
    }

    /** 강조색이 흐르는 큰 제목 */
    public TextView gradientTitle(LinearLayout parent, String s, float sp) {
        TextView t = text(parent, s, sp, TEXT);
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        float w = t.getPaint().measureText(s);
        t.getPaint().setShader(new LinearGradient(0, 0, Math.max(w, 1), 0,
                new int[]{ACC_L, 0xFFFFFFFF, ACC_D}, null, Shader.TileMode.CLAMP));
        return t;
    }

    public TextView pill(String s, boolean primary) {
        TextView b = new TextView(a);
        b.setText(s);
        b.setTextSize(16.5f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        styleButton(b, primary, true);
        b.setClickable(true);
        return b;
    }

    public void styleButton(TextView b, boolean primary, boolean enabled) {
        GradientDrawable g;
        if (!enabled) {
            g = new GradientDrawable();
            g.setColor(0x14FFFFFF);
            b.setTextColor(SUB);
        } else if (primary) {
            g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{ACC_L, ACC_D});
            b.setTextColor(ON_ACCENT);
        } else {
            g = new GradientDrawable();
            g.setColor(0x14FFFFFF);
            g.setStroke(dp(1.5f), 0xAAF3D592);
            b.setTextColor(ACC_L);
        }
        g.setCornerRadius(dp(30));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), g, null));
        b.setEnabled(enabled);
    }

    TextView addPill(LinearLayout parent, String s, boolean primary) {
        TextView b = pill(s, primary);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        parent.addView(b, lp);
        return b;
    }

    public TextView primary(LinearLayout parent, String s) { return addPill(parent, s, true); }

    public TextView secondary(LinearLayout parent, String s) { return addPill(parent, s, false); }

    /** 결과 목록 한 줄: 제목 / 설명 / 오른쪽 숫자 */
    public LinearLayout row(LinearLayout parent, String title, String sub, String right) {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(4), dp(12), dp(4), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x00000000);
        g.setCornerRadius(dp(14));
        r.setBackground(new RippleDrawable(ColorStateList.valueOf(0x30F3D592), g, null));
        r.setClickable(true);
        LinearLayout left = column();
        TextView t = text(left, title, 16.5f, TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        if (sub != null) text(left, sub, 13, SUB);
        r.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView rt = new TextView(a);
        rt.setText(right);
        rt.setTextSize(15);
        rt.setTypeface(Typeface.DEFAULT_BOLD);
        rt.setTextColor(ACC_L);
        rt.setGravity(Gravity.END);
        r.addView(rt);
        TextView arrow = new TextView(a);
        arrow.setText("  ›");
        arrow.setTextSize(20);
        arrow.setTextColor(SUB);
        r.addView(arrow);
        parent.addView(r);
        return r;
    }

    public void divider(LinearLayout parent) {
        View v = new View(a);
        v.setBackgroundColor(CARD_STROKE);
        parent.addView(v, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.7f))));
    }
}
