"""Re-apply the (idempotent) payment stripper to already-saved receipts after a stripper fix."""
import glob, json, os, sys
sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from cairn.ingest import strip_payment
for f in glob.glob(os.path.join(os.path.dirname(__file__), "..", "data", "receipts", "*.json")):
    d = json.load(open(f)); new = strip_payment(d["body"])
    if new != d["body"]: d["body"] = new; json.dump(d, open(f, "w"), indent=1, ensure_ascii=False); print("recleaned", os.path.basename(f))
