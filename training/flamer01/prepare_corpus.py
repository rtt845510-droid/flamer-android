"""Normalize plain-text corpus files and make deterministic train/validation splits."""
import argparse
import hashlib
from pathlib import Path

def normalize(text):
    return " ".join(text.replace(chr(0), " ").split())

def prepare(source, output, validation_fraction=0.05):
    if not 0 < validation_fraction < 1:
        raise ValueError("validation_fraction must be between 0 and 1")
    seen, rows = set(), []
    for path in sorted(source.rglob("*.txt")):
        for raw in path.read_text(encoding="utf-8", errors="replace").splitlines():
            line = normalize(raw)
            if len(line) < 20:
                continue
            digest = hashlib.sha256(line.casefold().encode("utf-8")).hexdigest()
            if digest not in seen:
                seen.add(digest)
                rows.append(line)
    if len(rows) < 2:
        raise ValueError("Need at least two unique text lines")
    rows.sort(key=lambda s: hashlib.sha256(s.encode("utf-8")).hexdigest())
    split = max(1, min(len(rows)-1, int(len(rows)*(1-validation_fraction))))
    output.mkdir(parents=True, exist_ok=True)
    (output/"train.txt").write_text(chr(10).join(rows[:split])+chr(10), encoding="utf-8")
    (output/"validation.txt").write_text(chr(10).join(rows[split:])+chr(10), encoding="utf-8")
    return split, len(rows)-split

if __name__ == "__main__":
    p=argparse.ArgumentParser()
    p.add_argument("--source",type=Path,required=True)
    p.add_argument("--output",type=Path,default=Path("data/processed"))
    p.add_argument("--validation-fraction",type=float,default=.05)
    a=p.parse_args()
    print("Prepared", *prepare(a.source,a.output,a.validation_fraction))
