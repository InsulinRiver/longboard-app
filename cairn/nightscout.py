"""Read Nightscout carb entries. OFF by default: Stage 0 runs with no Nightscout (the user, 2026-10-28).
The real reader only runs when CAIRN_USE_NIGHTSCOUT=1 is set; all real network access goes through cairn.boundary;
tests pass in a fake `fetch` so nothing here ever needs the network.
Nightscout data is untrusted: every carb row is checked strictly, and a row that fails is reported, never dropped."""
from datetime import datetime, timedelta, timezone
import os
from pydantic import BaseModel, ConfigDict, Field, ValidationError, field_validator

CARB_CAP_G = 500    # parsing sanity limit only (not a clinical limit): a bigger single entry is treated as bad data
MAX_ROWS = 1000     # rows asked for per read; getting this many back means the window may be cut off

class CarbEntry(BaseModel):
    at: datetime        # when the user logged it (UTC-aware)
    carbs_g: float
    raw_id: str | None = None

def nightscout_enabled():
    """Nightscout is opt-in. Stage 0 never sets this, so cairn.boundary is never imported or called."""
    return os.environ.get("CAIRN_USE_NIGHTSCOUT") == "1"

class BadNightscoutData(ValueError):
    """Nightscout sent something Cairn won't guess about. The run stops and the message says which rows and why."""

class _CarbRow(BaseModel):
    """One raw treatment row that has carbs. strict=True: true/false and "50" (text) are refused, not converted."""
    model_config = ConfigDict(extra="ignore", populate_by_name=True)
    carbs: float = Field(strict=True, gt=0, le=CARB_CAP_G, allow_inf_nan=False)
    created_at: str = Field(strict=True)
    raw_id: str | None = Field(default=None, alias="_id")

    @field_validator("created_at")
    @classmethod
    def _must_have_time_zone(cls, v):
        if datetime.fromisoformat(v.replace("Z", "+00:00")).tzinfo is None:
            raise ValueError("timestamp has no time zone")   # never guess the box's local time
        return v

def _short_id(v, n=40):
    """A row's _id for error text. The server controls it, so it is escaped (repr) and cut to about 40 characters."""
    s = repr(v)
    return s if len(s) <= n else s[:n] + "…"

def _parse_time(s):
    return datetime.fromisoformat(s.replace("Z", "+00:00")).astimezone(timezone.utc)

def _has_carbs(r):
    """A row is a carb row unless carbs is absent, null, empty, or exactly the number 0 (true/false never count as 0)."""
    c = r.get("carbs")
    return not (c is None or c == "" or (type(c) in (int, float) and c == 0))

def read_carb_entries(start, end, fetch=None):
    """Carb entries (carbs > 0) logged between start and end. `fetch(path, params)` defaults to the boundary GET."""
    if fetch is None:
        if not nightscout_enabled():   # Stage 0 default: refuse before boundary.py is even imported
            from .errors import NightscoutError
            raise NightscoutError("Nightscout is off (Stage 0 runs without it); set CAIRN_USE_NIGHTSCOUT=1 only after the user's go")
        from .boundary import nightscout_get as fetch
    rows = fetch("/api/v1/treatments.json", {
        "find[created_at][$gte]": start.astimezone(timezone.utc).isoformat(),
        "find[created_at][$lte]": end.astimezone(timezone.utc).isoformat(),
        "count": MAX_ROWS})
    if not isinstance(rows, list):
        raise BadNightscoutData("Nightscout reply was not a list of rows")
    if len(rows) >= MAX_ROWS:
        raise BadNightscoutData(f"Nightscout returned {len(rows)} rows (the {MAX_ROWS} cap); the window may be cut off, "
                                "so nothing was reported. Use a shorter window.")
    out, bad = [], []
    for i, r in enumerate(rows):
        if not isinstance(r, dict):
            bad.append(f"row {i}: not a record"); continue
        if not _has_carbs(r):
            continue
        try:
            row = _CarbRow.model_validate(r)
        except ValidationError as e:
            why = "; ".join(f"{'.'.join(map(str, x['loc']))}: {x['msg']}" for x in e.errors(include_input=False))
            bad.append(f"row {i} (_id {_short_id(r.get('_id'))}): {why}"); continue
        out.append(CarbEntry(at=_parse_time(row.created_at), carbs_g=row.carbs, raw_id=row.raw_id))
    if bad:
        raise BadNightscoutData(f"{len(bad)} carb row(s) failed checks, so nothing was reported: " + " | ".join(bad))
    return sorted(out, key=lambda e: e.at)

def match(order_time, entries, before_min=30, after_min=120):
    """Carb entries from `before_min` minutes before the order to `after_min` minutes after it (configurable)."""
    lo, hi = order_time - timedelta(minutes=before_min), order_time + timedelta(minutes=after_min)
    return [e for e in entries if lo <= e.at <= hi]
