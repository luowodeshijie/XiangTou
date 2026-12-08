package com.shengqiong.glow.glass;

import android.graphics.Canvas;

public interface Impl {
    void onSizeChanged(int w, int h);
    void onPreDraw();
    void draw(Canvas c);
    default void forceRecord() {}
    default void setHighlight(float x, float y, float strength) {}
    default void dispose() {}
}
