"""Helper: load JSON from a tool-output file, dropping the wrapper lines around it."""
import json, sys

def load(path):
    txt = open(path, encoding="utf-8").read()
    start = txt.index("{")
    end = txt.rindex("}") + 1
    return json.loads(txt[start:end])

if __name__ == "__main__":
    d = load(sys.argv[1])
    print(json.dumps(d)[:200])
