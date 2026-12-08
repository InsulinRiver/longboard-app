"""Ingest tool-output files (read_email results) into data/receipts/, card data stripped."""
import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from tools.unwrap import load
from cairn.ingest import save_receipt

for p in sys.argv[1:]:
    msg = load(p)
    out = save_receipt(msg)
    print(out.name, len(out.read_text()))
