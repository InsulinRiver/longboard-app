package io.insulinriver.cairn.test.glasses;

import io.insulinriver.cairn.test.net.NightscoutTransport;

public final class GlassesRead {
    private GlassesRead() {}

    public static PullResult pull(NightscoutTransport transport, String origin, String token, long nowMillis) {
        return GlassesFetch.INSTANCE.pull(transport, origin, token, nowMillis);
    }
}
