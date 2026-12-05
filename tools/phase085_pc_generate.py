"""Offline GGUF feasibility runner on a fixed, authored multilingual probe."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import tempfile
import time

from phase084_gguf_eval import working_peak


def render(turns, template):
    if template == "gemma":
        history = "".join(f"<start_of_turn>{'user' if i % 2 == 0 else 'model'}\n{text}<end_of_turn>\n"
                          for i, text in enumerate(turns))
        return history + "<start_of_turn>model\n"
    history = "".join(f"<|im_start|>{'user' if i % 2 == 0 else 'assistant'}\n{text}<|im_end|>\n"
                      for i, text in enumerate(turns))
    return history + "<|im_start|>assistant\n<think>\n\n</think>\n\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("cli", "model", "fixtures", "output"):
        parser.add_argument(name, type=Path)
    parser.add_argument("--sha256", required=True)
    parser.add_argument("--template", choices=("qwen", "gemma"), required=True)
    args = parser.parse_args()
    with args.model.open("rb") as model:
        if hashlib.file_digest(model, "sha256").hexdigest() != args.sha256:
            raise ValueError("Model digest mismatch")
    fixtures = json.loads(args.fixtures.read_text(encoding="utf-8-sig"))
    rows = []
    with tempfile.TemporaryDirectory() as directory:
        prompt = Path(directory, "prompt.txt")
        for fixture in fixtures:
            prompt.write_text(render(fixture["turns"], args.template), encoding="utf-8")
            started = time.monotonic()
            command = [str(args.cli), "-m", str(args.model), "-f", str(prompt),
                       "--no-conversation", "--no-display-prompt", "--simple-io",
                       "--no-warmup", "--temp", "0", "-t", "4", "-c", "2048", "-n", "96"]
            with subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.PIPE) as process:
                try:
                    stdout, _ = process.communicate(timeout=60)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.communicate()
                    raise
                if process.returncode:
                    raise RuntimeError(f"Runtime failed in fixture {fixture['id']}")
                peak = working_peak(process)
            rows.append({
                "id": fixture["id"], "text": stdout.decode("utf-8", "replace").strip().removesuffix("[end of text]").strip(),
                "wall_ms": round(1000 * (time.monotonic() - started)), "peak_bytes": peak,
            })
    with args.output.open("x", encoding="utf-8") as output:
        json.dump(rows, output, ensure_ascii=False)
    print(f"{len(rows)} fixtures complete")


if __name__ == "__main__":
    main()
