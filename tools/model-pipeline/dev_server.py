"""Local-only signed fixture server. No publishing, no credentials, no public binding."""
import argparse
import base64
import re
import subprocess
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import pipeline


def prepare(args):
    root = args.directory.resolve()
    project = Path(__file__).resolve().parents[2]
    if root.is_relative_to(project):
        raise ValueError('Keep fixture keys and model files outside the project')
    root.mkdir(parents=True, exist_ok=True)
    repo, revision, filename, size, digest = pipeline.CANDIDATES['lite']
    model = args.model.resolve()
    pipeline.check_artifact(model, size, digest)
    key = root / 'development-private.pem'
    if not key.exists():
        subprocess.run([args.openssl, 'genpkey', '-algorithm', 'ED25519', '-out', str(key)], check=True)
    pub = subprocess.check_output([args.openssl, 'pkey', '-in', str(key), '-pubout', '-outform', 'DER'])
    public = base64.b64encode(pub).decode('ascii')
    payload = root / 'registry.json'
    sig = root / 'registry.sig'
    if payload.exists():
        previous = pipeline.validate(pipeline.parse(payload.read_bytes()))
        if args.sequence <= previous['sequence']:
            raise ValueError('Choose a higher sequence; do not reset the existing test catalog')
        if any(e['revoked'] for e in previous['models']) and not args.revoked:
            raise ValueError('Cannot un-revoke immutable artifact in this fixture')
    entry = dict(family='Qwen3.5', name='Qwen3.5-0.8B Q4_K_M', publisher='Qwen', quantizer='Unsloth', architecture='qwen35', format='GGUF', quantization='Q4_K_M', license='Apache-2.0', license_url='https://www.apache.org/licenses/LICENSE-2.0', repository=repo, revision=revision, runtime='llama.cpp', minimum_runtime='8e23278c7c36f4429fb237467d50e2935a91e655', download_url=f'https://models.example.test/artifacts/{digest}.gguf', channel='development', version='1', approval_reference='LOCAL-TEST-ONLY', status='revoked' if args.revoked else 'approved', id=f'sha256:{digest}', sha256=digest, size=size, parameters=800000000, active_parameters=None, recommended_context=2048, revoked=args.revoked, capabilities=['text'], validated_hardware=['OnePlus CPH2719: Phase 2 local CPU baseline'], limitations=['Local test only; not production distribution approval'])
    data = pipeline.canonical(pipeline.validate(dict(schema=1, sequence=args.sequence, key_id='development', models=[entry])))
    tmp = root / 'registry.next'; tmp.write_bytes(data)
    tmp_sig = root / 'signature.next'
    subprocess.run([args.openssl, 'pkeyutl', '-sign', '-rawin', '-inkey', str(key), '-in', str(tmp), '-out', str(tmp_sig)], check=True)
    tmp.replace(payload); tmp_sig.replace(sig)
    print('DEVELOPMENT PUBLIC KEY (base64 SPKI):', public, flush=True)
    print('Keep development-private.pem outside Git. No public redistribution approval.', flush=True)
    return model, digest


def serve(root, model, digest):
    class Handler(BaseHTTPRequestHandler):
        def do_GET(self):
            if self.path in ('/registry.json', '/registry.sig'):
                data = (root / self.path[1:]).read_bytes()
                self.send_response(200); self.send_header('Content-Length', str(len(data))); self.end_headers(); self.wfile.write(data); return
            if self.path != f'/artifacts/{digest}.gguf':
                self.send_error(404); return
            size = model.stat().st_size; offset = 0; tag = f'"{digest}"'; partial = False
            requested = self.headers.get('Range')
            if requested and self.headers.get('If-Range') == tag:
                match = re.fullmatch(r'bytes=(\d+)-', requested)
                if not match or int(match[1]) >= size:
                    self.send_error(416); return
                offset = int(match[1]); partial = True
            self.send_response(206 if partial else 200)
            self.send_header('Content-Length', str(size-offset)); self.send_header('ETag', tag); self.send_header('Accept-Ranges', 'bytes')
            if partial: self.send_header('Content-Range', f'bytes {offset}-{size-1}/{size}')
            self.end_headers()
            try:
                with model.open('rb') as source:
                    source.seek(offset)
                    while chunk := source.read(256*1024): self.wfile.write(chunk)
            except (BrokenPipeError, ConnectionResetError): pass
    with ThreadingHTTPServer(('127.0.0.1', 8765), Handler) as server:
        print('Local fixture: http://127.0.0.1:8765 (ADB reverse required)', flush=True)
        server.serve_forever()


if __name__ == '__main__':
    p = argparse.ArgumentParser(); p.add_argument('directory', type=Path); p.add_argument('model', type=Path); p.add_argument('--sequence', type=int, default=1); p.add_argument('--openssl', default='openssl'); p.add_argument('--revoked', action='store_true'); p.add_argument('--serve-existing', action='store_true'); a = p.parse_args()
    if a.serve_existing:
        root = a.directory.resolve()
        if root.is_relative_to(Path(__file__).resolve().parents[2]): raise ValueError('Use a directory outside project')
        model = a.model.resolve(); _, _, _, size, digest = pipeline.CANDIDATES['lite']; pipeline.check_artifact(model,size,digest)
        key = root / 'development-private.pem'
        print('DEVELOPMENT PUBLIC KEY (base64 SPKI):', base64.b64encode(subprocess.check_output([a.openssl,'pkey','-in',str(key),'-pubout','-outform','DER'])).decode('ascii'), flush=True)
    else: model, digest = prepare(a)
    serve(a.directory.resolve(), model, digest)
