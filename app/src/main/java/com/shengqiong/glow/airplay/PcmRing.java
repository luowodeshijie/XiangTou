package com.shengqiong.glow.airplay;

public final class PcmRing {

    private final short[] buf;
    private int writePos;
    private int readPos;
    private int count;

    public PcmRing(int capacitySamples) {

        int cap = Math.max(capacitySamples, 4096) - 1;
        cap |= cap >>> 1;
        cap |= cap >>> 2;
        cap |= cap >>> 4;
        cap |= cap >>> 8;
        cap |= cap >>> 16;
        buf = new short[Math.max(cap + 1, 4096)];
    }

    public synchronized void write(short[] src, int samples) {
        if (samples <= 0) {
            return;
        }
        if (samples > buf.length) {
            samples = buf.length & ~1;
        }

        int overflow = count + samples - buf.length;
        if (overflow > 0) {
            readPos = (readPos + overflow) & (buf.length - 1);
            count -= overflow;
        }
        int pos = writePos;
        int remaining = samples;
        int srcPos = 0;
        while (remaining > 0) {
            int chunk = Math.min(remaining, buf.length - pos);
            System.arraycopy(src, srcPos, buf, pos, chunk);
            pos = (pos + chunk) & (buf.length - 1);
            srcPos += chunk;
            remaining -= chunk;
        }
        writePos = pos;
        count += samples;
    }

    public synchronized int read(short[] dst, int frames) {
        int need = frames * 2;
        int take = Math.min(need, count);
        int pos = readPos;
        int remaining = take;
        int dstPos = 0;
        while (remaining > 0) {
            int chunk = Math.min(remaining, buf.length - pos);
            System.arraycopy(buf, pos, dst, dstPos, chunk);
            pos = (pos + chunk) & (buf.length - 1);
            dstPos += chunk;
            remaining -= chunk;
        }
        readPos = pos;
        count -= take;
        return take / 2;
    }

    public synchronized int bufferedFrames() {
        return count / 2;
    }

    public synchronized void clear() {
        writePos = 0;
        readPos = 0;
        count = 0;
    }
}
