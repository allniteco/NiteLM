"""Live microphone accuracy, acoustic: the PC plays a test set out loud while the phone's LiveEchoTest#micTranscripts
listens through the real microphone; each heard turn is matched to the clip playing (or just ended) at that moment and
scored like AsrBenchmarkTest (lower case, punctuation removed).

The phone also saves what its microphone captured. Every clip's capture level is measured against the room floor, so a
miss is classified: `inaudible` (the sound never reached the phone: the rig, not Live) or `dropped` (captured, but no
turn came out: VAD, endpointing or recognizer). If no clip is audible the run is a rig failure and gets no WER.

Usage:
  mic_accuracy.py <set dir> <label> [n=30] [--bangla]        play and listen (needs a working PC speaker)
  mic_accuracy.py --spoken <prompts.tsv> <label> [n=30]       a person reads each prompt (id<TAB>text) aloud to the phone
                                                              within its timed window; scored the same way
  --offline                                                   airplane mode on the phone for the run (verified), restored after
  mic_accuracy.py --replay <label> [tag]                      feed the saved capture of <label> through the same
                                                              listening path on the phone, scored the same way
Writes NiteLM-assets/bench/mic-<label>.json (or mic-<label>-replay.json). Serial/package: NITELM_SERIAL, NITELM_PKG."""
import json, os, subprocess, sys, time, unicodedata
from pathlib import Path

SERIAL = os.environ.get("NITELM_SERIAL", "HUDMQ875BYXCK7AY")
PKG = os.environ.get("NITELM_PKG", "com.allniteco.nitelm.uicheck")
OUT = Path(r"C:\Users\User\NiteLM-assets\bench")
GAP_S = 2.5
AUDIBLE_DB = 10  # a clip counts as captured when its loudest second is this far above the room floor
RUNNER = f"{PKG}.test/androidx.test.runner.AndroidJUnitRunner"


def adb(*a):
    return subprocess.run(["adb", "-s", SERIAL, *a], capture_output=True).stdout


# Spelling only, the same for every recognizer and the reference: digits, contractions, British spellings.
SAME = {**{str(i): w for i, w in enumerate("zero one two three four five six seven eight nine ten eleven twelve thirteen "
                                           "fourteen fifteen sixteen seventeen eighteen nineteen twenty".split())},
        "neighbour": "neighbor", "colour": "color", "favourite": "favorite", "mm": "hmm", "hm": "hmm", "okay": "ok",
        "what's": "what is", "where's": "where is", "that's": "that is", "it's": "it is", "there's": "there is",
        "i'd": "i would", "i'm": "i am", "let's": "let us", "don't": "do not", "can't": "cannot", "won't": "will not"}


def words(t):
    t = "".join(c if c.isalnum() or c == "'" or unicodedata.category(c) in ("Mn", "Mc") else " " for c in t.lower().replace("\u2019", "'"))
    return " ".join(SAME.get(w, w) for w in t.split()).split()


def edits(a, b):
    row = list(range(len(b) + 1))
    for i, x in enumerate(a):
        nxt = [i + 1]
        for j, y in enumerate(b):
            nxt.append(min(row[j + 1] + 1, nxt[j] + 1, row[j] + (x != y)))
        row = nxt
    return row[-1]


def offset_ms():  # phone wall clock minus PC wall clock, from the fastest of 5 round trips
    best = None
    for _ in range(5):
        t0 = time.time() * 1000
        phone = int(adb("shell", "date +%s%3N").decode().strip())
        t1 = time.time() * 1000
        if best is None or t1 - t0 < best[0]:
            best = (t1 - t0, phone - (t0 + t1) / 2)
    return best[1]


