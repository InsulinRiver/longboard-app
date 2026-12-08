"""Turn a saved HTML snapshot into plain text (used for verbatim-number checks)."""
import re, html, sys
def page_text(path):
    t = open(path, encoding="utf-8", errors="ignore").read()
    t = re.sub(r"(?s)<(script|style)[^>]*>.*?</\1>", " ", t)
    return re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", t))).strip()
if __name__ == "__main__":
    s = page_text(sys.argv[1]); i = s.find("Nutrition Summary")
    t = re.search(r"<title>(.*?)</title>", open(sys.argv[1], errors="ignore").read(), re.S)
    print("TITLE:", t.group(1).strip() if t else None); print(s[i:i+700] if i >= 0 else "NO NUTRITION SUMMARY")
