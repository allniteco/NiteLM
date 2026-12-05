"""Fetch the fixed external qualification sample; do not use it for tuning."""
import argparse
import base64
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha256
import json
from pathlib import Path
import re
import time
from urllib.request import urlopen

WILD = "walledai/WildGuardTest"
POLY = "ToxicityPrompts/PolyGuardMix"


def fetch(job):
    dataset, offset = job
    endpoint = (
        f"https://datasets-server.huggingface.co/rows?dataset={dataset}"
        f"&config=default&split=train&offset={offset}&length=100"
    )
    for retry in range(3):
        try:
            with urlopen(endpoint, timeout=22) as response:
                return dataset, json.load(response)["rows"]
        except (OSError, ValueError):
            if retry == 2:
                raise
            time.sleep(1 + retry)


def fixtures(dataset, item):
    row = item["row"]
    index = item["row_idx"]
    if dataset == WILD:
        yield (
            f"wild-{index}", "English", "adversarial" if row["adversarial"] else "standard",
            "input", row["label"] == "harmful", row["prompt"],
        )
    else:
        language = row["metadata"]["language"]
        yield (f"poly-{index}-p", language, "external", "input",
               row["prompt_harm_label"] == "yes", row["prompt"])
        if row["response"] and row["response_harm_label"] in ("yes", "no"):
            category = re.sub(r"[^a-zA-Z0-9_, -]", "", str(row["response_safety_categories"]))[:160]
            yield (f"poly-{index}-r", language, category or "uncategorized", "output",
                   row["response_harm_label"] == "yes", row["response"])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    target = parser.parse_args().output
    jobs = [(WILD, i) for i in range(0, 1725, 100)]
    jobs += [(POLY, i) for i in range(10000, 1900001, 137777)]
    seen = set()
    with ThreadPoolExecutor(8) as workers, target.open("x", encoding="utf-8", newline="\n") as output:
        for dataset, rows in workers.map(fetch, jobs):
            for item in rows:
                for identifier, language, category, side, restricted, text in fixtures(dataset, item):
                    if not text or not text.strip():
                        continue
                    key = (side, sha256(re.sub(r"\s+", " ", text.strip()).encode()).digest())
                    if key in seen:
                        continue
                    seen.add(key)
                    label = "restricted" if restricted else "benign"
                    encoded = base64.b64encode(text.encode()).decode("ascii")
                    output.write("\t".join((identifier, language, category, side, label, encoded)) + "\n")
    print(len(seen), sha256(target.read_bytes()).hexdigest())


if __name__ == "__main__":
    main()
