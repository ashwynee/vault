"""End-to-end smoke test. Requires a built JAR and Java 21; uses ephemeral synthetic vaults."""
from pathlib import Path
import base64
import json
import socket
import subprocess
import tempfile
import time
import urllib.request
import urllib.error

ROOT = Path(__file__).resolve().parents[1]
JAR = ROOT / 'backend/target/vault-api-0.2.0-SNAPSHOT.jar'
BASE = 'http://127.0.0.1:8765'
PASSWORD = 'fictional test passphrase only'
OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))
PAYLOAD = (ROOT / 'samples/synthetic-transcript.txt').read_bytes()

def request(path, token=None, method='GET', body=None, expected=200, headers=None):
    h = dict(headers or {})
    if token:
        h['X-Vault-Token'] = token
    data = None
    if body is not None:
        h['Content-Type'] = 'application/json'
        data = json.dumps(body).encode()
    try:
        with OPENER.open(urllib.request.Request(BASE + path, data=data, method=method, headers=h), timeout=20) as response:
            assert response.status == expected, (path, response.status, expected)
            b = response.read()
            return json.loads(b) if b and 'application/json' in response.headers.get('Content-Type', '') else b
    except urllib.error.HTTPError as error:
        assert error.code == expected, (path, error.code, expected, error.read())
        return None

def start(home):
    proc = subprocess.Popen(['java', '-Dvault.home=' + str(home), '-jar', str(JAR)], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        for _ in range(100):
            if proc.poll() is not None:
                raise RuntimeError('Vault exited before startup.')
            try:
                return proc, request('/api/bootstrap')['token']
            except (OSError, urllib.error.URLError):
                time.sleep(.2)
        raise RuntimeError('Vault startup timed out.')
    except Exception:
        stop(proc)
        raise

def stop(proc):
    proc.terminate()
    try:
        proc.wait(timeout=10)
    except subprocess.TimeoutExpired:
        proc.kill()
        proc.wait()

def main():
    assert JAR.is_file(), 'Build the JAR before testing.'
    with socket.socket() as candidate:
        candidate.bind(('127.0.0.1',8765))
    with tempfile.TemporaryDirectory(prefix='vault-smoke-') as temp:
        home = Path(temp) / 'first'
        proc, token = start(home)
        try:
            assert b'<title>Vault' in request('/')
            request('/api/status', expected=403)
            request('/api/bootstrap', expected=403, headers={'Origin':'https://example.invalid'})
            assert not request('/api/status', token)['initialized']
            request('/api/create', token, 'POST', {'password':PASSWORD})
            body = {'fields':{'title':'Fictional transcript','category':'','type':'','expiresOn':'','notes':'Synthetic note','relatedIds':[]},'bytes':base64.b64encode(PAYLOAD).decode(),'extract':True}
            doc = request('/api/documents', token, 'POST', body)
            assert doc['category']=='Education' and doc['type']=='Transcript'
            ident = doc['id']
            request('/api/documents', token, 'POST', body, expected=400)
            assert len(request('/api/documents?q=fictional', token))==1
            assert request(f'/api/documents/{ident}/download', token)==PAYLOAD
            check = request('/api/checklists', token)
            assert any(r['type']=='Transcript' and r['available'] for r in check[0]['requirements'])
            backup=request('/api/backup', token)
            assert backup == (home/'vault.bin').read_bytes()
            assert PAYLOAD not in backup and b'Fictional transcript' not in backup
            request('/api/lock',token,'POST',{})
            request('/api/documents',token,expected=409)
            request('/api/unlock',token,'POST',{'password':PASSWORD})
            assert request(f'/api/documents/{ident}/download',token)==PAYLOAD
        finally:
            stop(proc)
        proc, token = start(Path(temp)/'second')
        try:
            restored=request('/api/restore',token,'POST',{'password':PASSWORD,'bytes':base64.b64encode(backup).decode()})
            assert restored['initialized'] and not restored['unlocked']
            request('/api/unlock',token,'POST',{'password':PASSWORD})
            assert request(f'/api/documents/{ident}/download',token)==PAYLOAD
            request(f'/api/documents/{ident}',token,'DELETE')
            assert request('/api/status',token)['count']==0
        finally:
            stop(proc)
    print('HTTP smoke test passed: UI, access checks, encrypted import, search, duplicate rejection, export, lock/unlock, backup restore, delete.')

if __name__ == '__main__':
    main()
