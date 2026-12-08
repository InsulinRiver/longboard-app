package io.insulinriver.cairn.test.glasses;

public final class TieDye {
    private TieDye() {}

    public static int colorAt(double t) {
        return TieDyeMath.INSTANCE.colorAt(t);
    }

    public static byte[] png(String text) {
        return TieDyeMath.INSTANCE.png(text);
    }
}
