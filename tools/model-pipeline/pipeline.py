import argparse
import hashlib
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path
from urllib.parse import urlsplit
from urllib.request import urlopen

CANDIDATES = json.loads(Path(__file__).with_name("candidates.json").read_text("utf-8"))
HASH = re.compile(r"[0-9a-f]{64}")
TEXT_FIELDS = {
    "family", "name", "publisher", "quantizer", "architecture", "format",
    "quantization", "license", "license_url", "repository", "revision",
    "runtime", "minimum_runtime", "download_url", "channel", "version",
    "approval_reference", "status",
}
LIST_FIELDS = {"capabilities", "validated_hardware", "limitations"}


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"Duplicate JSON key: {key}")
        result[key] = value
    return result


def parse(data):
    return json.loads(data, object_pairs_hook=unique_object)


def canonical(value):
    return json.dumps(value, sort_keys=True, ensure_ascii=False,
                      allow_nan=False, separators=(",", ":")).encode("utf-8")


def https(value):
    url = urlsplit(value)
    if (url.scheme != "https" or not url.hostname or url.username is not None
            or url.password is not None or url.fragment or url.query):
        raise ValueError("Expected credential-free HTTPS URL without query or fragment")
    return url


def validate(registry, minimum=0):
    if set(registry) != {"schema", "sequence", "key_id", "models"}:
        raise ValueError("Unknown or missing registry fields")
    if type(registry["schema"]) is not int or registry["schema"] != 1:
        raise ValueError("Unsupported registry schema")
    if type(registry["sequence"]) is not int or registry["sequence"] < max(1, minimum):
        raise ValueError("Registry rollback or invalid sequence")
    if not re.fullmatch(r"[a-zA-Z0-9_-]{1,64}", registry["key_id"]):
        raise ValueError("Invalid key identifier")
    if not isinstance(registry["models"], list) or len(registry["models"]) > 512:
        raise ValueError("Invalid registry model list")
    seen = set()
    for entry in registry["models"]:
        if set(entry) != TEXT_FIELDS | LIST_FIELDS | {
            "id", "sha256", "size", "parameters", "active_parameters",
            "recommended_context", "revoked",
        }:
            raise ValueError("Unknown or missing model fields")
        for field in TEXT_FIELDS:
            if not isinstance(entry[field], str) or not 0 < len(entry[field]) <= 512:
                raise ValueError(f"Invalid {field}")
        for field in LIST_FIELDS:
            value = entry[field]
            if not isinstance(value, list) or len(value) > 64 or any(
                not isinstance(item, str) or not 0 < len(item) <= 512 for item in value
            ):
                raise ValueError(f"Invalid {field}")
        if not entry["validated_hardware"]:
            raise ValueError("Catalog models need validated hardware evidence")
        digest = entry["sha256"]
        if not isinstance(digest, str) or not HASH.fullmatch(digest):
            raise ValueError("Invalid SHA-256")
        if entry["id"] != f"sha256:{digest}" or entry["id"] in seen:
            raise ValueError("Invalid or duplicate artifact ID")
        seen.add(entry["id"])
        for field in ("size", "parameters", "recommended_context"):
            if type(entry[field]) is not int or entry[field] <= 0:
                raise ValueError(f"Invalid {field}")
        active = entry["active_parameters"]
        if active is not None and (type(active) is not int or not 0 < active <= entry["parameters"]):
            raise ValueError("Invalid active parameter count")
        if (type(entry["revoked"]) is not bool or entry["format"] != "GGUF"
                or not re.fullmatch(r"[0-9a-f]{40}", entry["revision"])):
            raise ValueError("Invalid format, revision, or revocation")
        if entry["status"] not in {"staged", "approved", "revoked"} or entry["revoked"] != (entry["status"] == "revoked"):
            raise ValueError("Inconsistent publication status")
        https(entry["license_url"])
        url = https(entry["download_url"])
        if url.path != f"/artifacts/{digest}.gguf":
            raise ValueError("Download URL must use the content-addressed path")
    return registry


