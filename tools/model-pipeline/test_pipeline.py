import copy
import hashlib
import os
import subprocess
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace

import pipeline


class RegistryTest(unittest.TestCase):
    def setUp(self):
        self.registry = {"schema": 1, "sequence": 5, "key_id": "test", "models": []}

    def test_duplicate_keys_are_rejected(self):
        with self.assertRaises(ValueError):
            pipeline.parse(b'{"sequence":1,"sequence":2}')

    def test_sequence_floor_and_unknown_fields(self):
        with self.assertRaisesRegex(ValueError, "rollback"):
            pipeline.validate(self.registry, 6)
        invalid = copy.copy(self.registry)
        invalid["extra"] = True
        with self.assertRaisesRegex(ValueError, "Unknown"):
            pipeline.validate(invalid)

    def test_credentials_and_insecure_urls_are_rejected(self):
        for url in ("http://example.org/x", "https://user@example.org/x", "https://example.org/x?token=test"):
            with self.subTest(url=url), self.assertRaises(ValueError):
                pipeline.https(url)

    def test_r2_production_plan_requires_approval_and_exact_artifact(self):
        with tempfile.TemporaryDirectory() as directory:
            artifact = Path(directory) / "fixture.gguf"
            artifact.write_bytes(b"GGUF fixture")
            digest = hashlib.sha256(artifact.read_bytes()).hexdigest()
            entry = dict.fromkeys(pipeline.TEXT_FIELDS, "fixture")
            entry.update(
                id=f"sha256:{digest}", sha256=digest, size=artifact.stat().st_size,
                parameters=1, active_parameters=None, recommended_context=512,
                format="GGUF", revision="a" * 40, revoked=False, status="approved",
                license_url="https://licenses.example.org/license",
                download_url=f"https://models.example.org/artifacts/{digest}.gguf",
                capabilities=["text"], validated_hardware=["fixture"], limitations=[],
            )
            catalog = pipeline.validate({**self.registry, "models": [entry]})
            args = SimpleNamespace(account_id="b" * 32, bucket="fixture-bucket", artifact_id=entry["id"],
                                   file=artifact, action="publish", approval="wrong")
            with self.assertRaisesRegex(ValueError, "approval"):
                pipeline.r2_plan(args, catalog)
            args.approval = entry["approval_reference"]
            self.assertEqual(pipeline.r2_plan(args, catalog)["sha256"], digest)
            artifact.write_bytes(b"GGUF invalid")
            with self.assertRaisesRegex(ValueError, "SHA-256"):
                pipeline.r2_plan(args, catalog)

    def test_ed25519_tampering_and_untrusted_key(self):
        openssl = os.environ.get("NITELM_OPENSSL", "openssl")
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            private = root / "private.pem"
            public = root / "public.pem"
            wrong_private = root / "wrong-private.pem"
            wrong_public = root / "wrong-public.pem"
            payload = root / "registry.json"
            signature = root / "registry.sig"
            for secret, visible in ((private, public), (wrong_private, wrong_public)):
                subprocess.run([openssl, "genpkey", "-algorithm", "ED25519", "-out", str(secret)], check=True)
                subprocess.run([openssl, "pkey", "-in", str(secret), "-pubout", "-out", str(visible)], check=True)
            payload.write_bytes(pipeline.canonical(self.registry))
            args = type("SigningArgs", (), {"openssl": openssl, "key": private})
            pipeline.openssl(args, "-sign", payload, signature)
            args.key = public
            pipeline.openssl(args, "-verify", payload, signature)
            args.key = wrong_public
            with self.assertRaises(subprocess.CalledProcessError):
                pipeline.openssl(args, "-verify", payload, signature)
            args.key = public
            payload.write_bytes(pipeline.canonical({**self.registry, "sequence": 6}))
            with self.assertRaises(subprocess.CalledProcessError):
                pipeline.openssl(args, "-verify", payload, signature)


if __name__ == "__main__":
    unittest.main()
