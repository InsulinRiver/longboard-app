package io.insulinriver.cairn.test.glasses;

public final class GlassesState {
    private GlassesState() {}

    public static GlassesCard card(
            String entries,
            String device,
            String treatments,
            long nowMillis,
            boolean unitIsMgdl,
            double rangeLow,
            double rangeHigh,
            boolean tieDyeEnabled) {
        return GlassesEngine.INSTANCE.card(
                entries, device, treatments, nowMillis, unitIsMgdl, rangeLow, rangeHigh, tieDyeEnabled);
    }
}
