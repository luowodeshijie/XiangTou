package com.shengqiong.glow;

final class SourceSpec {

    final int mode;
    final boolean internalAudio;
    final boolean rootAudio;
    final boolean shizukuAudio;
    final boolean dlnaAudio;
    final boolean directAudio;

    private SourceSpec(int mode, boolean internalAudio, boolean rootAudio,
                       boolean shizukuAudio, boolean dlnaAudio, boolean directAudio) {
        this.mode = mode;
        this.internalAudio = internalAudio;
        this.rootAudio = rootAudio;
        this.shizukuAudio = shizukuAudio;
        this.dlnaAudio = dlnaAudio;
        this.directAudio = directAudio;
    }

    static SourceSpec of(int mode) {
        int value = SourceMode.clamp(mode);
        return new SourceSpec(value,
                value == SourceMode.INTERNAL,
                value == SourceMode.ROOT,
                value == SourceMode.SHIZUKU,
                false,
                value == SourceMode.DIRECT);
    }

    static SourceSpec dlna() {
        return new SourceSpec(SourceMode.INTERNAL, false, false, false, true, false);
    }

    static SourceSpec legacy(boolean internalAudio, boolean rootAudio,
                             boolean shizukuAudio, boolean dlnaAudio) {
        int mode = dlnaAudio ? SourceMode.INTERNAL
                : rootAudio ? SourceMode.ROOT
                : shizukuAudio ? SourceMode.SHIZUKU
                : internalAudio ? SourceMode.INTERNAL : SourceMode.MIC;
        return new SourceSpec(mode, internalAudio, rootAudio, shizukuAudio,
                dlnaAudio, false);
    }

    String label() {
        if (dlnaAudio) {
            return "DLNA";
        }
        return SourceMode.label(mode);
    }
}