def check_artifact(file, size, digest):
    if file.stat().st_size != size:
        raise ValueError("Artifact size mismatch")
    with file.open("rb") as source:
        if source.read(4) != b"GGUF":
            raise ValueError("Missing GGUF header")
        source.seek(0)
        if hashlib.file_digest(source, "sha256").hexdigest() != digest:
            raise ValueError("Artifact SHA-256 mismatch")


def upstream_metadata(candidate):
    repo, revision, filename, size, digest = CANDIDATES[candidate]
    api = f"https://huggingface.co/api/models/{repo}/revision/{revision}?blobs=true"
    with urlopen(api, timeout=30) as response:
        data = response.read(1024 * 1024 + 1)
    if len(data) > 1024 * 1024:
        raise ValueError("Upstream metadata exceeds size limit")
    metadata = parse(data)
    file = next((item for item in metadata["siblings"] if item["rfilename"] == filename), None)
    if (metadata["sha"] != revision or file is None or file.get("size") != size
            or file.get("lfs", {}).get("sha256") != digest):
        raise ValueError("Upstream revision or artifact metadata differs from the allowlist")
    if metadata.get("cardData", {}).get("license") != "apache-2.0":
        raise ValueError("Upstream license metadata differs from the reviewed model card")
    return {"repository": repo, "revision": revision, "filename": filename, "size": size, "sha256": digest,
            "license": "apache-2.0"}


def acquire(args):
    repo, revision, filename, size, digest = CANDIDATES[args.candidate]
    destination = args.directory.resolve()
    project = Path(__file__).resolve().parents[2]
    if destination == project or destination.is_relative_to(project):
        raise ValueError("Model storage must be outside the repository")
    destination.mkdir(parents=True, exist_ok=True)
    final = destination / filename
    part = destination / f"{filename}.part"
    if not final.exists():
        remaining = max(0, size - (part.stat().st_size if part.exists() else 0))
        if shutil.disk_usage(destination).free < remaining + 64 * 1024 * 1024:
            raise ValueError("Insufficient free disk space")
        if not part.exists() or part.stat().st_size < size:
            subprocess.run([
                "curl", "--fail", "--location", "--max-redirs", "6",
                "--proto", "=https", "--proto-redir", "=https",
                "--continue-at", "-", "--retry", "2", "--connect-timeout", "20",
                "--speed-limit", "1024", "--speed-time", "30", "--max-filesize", str(size),
                "--progress-bar", "--show-error",
                "--output", str(part), f"https://huggingface.co/{repo}/resolve/{revision}/{filename}",
            ], check=True)
        check_artifact(part, size, digest)
        part.rename(final)
    else:
        check_artifact(final, size, digest)
    return {"repository": repo, "revision": revision, "file": str(final), "size": size, "sha256": digest}


def checked_bytes(file, minimum):
    if file.stat().st_size > 1024 * 1024:
        raise ValueError("Registry exceeds size limit")
    data = file.read_bytes()
    registry = validate(parse(data), minimum)
    if canonical(registry) != data:
        raise ValueError("Registry is not canonical")
    return registry


def openssl(args, command, payload, signature):
    operation = [args.openssl, "pkeyutl", command, "-rawin", "-inkey", str(args.key), "-in", str(payload)]
    operation += ["-out", str(signature)] if command == "-sign" else ["-pubin", "-sigfile", str(signature)]
    subprocess.run(operation, check=True, capture_output=True)


