"""Read-only preflight for a NiteScan v1 backup. Prints counts and a digest."""

import argparse
import hashlib
import json
import re
import stat
import zipfile
from pathlib import Path


MANIFEST = "nitescan_manifest.json"
DIRECTORIES = {
    "documents", "document_originals", "document_masters", "document_versions",
    "restored_documents",
}
MIB = 1024 * 1024


def safe_path(name):
    parts = name.rstrip("/").split("/")
    if "\\" in name or ":" in name or any(part in {"", ".", ".."} for part in parts):
        raise ValueError("Unsafe backup path")
    return "/".join(parts)


def verify(path):
    with zipfile.ZipFile(path) as archive:
        entries = archive.infolist()
        if len(entries) > 10_000 or sum(entry.file_size for entry in entries) > 2048 * MIB:
            raise ValueError("Backup exceeds NiteScan restore limits")
        names = set()
        files = set()
        for entry in entries:
            name = safe_path(entry.filename)
            if name in names or stat.S_ISLNK(entry.external_attr >> 16):
                raise ValueError("Duplicate backup entry or symbolic link")
            names.add(name)
            if name != MANIFEST and name.split("/")[0] not in DIRECTORIES:
                raise ValueError("Unexpected backup entry")
            if entry.file_size > (16 if name == MANIFEST else 128) * MIB:
                raise ValueError("Backup entry exceeds NiteScan restore limits")
            if not entry.is_dir():
                files.add(name)
        if MANIFEST not in files:
            raise ValueError("Missing NiteScan manifest")
        payload = json.loads(archive.read(MANIFEST))
        if not isinstance(payload, dict) or payload.get("packageName") != "com.allniteco.nitescan" or payload.get("formatVersion") != 1:
            raise ValueError("Unexpected package or backup schema")
        root = payload.get("sourceFilesDir", "")
        if not isinstance(root, str) or not root.startswith("/") or not root.endswith("/files"):
            raise ValueError("Invalid source root")
        documents = json.loads(payload.get("documents", "[]"))
        collaboration = json.loads(payload.get("collaboration", "[]"))
        if not isinstance(documents, list) or not isinstance(collaboration, list):
            raise ValueError("Invalid document or collaboration index")
        for document in documents:
            if not isinstance(document, dict) or not re.fullmatch(r"[A-Za-z0-9_-]{1,128}", str(document.get("id", ""))):
                raise ValueError("Invalid document identifier")
            paths = [document[key] for key in ("imagePath", "originalImagePath", "colorMasterPath") if document.get(key)]
            for key in ("pageImagePaths", "pageOriginalPaths", "pageColorMasterPaths"):
                if key in document:
                    if not isinstance(document[key], list):
                        raise ValueError("Invalid document page index")
                    paths.extend(document[key])
            for value in paths:
                if not isinstance(value, str) or not value.startswith(root + "/"):
                    raise ValueError("Document references a path outside the legacy sandbox")
                if safe_path(value[len(root) + 1:]) not in files:
                    raise ValueError("Document references missing backup media")
        if archive.testzip() is not None:
            raise ValueError("Backup CRC failed")
    with path.open("rb") as source:
        digest = hashlib.file_digest(source, "sha256").hexdigest()
    return {"documents": len(documents), "collaboration_records": len(collaboration),
            "media_files": len(files) - 1, "sha256": digest}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("backup", type=Path)
    arguments = parser.parse_args()
    try:
        print(json.dumps(verify(arguments.backup)))
    except (OSError, ValueError, TypeError, RuntimeError, zipfile.BadZipFile) as error:
        message = str(error) if type(error) is ValueError else type(error).__name__
        parser.exit(1, f"Backup preflight failed: {message}\n")


if __name__ == "__main__":
    main()
