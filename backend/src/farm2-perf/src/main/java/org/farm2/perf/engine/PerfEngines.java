package org.farm2.perf.engine;

import org.farm2.perf.engine.expr.PerfExpressionEngine;

/**
 * P3 引擎静态入口（零 Spring holder；utils 静态层如 PerfFormulaUtils 由此取沙箱，
 * service 层也可直接使用；engine 包不依赖 Spring 容器，依赖方向 utils→engine 单向）。
 *
 * @author farm2-perf
 */
public final class PerfEngines {

    private static final class Holder {
        private static final PerfExpressionEngine INSTANCE = new PerfExpressionEngine();
    }

    public static PerfExpressionEngine get() {
        return Holder.INSTANCE;
    }

    private PerfEngines() {
    }
}
