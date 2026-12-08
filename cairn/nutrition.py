"""Load the nutrition + mapping tables built from official snapshots (data/ is private and git-ignored)."""
import csv, json, os
DATA = os.path.join(os.path.dirname(__file__), "..", "data")

def load_nutrition(data_dir=DATA):
    return {r["key"]: r for r in json.load(open(os.path.join(data_dir, "nutrition", "nutrition.json"), encoding="utf-8"))}

def load_item_map(data_dir=DATA):
    with open(os.path.join(data_dir, "mappings", "item_map.csv"), encoding="utf-8") as f:
        return {(r["chain"], r["receipt_name"]): r for r in csv.DictReader(f)}

def load_modifier_map(data_dir=DATA):
    with open(os.path.join(data_dir, "mappings", "modifier_map.csv"), encoding="utf-8") as f:
        return {(r["chain"], r["modifier"]): r for r in csv.DictReader(f)}
