package com.hbmzz.zzconsole;

import com.hbmzz.zzcorenext.kernel.KernelBridge;
import com.hbmzz.zzcorenext.kernel.KernelClock;

/**
 * HeadlessKernel — 控制台前端的假内核实现（zzcore-next KernelBridge）。
 *
 * <p>这不是 Minecraft 里的方块内核，是控制台玩的占位内核：
 * 钟自己攒（elapsedSeconds），功率随主泵需求线性爬（简单惯性模型，
 *  purely 演示用，不是数值裁定——真实内核数值归 rbmk/总监管）。
 *
 * <p>纪律：本类零状态机、零裁定，只喂 KernelBridge 契约要求的四个动作。
 */
final class HeadlessKernel implements KernelBridge {

    /** 满需求时的演示功率（MW）。纯展示值，不是数值裁定。 */
    private static final double FULL_POWER_MW = 3000.0;

    /** 每 tick（step 一次）功率逼近需求的速度比例。纯演示参数。 */
    private static final double RAMP_PER_STEP = 0.08;

    private final HeadlessClock clock = new HeadlessClock();

    private double mainDemand = 0.0;
    private double auxDemand = 0.0;
    private double powerMw = 0.0;

    @Override
    public KernelClock clock() {
        return clock;
    }

    @Override
    public void step() {
        // 惯性模型：功率向 max(主泵需求, 辅助泵需求)*FULL 逼近
        double target = Math.max(mainDemand, auxDemand) * FULL_POWER_MW;
        powerMw += (target - powerMw) * RAMP_PER_STEP;
        if (Math.abs(target - powerMw) < 0.5) {
            powerMw = target;
        }
    }

    @Override
    public void setPumpDemand(double v) {
        this.mainDemand = v;
    }

    @Override
    public void setAuxPumpDemand(double v) {
        this.auxDemand = v;
    }

    @Override
    public void scram() {
        // 演示口径：scram 后需求清零，功率保留当前值（停堆余热不在 v1 范围）
        mainDemand = 0.0;
        auxDemand = 0.0;
    }

    @Override
    public double powerMw() {
        return powerMw;
    }

    /** HeadlessClock — 控制台自己推的钟，dt 由主循环给。 */
    private static final class HeadlessClock implements KernelClock {

        private double elapsed = 0.0;

        @Override
        public double elapsedSeconds() {
            return elapsed;
        }

        @Override
        public void advance(double dt) {
            if (dt < 0) {
                throw new IllegalArgumentException("dt must be >= 0");
            }
            elapsed += dt;
        }
    }
}