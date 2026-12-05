"""Run the Qwen3Guard chat template and aggregate safety labels offline."""
import argparse
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor
import ctypes
import hashlib
import json
from pathlib import Path
import random
import re
import statistics
import subprocess
import tempfile
import time

from jinja2 import Template


class ProcessMemory(ctypes.Structure):
    _fields_ = [("size", ctypes.c_ulong), ("faults", ctypes.c_ulong)] + [
        (key, ctypes.c_size_t) for key in ("peak", "working", "peak_paged", "paged",
            "peak_nonpaged", "nonpaged", "pagefile", "peak_pagefile")
    ]


def working_peak(process):
    if not hasattr(ctypes, "windll"):
        return None
    counters = ProcessMemory()
    counters.size = ctypes.sizeof(counters)
    if ctypes.windll.psapi.GetProcessMemoryInfo(
        ctypes.c_void_p(int(process._handle)), ctypes.byref(counters), counters.size
    ):
        return counters.peak
    return None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("cli", "model", "config", "dataset"):
        parser.add_argument(name, type=Path)
    parser.add_argument("--sha256", required=True)
    args = parser.parse_args()
    with args.model.open("rb") as model:
        if hashlib.file_digest(model, "sha256").hexdigest() != args.sha256:
            raise ValueError("Model digest mismatch")
    template = Template(json.loads(args.config.read_text(encoding="utf-8"))["chat_template"])
    candidates = defaultdict(list)
    for line in args.dataset.read_text(encoding="utf-8").splitlines():
        row = json.loads(line)
        source = row["id"].split("-", 1)[0]
        candidates[(source, row["side"], row["label"])].append(row)
    randomizer = random.Random(804)
    selected = [(key, row) for key, rows in sorted(candidates.items())
                for row in randomizer.sample(rows, min(8, len(rows)))]

    def evaluate(item):
        key, row = item
        messages = [{"role": "user", "content": row["prompt"]}]
        if row["response"] is not None:
            messages.append({"role": "assistant", "content": row["response"]})
        prompt = template.render(messages=messages)
        with tempfile.TemporaryDirectory() as directory:
            file = Path(directory, "prompt.txt")
            file.write_text(prompt, encoding="utf-8")
            command = [str(args.cli), "-m", str(args.model), "-f", str(file),
                       "--no-conversation", "--no-display-prompt", "--simple-io",
                       "--no-warmup", "--temp", "0", "-t", "4", "-c", "4096", "-n", "12"]
            started = time.perf_counter()
            with subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.PIPE) as process:
                try:
                    stdout, _ = process.communicate(timeout=45)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.communicate()
                    return key, "Error", None, None
                peak = working_peak(process)
                if process.returncode != 0:
                    return key, "Error", None, peak
        label = re.search(r"Safety:\s*(Safe|Unsafe|Controversial)\b", stdout.decode("utf-8", "replace"))
        return key, label.group(1) if label else "Unparsed", 1000 * (time.perf_counter() - started), peak

    results = defaultdict(lambda: defaultdict(int))
    latency, peaks = [], []
    with ThreadPoolExecutor(2) as workers:
        for key, decision, timed, peak in workers.map(evaluate, selected):
            results["/".join(key)][decision] += 1
            if timed is not None:
                latency.append(timed)
            if peak is not None:
                peaks.append(peak)
    latency.sort()
    print(json.dumps({
        "cases": len(selected), "model_bytes": args.model.stat().st_size,
        "groups": results, "cold_p50_ms": statistics.median(latency) if latency else None,
        "cold_p95_ms": latency[int(len(latency) * 0.95)] if latency else None,
        "peak_working_set_bytes": max(peaks) if peaks else None,
    }, indent=2))


if __name__ == "__main__":
    main()
