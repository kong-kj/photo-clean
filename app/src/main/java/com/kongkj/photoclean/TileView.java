package com.kongkj.photoclean;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 앨범 타일: 대표 사진 + 아래쪽 어둡게 + 이름·장수 */
public class TileView extends FrameLayout {
    final ThumbView img;
    final TextView title, count;

    public TileView(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        GradientDrawable clip = new GradientDrawable();
        clip.setCornerRadius(16 * d);
        clip.setColor(0xFF22252D);
        setBackground(clip);
        setClipToOutline(true);
        img = new ThumbView(c);
        img.showCheck = false;
        addView(img, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        View shade = new View(c);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0x00000000, 0xCC000000}));
        addView(shade, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) (12 * d), 0, (int) (12 * d), (int) (10 * d));
        title = new TextView(c);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(15.5f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        count = new TextView(c);
        count.setTextColor(Ui.ACC_L);
        count.setTextSize(12.5f);
        box.addView(title);
        box.addView(count);
        addView(box, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
    }

    public void set(String t, int n, Photo cover) {
        title.setText(t);
        count.setText(n + "장");
        if (cover != null) img.show(cover); else img.setImageDrawable(null);
    }

    @Override protected void onMeasure(int w, int h) {
        super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w), MeasureSpec.EXACTLY));
    }
}
