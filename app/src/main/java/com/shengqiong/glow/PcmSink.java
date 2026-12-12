package com.shengqiong.glow;

public interface PcmSink {
    void write(short[] src, int samples);
}
