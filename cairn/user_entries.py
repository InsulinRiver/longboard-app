"""Optional: the user's own carb entries from a local CSV file, for grading Cairn's guesses against what he actually entered.
Stage 0 (the user, 2026-10-28) runs with NO Nightscout. This file is the only grading input, and it is optional:
if local/user_carbs.csv is absent (the default), grading is skipped and the report says so plainly.

Format (private, git-ignored under local/): a header line, then one row per carb entry:
    time,carbs_g
    2026-10-01T12:10:00-06:00,42.5
`time` must carry its own time zone (never guessed). A row that fails a check stops grading (fail closed) and is
reported, never dropped. No network here."""
import csv, os
from datetime import datetime, timezone
from .nightscout import CARB_CAP_G, CarbEntry

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
USER_CSV = os.path.join(ROOT, "local", "user_carbs.csv")

class BadEntriesFile(ValueError):
    """The entries file has something Cairn won't guess about. The message says which rows and why."""

def _row(i, r):
    t, c = (r.get("time") or "").strip(), (r.get("carbs_g") or "").strip()
    try:
        at = datetime.fromisoformat(t.replace("Z", "+00:00"))
    except ValueError:
        raise BadEntriesFile(f"row {i}: time is not an ISO date-time") from None
    if at.tzinfo is None:
        raise BadEntriesFile(f"row {i}: time has no time zone")
    try:
        g = float(c)
    except ValueError:
        raise BadEntriesFile(f"row {i}: carbs_g is not a number") from None
    if not (0 < g <= CARB_CAP_G):   # also refuses NaN and infinity
        raise BadEntriesFile(f"row {i}: carbs_g must be above 0 and at most {CARB_CAP_G}")
    return CarbEntry(at=at.astimezone(timezone.utc), carbs_g=g, raw_id=f"csv-row-{i}")

def load_user_entries(path=USER_CSV):
    """the user's carb entries sorted by time, or None when the file is absent (grading skipped)."""
    if not os.path.exists(path):
        return None
    with open(path, encoding="utf-8", newline="") as f:
        reader = csv.DictReader(f)
        if not reader.fieldnames or not {"time", "carbs_g"} <= {h.strip() for h in reader.fieldnames}:
            raise BadEntriesFile("header must include the columns time,carbs_g")
        out, bad = [], []
        for i, r in enumerate(reader, start=2):   # row numbers match the file's line numbers
            try:
                out.append(_row(i, {k.strip(): v for k, v in r.items() if k}))
            except BadEntriesFile as e:
                bad.append(str(e))
    if bad:
        raise BadEntriesFile(f"{len(bad)} row(s) failed checks, so no receipt was graded: " + " | ".join(bad))
    return sorted(out, key=lambda e: e.at)
