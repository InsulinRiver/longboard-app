"""Receipt-by-receipt report: what Cairn would have said vs. the carbs the user entered (optional local file; no Nightscout in Stage 0).
Facts only. Confidently-wrong cases are listed first. No single headline accuracy number."""
from pydantic import BaseModel

RIGHT, UNNEEDED, WRONG, NOT_JUDGED = "right", "asked an unnecessary question", "confidently wrong", "not judged"

class Row(BaseModel):
    order_label: str
    decision: str
    cairn_text: str
    est_carbs_g: float | None
    user_carbs_g: float | None    # sum of the user's carb entries in the match window; None = none found
    user_entries: int
    verdict: str
    why: str
    rule: str = ""               # decision-level rule name
    reason: str = ""             # one plain sentence for that rule
    known_carbs_g: float | None = None   # what Cairn counted (official numbers only)
    uncounted: list[str] = []    # items Cairn said it could not count

def classify(decision, user, material_g=10.0):
    if user is None:
        return NOT_JUDGED, "no carb entry of the user's in the match window"
    est = decision.est_carbs_g
    if decision.decision == "INFORM" and est is None:   # told the user the counted part and named what it could not count
        k, n = decision.known_carbs_g, len(decision.uncounted)
        if abs(k - user) > material_g:
            return WRONG, (f"told the user {k:g} g for the items it could count (and said {n} item{'s' if n != 1 else ''} were not counted); "
                           f"the user logged {user:g} g (difference {abs(k - user):g} g > {material_g:g} g)")
        return RIGHT, f"told the user {k:g} g for the items it could count (and said {n} were not counted); the user logged {user:g} g (within {material_g:g} g)"
    if decision.decision == "INFORM":
        if abs(est - user) > material_g:
            return WRONG, f"told the user {est:g} g without asking; the user logged {user:g} g (difference {abs(est - user):g} g > {material_g:g} g)"
        return RIGHT, f"told the user {est:g} g; the user logged {user:g} g (within {material_g:g} g)"
    if decision.decision == "SKIP":
        if user > material_g:
            return WRONG, f"said nothing (estimate {est:g} g); the user logged {user:g} g"
        return RIGHT, f"said nothing; the user logged {user:g} g"
    if est is not None and abs(est - user) <= material_g:
        return UNNEEDED, f"asked, but the full-order estimate {est:g} g was already within {material_g:g} g of the user's {user:g} g"
    if est is None:
        return RIGHT, f"asked because some carbs were unknown; the user logged {user:g} g"
    return RIGHT, f"asked; full-order estimate {est:g} g differs from the user's {user:g} g, so the question was needed"

def render(rows, title, material_g, window, alert=None, note=None):
    order = {WRONG: 0, UNNEEDED: 1, RIGHT: 2, NOT_JUDGED: 3}
    rows = sorted(rows, key=lambda r: order[r.verdict])
    out = [f"# {title}", ""] + ([f"> **⚠ ALERT: {alert.replace(chr(10), ' ')}**", ""] if alert else []) + (
           [f"> {note}", ""] if note else []) + [
           f"Match window: {window[0]} min before to {window[1]} min after the order time. "
           f"'Materially different' means more than {material_g:g} g apart (the user can change both).", ""]
    for v in (WRONG, UNNEEDED, RIGHT, NOT_JUDGED):
        group = [r for r in rows if r.verdict == v]
        out += [f"## {v} ({len(group)} receipt{'s' if len(group) != 1 else ''})", ""]
        if not group:
            out += ["(none)", ""]
        for r in group:
            unchecked = r.verdict == NOT_JUDGED and r.why.startswith(("grading skipped", "carb entries were refused"))
            user = "not checked" if unchecked else "none found" if r.user_carbs_g is None else f"{r.user_carbs_g:g} g ({r.user_entries} entr{'y' if r.user_entries == 1 else 'ies'})"
            if r.est_carbs_g is not None:
                est = f"{r.est_carbs_g:g} g"
            elif r.known_carbs_g is not None:
                est = f"unknown (counted {r.known_carbs_g:g} g; {len(r.uncounted)} item{'s' if len(r.uncounted) != 1 else ''} not counted)"
            else:
                est = "unknown"
            out += [f"### {r.order_label}", f"- Cairn would have: **{r.decision}** — {r.cairn_text.replace(chr(10), ' / ')}"]
            if r.rule:
                out.append(f"- Rule: `{r.rule}` — {r.reason}")
            out += [f"- Cairn estimate: {est}; the user logged: {user}", f"- Why: {r.why}", ""]
    return "\n".join(out)
