"""Error types shared by Cairn modules. No side effects on import (no files read, no network),
so Stage 0 can name NightscoutError without loading cairn/boundary.py."""

class NightscoutError(Exception):
    """Our own error type for Nightscout reads; its message never holds the web address or the token."""
