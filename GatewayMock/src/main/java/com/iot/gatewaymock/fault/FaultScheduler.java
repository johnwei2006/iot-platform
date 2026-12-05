package com.iot.gatewaymock.fault;

/**
 * LTE 断连故障调度器：按配置在启动后第 N 秒进入断开窗口，窗口内禁止重连，
 * 窗口结束后恢复由 {@code GatewayMockApplication} 主循环负责重连。
 *
 * <p>period &gt; 0 时按固定周期重复断开窗口；period = 0 只断一次；after = 0 表示禁用。</p>
 */
public final class FaultScheduler {

    private final boolean enabled;
    private final long firstDropAtMs;
    private final long durationMs;
    private final long periodMs;

    public FaultScheduler(long startedAtMs, int dropAfterSec, int dropDurationSec, int dropPeriodSec) {
        this.enabled = dropAfterSec > 0;
        this.firstDropAtMs = startedAtMs + dropAfterSec * 1_000L;
        this.durationMs = dropDurationSec * 1_000L;
        this.periodMs = dropPeriodSec * 1_000L;
    }

    /** 当前时刻是否处于某个断开窗口内（窗口内禁止重连）。 */
    public boolean inDropWindow(long nowMs) {
        if (!enabled || nowMs < firstDropAtMs) {
            return false;
        }
        long elapsed = nowMs - firstDropAtMs;
        if (periodMs == 0) {
            return elapsed < durationMs;
        }
        return elapsed % periodMs < durationMs;
    }

    /**
     * 是否应当主动断开当前连接：在窗口内、且已越过该窗口起点（避免窗口内反复 close）。
     * 实现为“窗口起点 1 秒内”视为刚进入，主循环据此触发一次断开。
     */
    public boolean shouldDisconnect(long nowMs) {
        if (!enabled) {
            return false;
        }
        long elapsed = nowMs - firstDropAtMs;
        if (elapsed < 0) {
            return false;
        }
        long offset = periodMs == 0 ? elapsed : elapsed % periodMs;
        return offset < 1_000L;
    }
}
