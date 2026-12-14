package com.shengqiong.glow.glass;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

public final class RowDivider extends View {

    public RowDivider(Context context) {
        this(context, null);
    }

    public RowDivider(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    private boolean bothNeighborsVisible() {
        ViewGroup parent = getParent() instanceof ViewGroup ? (ViewGroup) getParent() : null;
        if (parent == null) {
            return true;
        }
        int index = parent.indexOfChild(this);
        View before = index > 0 ? parent.getChildAt(index - 1) : null;
        View after = index >= 0 && index + 1 < parent.getChildCount()
                ? parent.getChildAt(index + 1) : null;
        if (before == null || after == null) {
            return false;
        }
        return before.getVisibility() == VISIBLE && after.getVisibility() == VISIBLE;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = bothNeighborsVisible()
                ? Math.max(1, Math.round(getResources().getDisplayMetrics().density * 0.5f))
                : 0;
        setMeasuredDimension(width, height);
    }
}
