"""Question engine v0: for one parsed order decide INFORM / ASK / SKIP and write the exact message.
It only talks about carbs on the receipt. It never suggests what the user should do about them.
It never asks the user for grams: an item with no official number gets one plain line saying nothing was counted for it.
Every decision carries a rule name and a one-sentence reason."""
import re
from collections import defaultdict
from pydantic import BaseModel
from .models import Order
from .learned import DEFAULT_BANDS, context, describe, learned_solo

CHAIN_NAMES = {"mcdonalds": "McDonald's", "wendys": "Wendy's", "chick_fil_a": "Chick-fil-A",
               "burger_king": "Burger King", "sonic": "Sonic", "starbucks": "Starbucks"}

class Config(BaseModel):
    modifier_threshold_g: float = 10.0   # the user sets this: an unclear modifier whose closest official number is this big or bigger gets an "unknown, not counted" line
    skip_below_g: float = 5.0            # the user sets this: fully-known orders under this many carbs get no message
    ask_on_mixed_mains: bool = True      # 2+ main items of ANY kind (e.g. McDouble + nuggets) -> "How many were yours?"
    learn_solo_after: int = 3            # after this many "all mine" answers in a row in the same context, state instead of asking (0 = off)
    time_bands: list[tuple[str, str]] = DEFAULT_BANDS   # see cairn/learned.py

# Zero-sugar drink RULES (not nutrition values).
ZERO_SUGAR = re.compile(r"\b(diet|zero sugar|coke zero)\b", re.I)
# Add-ons that keep a zero-sugar drink at zero: a lime/lemon wedge or fruit, or a flavor the receipt itself calls diet / sugar-free / zero sugar.
# A flavor that does NOT say so on the receipt (e.g. "Add Extra Lime Flavor") is NOT covered: it is looked up like any other add-on.
FRUIT_ADDON = re.compile(r"\b(lime|lemon)s?\b.*\b(fruit|wedges?|slices?)\b", re.I)
SUGAR_FREE_FLAVOR = re.compile(r"\b(diet|sugar[- ]?free|zero sugar)\b.*\b(flavou?r|add-in|syrup|shot)\b", re.I)

# Rule name -> the one plain sentence shown with it.
RULES = {
    "zero_sugar_drink": "A plain diet or zero-sugar drink with no official number is counted as 0 g by rule, not by a nutrition value.",
    "zero_sugar_drink_addon": "The user's rule: a lime wedge or fruit, or a sugar-free (diet) flavor, in a diet or zero-sugar drink is counted as 0 g and never asked about.",
    "official_addon": "A sugared add-on is counted with the chain's own official number for it.",
    "unknown_not_counted": "There is no official number for this item, so Cairn says its carbs are unknown and counts nothing for it instead of asking the user for grams.",
    "multiple_of_one_main": "The order had more than one of the same main item, so Cairn asks how many were the user's instead of guessing.",
    "mixed_mains": "The order had two or more different main items, so Cairn asks which were the user's instead of guessing.",
    "learned_solo_context": "You've said these were all yours the last {n} times here.",
    "all_official": "Every item had an official carb number (or a named zero-carb rule), so Cairn states the total instead of asking.",
    "inform_with_unknown": "Cairn states the total for the items with official numbers and names the items it could not count, without asking for grams.",
    "under_skip_floor": "Every item had an official number (or a named zero-carb rule) and the total was under the skip floor, so Cairn sends nothing.",
}

class Decision(BaseModel):
    message_id: str
    decision: str                # "INFORM", "ASK" or "SKIP"
    est_carbs_g: float | None    # total for the whole order; None if any item is unknown (not counted)
    known_carbs_g: float         # sum of the parts we have official numbers for (what Cairn counted)
    questions: list[str]
    text: str
    notes: list[str] = []        # log lines, each starting with the item-level rule name applied
    rule: str = ""               # decision-level rule name (a key of RULES)
    reason: str = ""             # one plain sentence for that rule
    uncounted: list[str] = []    # items/add-ons with no official number; nothing was counted for them

def _unknown_line(what):
    return f"{what}: carbs unknown, nothing was counted for it."

