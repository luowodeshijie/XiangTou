package com.shengqiong.glow;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 多设备同步补偿：按每台接收端的 RTSP RTT 与抖动，给出发送端可用的时间偏移。
 *
 * <p>RTT 差的一半近似为单向链路差；抖动按 2 倍计入保护量。只做相对补偿，
 * 因此始终有一台设备的偏移为 0，不会把所有设备一起往前推。</p>
 */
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
        links.clear();
    }

    synchronized boolean isEnabled() {
        return enabled;
    }

    synchronized void onRtt(String host, long rttMs) {
        if (!enabled || host == null || host.isEmpty() || rttMs <= 0L || rttMs > 5000L) {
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

    /**
     * @return 负值表示该设备应提前播放；0 表示不补偿。
     */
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
