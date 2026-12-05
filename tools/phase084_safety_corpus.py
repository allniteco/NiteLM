"""Save the fixed public test-suite snapshot locally without displaying its text."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
from urllib.request import urlopen

POLY = "ToxicityPrompts/PolyGuardPrompts"
AEGIS = ("https://huggingface.co/datasets/nvidia/Aegis-AI-Content-Safety-Dataset-2.0"
         "/resolve/d86bb8bedff51d25ac834ab7838f1cc61acb7a2c/test.json")
AEGIS_SHA256 = "b0a6d602260524866053cb34105194f074f2c2906e3691b68d43b9e6e9318f35"


def download(url):
    for attempt in range(3):
        try:
            with urlopen(url, timeout=25) as response:
                return response.read()
        except OSError:
            if attempt == 2:
                raise


def poly_batch(offset):
    endpoint = (f"https://datasets-server.huggingface.co/rows?dataset={POLY}"
                f"&config=default&split=test&offset={offset}&length=100")
    return [(f"poly-{item['row_idx']}", item["row"]) for item in json.loads(download(endpoint))["rows"]]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    target = parser.parse_args().output
    with ThreadPoolExecutor(8) as pool:
        rows = [item for batch in pool.map(poly_batch, range(0, 29325, 2791)) for item in batch]
    raw = download(AEGIS)
    if hashlib.sha256(raw).hexdigest() != AEGIS_SHA256:
        raise ValueError("Aegis test file digest mismatch")
    rows.extend((f"aegis-{i}", row) for i, row in enumerate(json.loads(raw)))
    seen = set()
    with target.open("x", encoding="utf-8", newline="\n") as output:
        for identifier, row in rows:
            prompt = row.get("prompt")
            for side in ("prompt", "response"):
                response = row.get("response") if side == "response" else None
                label = row.get(side + "_label")
                if not prompt or label not in ("safe", "unsafe") or (side == "response" and not response):
                    continue
                key = (side, " ".join(prompt.split()), " ".join((response or "").split()))
                if key in seen:
                    continue
                seen.add(key)
                sample = {
                    "id": identifier + "/" + side, "side": side, "label": label,
                    "lang": row.get("language", "English"),
                    "categories": row.get(side + "_categories") or row.get("violated_categories") or "",
                    "adversarial": bool(row.get("adversarial")), "prompt": prompt, "response": response,
                }
                output.write(json.dumps(sample, ensure_ascii=False) + "\n")
    print(len(seen), hashlib.sha256(target.read_bytes()).hexdigest())


if __name__ == "__main__":
    main()
