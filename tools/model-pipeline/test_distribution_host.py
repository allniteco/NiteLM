"""Optional integration test: requires kotlinc, Java 17+ with Ed25519, OpenSSL, port 8765 free."""
import base64
import hashlib
import subprocess
import tempfile
import threading
from pathlib import Path
from unittest.mock import patch
import pipeline
import dev_server


def main():
    project = Path(__file__).resolve().parents[2]
    with tempfile.TemporaryDirectory() as temp:
        root = Path(temp); key = root/'key.pem'; artifact = root/'fixture.gguf'; artifact.write_bytes(b'GGUF'+b'x'*2_000_000)
        digest = hashlib.sha256(artifact.read_bytes()).hexdigest()
        subprocess.run(['openssl','genpkey','-algorithm','ED25519','-out',str(key)],check=True)
        public = base64.b64encode(subprocess.check_output(['openssl','pkey','-in',str(key),'-pubout','-outform','DER'])).decode()
        entry = dict.fromkeys(pipeline.TEXT_FIELDS,'fixture'); entry.update(id='sha256:'+digest,sha256=digest,size=artifact.stat().st_size,parameters=1,active_parameters=None,recommended_context=512,format='GGUF',architecture='qwen35',runtime='llama.cpp',revision='a'*40,revoked=False,status='approved',license_url='https://example.org/license',download_url=f'https://models.example.test/artifacts/{digest}.gguf',capabilities=['text'],validated_hardware=['fixture'],limitations=[])
        base = dict(schema=1,sequence=1,key_id='development',models=[entry])
        def signed(name, payload):
            f=root/(name+'.json'); f.write_bytes(payload); subprocess.run(['openssl','pkeyutl','-sign','-rawin','-inkey',str(key),'-in',str(f),'-out',str(root/(name+'.sig'))],check=True)
        signed('registry',pipeline.canonical(pipeline.validate(base)))
        signed('duplicate',b'{"schema":1,"schema":1,"sequence":1,"key_id":"development","models":[]}')
        signed('revoked',pipeline.canonical({**base,'sequence':2,'models':[{**entry,'revoked':True,'status':'revoked'}]}))
        signed('removed',pipeline.canonical({**base,'sequence':3,'models':[]}))
        signed('conflict',pipeline.canonical({**base,'models':[]}))
        jar=root/'test.jar'; sources=list((project/'app/src/main/java/com/allniteco/nitelm/distribution').glob('*.kt'))
        subprocess.run(['kotlinc',*[str(x) for x in sources],str(project/'tools/DistributionSmoke.kt'),'-include-runtime','-d',str(jar)],check=True)
        # Capture the server object so the test can shut it down deterministically.
        real = dev_server.ThreadingHTTPServer; holder=[]; ready=threading.Event()
        class Capture(real):
            def serve_forever(self,*args,**kwargs): holder.append(self); ready.set(); return super().serve_forever(*args,**kwargs)
        with patch.object(dev_server,'ThreadingHTTPServer',Capture):
            thread=threading.Thread(target=dev_server.serve,args=(root,artifact,digest),daemon=True); thread.start()
            if not ready.wait(5): raise RuntimeError('Test server failed to start')
            try: subprocess.run(['java','-jar',str(jar),str(root),public],check=True)
            finally: holder[0].shutdown(); thread.join(5)

if __name__=='__main__': main()
