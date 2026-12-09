package com.shengqiong.glow;

import java.util.LinkedHashMap;
import java.util.Map;

final class SyncCoordinator {

    static final int MAX_COMPENSATION_MS = 120;
    private static final int DEADBAND_MS = 3;

    private static final class LinkState {
        long rttEwmaMs = -1L;
        long jitterEwmaMs;
        long metricMs;
    }

    private final Map<String, LinkState> links = new LinkedHashMap<>();
    private boolean enabled = true;

    synchronized void reset() {
        links.clear();
    }

    synchronized void setEnabled(boolean value) {
        if (enabled == value) {
            return;
        }
        enabled = value;

    }

    synchronized boolean isEnabled() {
        return enabled;
    }

    synchronized void onRtt(String host, long rttMs) {
        if (host == null || host.isEmpty() || rttMs <= 0L || rttMs > 5000L) {
            return;
        }
        LinkState state = links.get(host);
        if (state == null) {
            state = new LinkState();
            links.put(host, state);
        }
        if (state.rttEwmaMs < 0L) {
            state.rttEwmaMs = rttMs;
            state.jitterEwmaMs = 0L;
        } else {
            long deviation = Math.abs(rttMs - state.rttEwmaMs);
            state.jitterEwmaMs = (state.jitterEwmaMs * 3L + deviation) / 4L;
            state.rttEwmaMs = (state.rttEwmaMs * 3L + rttMs) / 4L;
        }
        state.metricMs = state.rttEwmaMs + state.jitterEwmaMs * 2L;
    }

    synchronized long offsetFor(String host) {
        if (!enabled) {
            return 0L;
        }
        LinkState state = links.get(host);
        if (state == null || state.metricMs <= 0L) {
            return 0L;
        }
        long minMetric = Long.MAX_VALUE;
        for (LinkState item : links.values()) {
            if (item.metricMs > 0L) {
                minMetric = Math.min(minMetric, item.metricMs);
            }
        }
        if (minMetric == Long.MAX_VALUE) {
            return 0L;
        }
        long compensation = Math.min(MAX_COMPENSATION_MS,
                Math.max(0L, state.metricMs - minMetric) / 2L);
        return compensation < DEADBAND_MS ? 0L : -compensation;
    }

    synchronized long currentRttMs() {
        long minRtt = Long.MAX_VALUE;
        for (LinkState state : links.values()) {
            if (state.rttEwmaMs > 0L) {
                minRtt = Math.min(minRtt, state.rttEwmaMs);
            }
        }
        return minRtt == Long.MAX_VALUE ? 0L : minRtt;
    }

    synchronized String status() {
        if (!enabled) {
            return "已关闭";
        }
        if (links.isEmpty()) {
            return "投送后显示";
        }
        long minRtt = Long.MAX_VALUE;
        long maxRtt = 0L;
        long minMetric = Long.MAX_VALUE;
        for (LinkState state : links.values()) {
            if (state.rttEwmaMs < 0L) {
                continue;
            }
            minRtt = Math.min(minRtt, state.rttEwmaMs);
            maxRtt = Math.max(maxRtt, state.rttEwmaMs);
            minMetric = Math.min(minMetric, state.metricMs);
        }
        if (minRtt == Long.MAX_VALUE) {
            return "投送后显示";
        }
        long maxCompensation = 0L;
        for (LinkState state : links.values()) {
            if (state.metricMs > 0L && minMetric != Long.MAX_VALUE) {
                maxCompensation = Math.max(maxCompensation,
                        Math.max(0L, state.metricMs - minMetric) / 2L);
            }
        }
        maxCompensation = Math.min(MAX_COMPENSATION_MS, maxCompensation);
        if (maxCompensation < DEADBAND_MS) {
            return "已对齐 · RTT " + minRtt + "ms";
        }
        return "补偿 " + maxCompensation + "ms · RTT " + minRtt + "-" + maxRtt + "ms";
    }
}