def decide(order: Order, nutrition, item_map, mod_map, cfg: Config = Config(), history=(), user_id: str = "default") -> Decision:
    """history: this user's past answers (cairn.learned.Answer), used only to skip a mixed-mains question in a learned context."""
    chain = CHAIN_NAMES.get(order.chain, order.chain)
    when = order.local_time.strftime("%-m/%-d %-I:%M %p")
    questions, known, mains, notes, uncounted = [], 0.0, defaultdict(int), [], []
    parts = []
    def note(rule, text):
        notes.append(f"{rule}: {text}")
    for it in order.items:
        row = item_map.get((order.chain, it.name))
        key = row["nutrition_key"] if row else "UNKNOWN"
        role = row["role"] if row else ""
        if key == "MEAL":
            continue                                   # its components are listed separately (and counted as mains below)
        if role == "main":
            mains[it.name] += it.qty                   # standalone mains AND mains inside meals all count
        zero_drink = role in ("drink", "") and bool(ZERO_SUGAR.search(it.name))
        flavor_known = [m for m in it.modifiers if (mrow := mod_map.get((order.chain, m.text)))
                        and mrow["class"] == "known" and mrow["nutrition_key"] in nutrition]
        if key == "FLAVOR_CHOICE" and flavor_known:
            pass                                       # e.g. "Lg drink" + "diet coke": carbs come from the flavor line
        elif (key in ("UNKNOWN", "FLAVOR_CHOICE") or key not in nutrition) and zero_drink:
            parts.append(f"{it.qty}x {it.name} (zero-sugar drink rule)")
            note("zero_sugar_drink", f"\"{it.name}\" has no official {chain} number; counted as no carbs by RULE, not by a nutrition value")
        elif key in ("UNKNOWN", "FLAVOR_CHOICE") or key not in nutrition:
            uncounted.append(_unknown_line(f"\"{it.name}\""))
            note("unknown_not_counted", f"\"{it.name}\" has no official {chain} number; nothing counted for it")
        else:
            known += nutrition[key]["carbs_g"] * it.qty
            parts.append(f"{it.qty}x {it.name}")
        for m in it.modifiers:
            if zero_drink and (FRUIT_ADDON.search(m.text) or SUGAR_FREE_FLAVOR.search(m.text)):
                note("zero_sugar_drink_addon", f"\"{m.text}\" on \"{it.name}\" counted as 0 g by the user's rule (not a nutrition value)")
                continue
            mrow = mod_map.get((order.chain, m.text))
            cls = mrow["class"] if mrow else "unknown_could_matter"
            if cls == "known" and mrow["nutrition_key"] in nutrition:
                g = nutrition[mrow["nutrition_key"]]["carbs_g"] * m.count * it.qty
                known += g
                parts.append(f"{m.count * it.qty}x {m.text}")
                if m.action == "add" and role == "drink":
                    note("official_addon", f"\"{m.text}\" counted at {g:g} g from official {chain} nutrition ({mrow['nutrition_key']})")
            elif cls == "unknown_could_matter":
                bound = nutrition.get(mrow["nutrition_key"]) if mrow and mrow["nutrition_key"] else None
                if bound is None or bound["carbs_g"] * m.count * it.qty >= cfg.modifier_threshold_g:
                    uncounted.append(_unknown_line(f"\"{m.text}\" on \"{it.name}\""))
                    note("unknown_not_counted", f"\"{m.text}\" on \"{it.name}\": no official number for it as ordered; nothing counted")
    total_mains = sum(mains.values())
    rule = None
    if len(mains) == 1 and total_mains > 1:
        (name, n), = mains.items()
        questions.insert(0, f"Your order had {n}x {name}. How many were yours?"); rule = "multiple_of_one_main"
    elif len(mains) > 1 and cfg.ask_on_mixed_mains and learned_solo(history, order.chain, order.store, order.local_time, order.tz,
                                                                    user_id, cfg.learn_solo_after, cfg.time_bands):
        rule = "learned_solo_context"
        ctx = describe(context(order.chain, order.store, order.local_time, order.tz, cfg.time_bands))
        note("learned_solo_context", f"last {cfg.learn_solo_after} answers for {ctx} all said 'all mine'; no question")
    elif len(mains) > 1 and cfg.ask_on_mixed_mains:
        listed = " and ".join(f"{n}x {name}" for name, n in mains.items())
        questions.insert(0, f"Your order had {listed} ({total_mains} main items). How many were yours, and which?"); rule = "mixed_mains"
    est = None if uncounted else round(known, 1)
    common = dict(message_id=order.message_id, known_carbs_g=round(known, 1), notes=notes, uncounted=uncounted)
    tail = "".join(f"\nNot counted: {u}" for u in uncounted)
    if questions:
        body = "\n".join(f"{i}. {q}" for i, q in enumerate(questions, 1))
        text = f"{chain}, {when}: quick question{'s' if len(questions) > 1 else ''}.\n{body}{tail}"
        return Decision(decision="ASK", est_carbs_g=est, questions=questions, text=text, rule=rule, reason=RULES[rule], **common)
    if est is not None and est < cfg.skip_below_g and rule != "learned_solo_context":
        return Decision(decision="SKIP", est_carbs_g=est, questions=[], rule="under_skip_floor", reason=RULES["under_skip_floor"],
                        text=f"(no message: {chain} order at {when} is about {est:g} g carbs, under {cfg.skip_below_g:g} g)", **common)
    counted = ", ".join(parts) if parts else "nothing on this order"
    if rule == "learned_solo_context":
        text = (f"{chain}, {when}: {counted} is about {round(known, 1):g} g carbs, per official {chain} nutrition info. "
                f"Tell me if any of it wasn't yours.{tail}")
        return Decision(decision="INFORM", est_carbs_g=est, questions=[], text=text, rule=rule,
                        reason=RULES[rule].format(n=cfg.learn_solo_after), **common)
    if uncounted:
        text = (f"{chain}, {when}: {counted} is about {round(known, 1):g} g carbs, per official {chain} nutrition info. "
                f"Tell me if any of it wasn't yours.{tail}")
        rule = "inform_with_unknown"
    else:
        text = (f"{chain}, {when}: {counted} is about {est:g} g carbs, per official {chain} nutrition info. "
                f"Tell me if any of it wasn't yours.")
        rule = "all_official"
    return Decision(decision="INFORM", est_carbs_g=est, questions=[], text=text, rule=rule, reason=RULES[rule], **common)
