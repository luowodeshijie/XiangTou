package com.shengqiong.glow;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.widget.FrameLayout;

public class RoundedFrameLayout extends FrameLayout {
    private final Path clipPath = new Path();
    private final RectF rect = new RectF();
    private float radiusPx;

    public RoundedFrameLayout(Context context) {
        super(context);
        init(context);
    }

    public RoundedFrameLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public RoundedFrameLayout(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        radiusPx = 18f * context.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClipChildren(true);
    }

    public void setCornerRadiusDp(float dp) {
        radiusPx = dp * getResources().getDisplayMetrics().density;
        invalidate();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        rect.set(0f, 0f, getWidth(), getHeight());
        clipPath.reset();
        clipPath.addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clipPath);
        super.dispatchDraw(canvas);
        canvas.restoreToCount(save);
    }
}
