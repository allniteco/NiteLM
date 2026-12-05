# Model publishing pipeline

Use Python 3.11 or later. The CLI has no third-party Python packages. OpenSSL 3 provides Ed25519 signing and curl provides HTTPS downloads. Tests ran on Python 3.15.1 and OpenSSL 3.5.7. Supply an OpenSSL executable path with the --openssl option on Windows if necessary.

~~~powershell
python -B tools/model-pipeline/pipeline.py upstream balanced
python -B tools/model-pipeline/pipeline.py acquire lite $modelDirectory
python -B tools/model-pipeline/pipeline.py acquire balanced $modelDirectory
python -B tools/model-pipeline/pipeline.py acquire advanced $modelDirectory
python -B -m unittest discover -s tools/model-pipeline -v
~~~

Acquisition downloads the exact allowlisted revision and filename. It supports restart from a partial file and verifies the size, GGUF magic and full SHA-256 before promotion. Store binaries outside the checkout. A mismatched complete partial file is retained for operator inspection.

Generate and verify locally using a private key outside the project and its public counterpart. Use an isolated development key for testing.

~~~powershell
openssl genpkey -algorithm ED25519 -out $privateKey
openssl pkey -in $privateKey -pubout -out $publicKey
python -B tools/model-pipeline/pipeline.py canonicalize $draft $manifest
python -B tools/model-pipeline/pipeline.py sign $manifest $signature --key $privateKey
python -B tools/model-pipeline/pipeline.py verify $manifest $signature --key $publicKey --key-id $keyId --minimum-sequence $floor
~~~

Draft compatibility and benchmark fields are entered by the reviewer with links to recorded measurements. Automatic GGUF metadata extraction, full license harvesting and benchmark ingestion remain to be implemented. The Python CLI generates an R2 command plan. It never executes an upload.
