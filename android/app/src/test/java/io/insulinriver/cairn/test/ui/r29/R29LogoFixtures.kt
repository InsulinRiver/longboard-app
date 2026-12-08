package io.insulinriver.cairn.test.ui.r29

/** Synthetic EXAMPLE HTML. Not a real merchant message. */

internal const val LOGO_KNOWN_HTTPS =
    """<html><body><img src="https://www.mcdonalds.example/header-logo.png" alt="McDonald's logo" width="120" height="40"><p>EXAMPLE order</p></body></html>"""

internal const val LOGO_ALT_WINS =
    """<html><body><img src="https://www.mcdonalds.example/banner.png" alt="hero" width="600" height="80"><img src="https://www.mcdonalds.example/logo.png" alt="Logo" width="80" height="80"><p>EXAMPLE order</p></body></html>"""

internal const val LOGO_TRACKER_PIXEL =
    """<html><body><img src="https://pixel.doubleclick.net/ad.gif" width="1" height="1" alt=""><img src="https://www.mcdonalds.example/ok.png" alt="x" width="1" height="1"><p>EXAMPLE order</p></body></html>"""

internal const val LOGO_UNKNOWN_SENDER =
    """<html><body><img src="https://other.example/logo.png" alt="logo" width="80" height="80"><p>EXAMPLE order</p></body></html>"""

internal const val LOGO_HTTP =
    """<html><body><img src="http://www.mcdonalds.example/logo.png" alt="logo" width="80" height="80"></body></html>"""

internal const val LOGO_JAVASCRIPT =
    """<html><body><img src="javascript:alert(1)" alt="logo" width="80" height="80"></body></html>"""

internal const val LOGO_CID =
    """<html><body><img src="cid:ex-logo-001" alt="logo" width="80" height="80"><p>EXAMPLE order</p></body></html>"""

internal const val KNOWN_SENDER = "orders@mcdonalds.example"
