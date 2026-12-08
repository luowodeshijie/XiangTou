package com.shengqiong.glow.glass;

import android.view.View;
import android.view.ViewGroup;

import com.shengqiong.glow.R;

public final class GlassBinder {
    private GlassBinder() {}

    public static void bindAll(View root, ViewGroup backdrop) {
        if (root == null || backdrop == null || root == backdrop) return;

        if (root.getId() == R.id.bottom_nav) return;
        if (root instanceof GlassCard) {
            ((GlassCard) root).bind(backdrop);
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                bindAll(group.getChildAt(i), backdrop);
            }
        }
    }

    public static void bind(View card, ViewGroup backdrop) {
        if (card instanceof GlassCard && backdrop != null) {
            ((GlassCard) card).bind(backdrop);
        }
    }
}