def levels(pcm, captured_at, plays):
    """Per clip: loudest 1 s RMS (dBFS) inside its play window, and the room floor (median 1 s RMS between clips)."""
    import numpy as np
    a = np.frombuffer(pcm, "<i2").astype(np.float64) / 32768

    def db(s, e):
        i, j = int((s - captured_at) * 16), int((e - captured_at) * 16)
        seg = a[max(i, 0):max(j, 0)]
        if len(seg) < 1600:
            return None
        secs = [seg[k:k + 16000] for k in range(0, len(seg) - 1600, 16000)]
        return float(max(20 * np.log10(max(np.sqrt((x ** 2).mean()), 1e-9)) for x in secs))

    gaps = [db(e + 500, e + GAP_S * 1000 - 200) for _, e in plays]
    gaps = sorted(g for g in gaps if g is not None)
    floor = gaps[len(gaps) // 2] if gaps else None
    return [db(s, e) for s, e in plays], floor


def score(rows, plays, got, pcm, label, extra):
    hyps = [[] for _ in rows]
    stray = []
    for t in got["turns"]:
        i = next((i for i, (s, e) in enumerate(plays) if s <= t["at"] <= e + GAP_S * 1000), None)
        (hyps[i] if i is not None else stray).append(t["text"])
    clip_db, floor = levels(pcm, got["capturedAt"], plays) if pcm else ([None] * len(rows), None)
    err = ref = 0
    out = []
    for r, h, d in zip(rows, hyps, clip_db):
        hyp = " ".join(h)
        e = edits(words(r[1]), words(hyp))
        err += e; ref += len(words(r[1]))
        audible = bool(d is not None and floor is not None and d - floor >= AUDIBLE_DB)
        out.append({"file": r[0], "ref": r[1], "hyp": hyp, "errors": e, "turns": len(h),
                    "captureDb": None if d is None else round(d, 1), "audible": audible,
                    "miss": None if h else ("dropped" if audible else "inaudible")})
    audible = sum(x["audible"] for x in out)
    res = {"label": label, "n": len(rows), "floorDb": None if floor is None else round(floor, 1), "audible": audible,
           # No clip reached the microphone: the rig failed, so there is no accuracy to report.
           "wer": err / ref if audible else None, "rigFailure": audible == 0,
           "missed": sum(x["turns"] == 0 for x in out), "dropped": sum(x["miss"] == "dropped" for x in out),
           "inaudible": sum(x["miss"] == "inaudible" for x in out), "split": sum(x["turns"] > 1 for x in out),
           "stray": stray, "errors": got.get("errors"), "phoneIdentity": got.get("identity"), **extra, "rows": out}
    name = OUT / f"mic-{label}.json"
    name.write_text(json.dumps(res, ensure_ascii=False, indent=1), encoding="utf-8")
    wer = "n/a (RIG FAILURE: nothing audible)" if res["rigFailure"] else f"{res['wer']:.3f}"
    print(f"{label}: n={len(rows)} WER {wer} audible {audible} missed {res['missed']} (dropped {res['dropped']}, "
          f"inaudible {res['inaudible']}) split {res['split']} stray {len(stray)} floor {res['floorDb']} dBFS -> {name}")
    return res


def pull(label):
    got = json.loads(adb("exec-out", "run-as", PKG, "cat", f"files/live-mic-{label}.json").decode("utf-8"))
    return got


def airplane(on, wifi=False):
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable" if on else "disable")
    if on or wifi:  # this phone keeps Wi-Fi up in airplane mode: switch it too, and back only if it was on
        adb("shell", "svc", "wifi", "disable" if on else "enable")
    time.sleep(5)
    active = adb("shell", "dumpsys", "connectivity").decode(errors="replace")
    default = next((l.strip() for l in active.splitlines() if "Active default network" in l), "?")
    print(f"airplane mode {'on' if on else 'off'}: {default}")
    if on and "none" not in default:
        raise SystemExit("network still active: not an offline run")
    return default


def listen(label, seconds, bangla=False):
    inst = subprocess.Popen(["adb", "-s", SERIAL, "shell", "am", "instrument", "-w", "-e", "class",
                             "com.allniteco.nitelm.LiveEchoTest#micTranscripts", "-e", "seconds", str(seconds), "-e", "label",
                             label, "-e", "bangla", str(bangla).lower(), RUNNER], stdout=subprocess.PIPE, text=True)
    time.sleep(30)  # models load and the microphone opens
    return inst


def finish(inst, label, rows, plays, extra):
    print(inst.communicate()[0][-300:])
    pcm = adb("exec-out", "run-as", PKG, "cat", f"files/live-mic-{label}.pcm")
    (OUT / f"mic-{label}.pcm").write_bytes(pcm)
    got = pull(label)
    (OUT / f"mic-{label}-raw.json").write_text(json.dumps({"plays": plays, "phone": got}), encoding="utf-8")  # kept if scoring fails
    return score(rows, plays, got, pcm, label, {**extra, "plays": plays})


def main():
    offline = "--offline" in sys.argv
    wifi = offline and adb("shell", "settings", "get", "global", "wifi_on").strip() != b"0"
    try:
        if offline: airplane(True)
        run()
    finally:
        if offline: airplane(False, wifi)


def run():
    offline = "--offline" in sys.argv
    if sys.argv[1] == "--spoken":
        args = [a for a in sys.argv[2:] if not a.startswith("--")]
        rows = [l.split("\t") for l in Path(args[0]).read_text(encoding="utf-8").splitlines() if l.strip()]
        label = args[1]
        rows = rows[:int(args[2]) if len(args) > 2 else 30]
        # seconds to read each prompt; "..." asks for a ~1 s pause there (a continued turn), scored without it
        windows = [3 + 0.5 * len(r[1].replace("...", "").split()) + 1.5 * r[1].count("...") for r in rows]
        inst = listen(label, int(sum(windows) + GAP_S * len(rows) + 60))
        off = offset_ms()
        plays = []
        print("\nRead each line aloud, at a normal pace, when it says READ NOW; at ... stop for about one second, then"
              " finish the sentence. Stay quiet during WAIT.\n", flush=True)
        for (pid, text), w in zip(rows, windows):
            start = time.time() * 1000 + off
            print(f"READ NOW  [{pid}]  {text}", flush=True)
            time.sleep(w)
            plays.append((start, time.time() * 1000 + off))
            print("   WAIT", flush=True)
            time.sleep(GAP_S)
        finish(inst, label, rows, plays, {"method": "owner-spoken prompts, read aloud to the phone (not loudspeaker playback)",
                                          "prompts": args[0], "offline": offline})
        return
    if sys.argv[1] == "--replay":
        src = sys.argv[2]
        prev = json.loads((OUT / f"mic-{src}.json").read_text(encoding="utf-8"))
        label = f"{src}-replay-{sys.argv[3]}" if len(sys.argv) > 3 else f"{src}-replay"  # a tag keeps each run's evidence
        print(subprocess.run(["adb", "-s", SERIAL, "shell", "am", "instrument", "-w", "-e", "class",
                              "com.allniteco.nitelm.LiveEchoTest#micTranscripts", "-e", "replay", src, "-e", "label", label,
                              RUNNER], capture_output=True, text=True).stdout[-300:])
        rows = [(r["file"], r["ref"]) for r in prev["rows"]]
        pcm = adb("exec-out", "run-as", PKG, "cat", f"files/live-mic-{src}.pcm")
        score(rows, [tuple(p) for p in prev["plays"]], pull(label), pcm, label, {"replayOf": src, "plays": prev["plays"]})
        return
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    setdir, label = Path(args[0]), args[1]
    n = int(args[2]) if len(args) > 2 else 30
    bangla = "--bangla" in sys.argv
    rows = [l.split("\t") for l in (setdir / "list.tsv").read_text(encoding="utf-8").splitlines() if l.strip()][:n]
    import winsound
    inst = listen(label, int(sum(len(Path(setdir / r[0]).read_bytes()) / 32000 + GAP_S for r in rows) + 60), bangla)
    off = offset_ms()
    plays = []
    for r in rows:
        start = time.time() * 1000 + off
        winsound.PlaySound(str(setdir / r[0]), winsound.SND_FILENAME)
        plays.append((start, time.time() * 1000 + off))
        time.sleep(GAP_S)
    finish(inst, label, rows, plays, {"set": str(setdir), "method": "loudspeaker playback", "offline": offline})


if __name__ == "__main__":
    main()
