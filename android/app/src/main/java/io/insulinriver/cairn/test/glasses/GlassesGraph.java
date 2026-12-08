package io.insulinriver.cairn.test.glasses;

public final class GlassesGraph {
    private GlassesGraph() {}

    public static GraphModel model(long[] times, double[] mgdl, int[] pins, long nowMillis, boolean mmol) {
        return GlassesGraphMath.INSTANCE.model(times, mgdl, pins, nowMillis, mmol);
    }
}
