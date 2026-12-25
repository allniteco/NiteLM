"""Copies an AAR, replacing entries with local files, keeping entry order, timestamps and compression (deterministic).
Usage: repack_aar.py <in.aar> <out.aar> <entry>=<file> ..."""
import hashlib, sys, zipfile

src, dst, swaps = sys.argv[1], sys.argv[2], dict(a.split("=", 1) for a in sys.argv[3:])
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, "w") as zout:
    for info in zin.infolist():
        data = open(swaps.pop(info.filename), "rb").read() if info.filename in swaps else zin.read(info)
        zout.writestr(info, data, compress_type=info.compress_type)
assert not swaps, f"entries not found: {swaps}"
print(hashlib.sha256(open(dst, "rb").read()).hexdigest())