def r2_plan(args, registry):
    if not re.fullmatch(r"[0-9a-f]{32}", args.account_id):
        raise ValueError("Invalid R2 account ID")
    if not re.fullmatch(r"[a-z0-9][a-z0-9-]{1,61}[a-z0-9]", args.bucket):
        raise ValueError("Invalid R2 bucket name")
    entry = next((item for item in registry["models"] if item["id"] == args.artifact_id), None)
    if entry is None or entry["revoked"]:
        raise ValueError("Artifact is missing or revoked")
    if args.action == "publish" and (entry["status"] != "approved" or entry["approval_reference"] != args.approval):
        raise ValueError("Production distribution requires the signed approval reference")
    check_artifact(args.file, entry["size"], entry["sha256"])
    uri = f"s3://{args.bucket}/artifacts/{entry['sha256']}.gguf"
    return {
        "action": args.action,
        "size": entry["size"],
        "sha256": entry["sha256"],
        "command": [
            "aws", "s3", "cp", str(args.file.resolve()), uri,
            "--endpoint-url", f"https://{args.account_id}.r2.cloudflarestorage.com",
            "--region", "auto", "--storage-class", "STANDARD",
            "--content-type", "application/octet-stream", "--only-show-errors",
        ],
    }


def run(args):
    if args.command == "upstream":
        return upstream_metadata(args.candidate)
    if args.command == "acquire":
        return acquire(args)
    if args.command == "canonicalize":
        value = validate(parse(args.input.read_bytes()))
        with args.output.open("xb") as output:
            output.write(canonical(value))
        return {"sequence": value["sequence"]}
    if args.command == "sign":
        project = Path(__file__).resolve().parents[2]
        if args.key.resolve().is_relative_to(project):
            raise ValueError("Keep the private signing key outside the repository")
        value = checked_bytes(args.input, 0)
        with tempfile.TemporaryDirectory() as work:
            sig = Path(work) / "registry.sig"
            payload = Path(work) / "registry.json"
            payload.write_bytes(canonical(value))
            openssl(args, "-sign", payload, sig)
            if sig.stat().st_size != 64:
                raise ValueError("Expected Ed25519 signature")
            with args.signature.open("xb") as output:
                output.write(sig.read_bytes())
        return {"sequence": value["sequence"]}
    value = checked_bytes(args.input, args.minimum_sequence)
    if args.signature.stat().st_size != 64:
        raise ValueError("Expected Ed25519 signature")
    with tempfile.TemporaryDirectory() as work:
        payload = Path(work) / "registry.json"
        payload.write_bytes(canonical(value))
        openssl(args, "-verify", payload, args.signature)
    if value["key_id"] != args.key_id:
        raise ValueError("Registry key ID does not match the trusted key")
    if args.command == "r2-plan":
        return r2_plan(args, value)
    return {"sequence": value["sequence"], "models": len(value["models"])}


def main():
    parser = argparse.ArgumentParser()
    commands = parser.add_subparsers(dest="command", required=True)
    upstream = commands.add_parser("upstream")
    upstream.add_argument("candidate", choices=CANDIDATES)
    download = commands.add_parser("acquire")
    download.add_argument("candidate", choices=CANDIDATES)
    download.add_argument("directory", type=Path)
    normalize = commands.add_parser("canonicalize")
    normalize.add_argument("input", type=Path)
    normalize.add_argument("output", type=Path)
    for command in ("sign", "verify", "r2-plan"):
        item = commands.add_parser(command)
        item.add_argument("input", type=Path)
        item.add_argument("signature", type=Path)
        item.add_argument("--key", type=Path, required=True)
        item.add_argument("--openssl", default="openssl")
        if command != "sign":
            item.add_argument("--minimum-sequence", type=int, default=1)
            item.add_argument("--key-id", required=True)
        if command == "r2-plan":
            item.add_argument("--action", choices=("stage", "publish"), required=True)
            item.add_argument("--account-id", required=True)
            item.add_argument("--bucket", required=True)
            item.add_argument("--artifact-id", required=True)
            item.add_argument("--file", type=Path, required=True)
            item.add_argument("--approval")
    args = parser.parse_args()
    try:
        print(json.dumps({"ok": True, **run(args)}))
    except (OSError, ValueError, TypeError, subprocess.SubprocessError) as error:
        detail = "External command failed" if isinstance(error, subprocess.SubprocessError) else str(error)
        print(json.dumps({"ok": False, "error": detail}), file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
