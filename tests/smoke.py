"""End-to-end smoke test. Requires a built JAR and Java 21; uses ephemeral synthetic vaults."""
from pathlib import Path
import base64
import json
import os
import socket
import shutil
import subprocess
import tempfile
import time
import urllib.request
import urllib.error

ROOT = Path(__file__).resolve().parents[1]
JAR = Path(os.environ.get('VAULT_TEST_JAR', ROOT / 'backend/target/vault-api-0.6.0-SNAPSHOT.jar'))
JAVA = os.environ.get('VAULT_TEST_JAVA', 'java')
PACKAGED = os.environ.get('VAULT_TEST_PACKAGED') == '1'
BASE = 'http://127.0.0.1:8765'
PASSWORD = 'fictional test passphrase only'
KEYFILE = base64.b64encode(bytes(range(32))).decode()
OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))
SESSION = ""
PAYLOAD = (ROOT / 'samples/synthetic-transcript.txt').read_bytes()

def request(path, token=None, method='GET', body=None, expected=200, headers=None, session=None):
    h = dict(headers or {})
    if token:
        h['X-Vault-Token'] = token
    effective = SESSION if session is None else session
    if effective:
        h['X-Vault-Session'] = effective
    data = None
    if body is not None:
        h['Content-Type'] = 'application/json'
        data = json.dumps(body).encode()
    try:
        with OPENER.open(urllib.request.Request(BASE + path, data=data, method=method, headers=h), timeout=240) as response:
            assert response.status == expected, (path, response.status, expected)
            b = response.read()
            return json.loads(b) if b and 'application/json' in response.headers.get('Content-Type', '') else b
    except urllib.error.HTTPError as error:
        assert error.code == expected, (path, error.code, expected, error.read())
        return None

def start(home):
    proc = subprocess.Popen([JAVA, '-Dvault.home=' + str(home), *(['-Dvault.packaged=true', '-Dvault.test.worker-logs=true'] if PACKAGED else []), '-jar', str(JAR)], stdout=None if PACKAGED else subprocess.DEVNULL, stderr=None if PACKAGED else subprocess.DEVNULL)
    try:
        for _ in range(300):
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

def synthetic_pdf():
    stream=b'BT /F1 16 Tf 40 100 Td (Fictional preview test) Tj ET'
    objs=[b'<< /Type /Catalog /Pages 2 0 R >>',b'<< /Type /Pages /Kids [3 0 R] /Count 1 >>',b'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 240 160] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>',b'<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',b'<< /Length '+str(len(stream)).encode()+b' >>\nstream\n'+stream+b'\nendstream']
    out=bytearray(b'%PDF-1.4\n');offsets=[0]
    for i, obj in enumerate(objs,1):
        offsets.append(len(out));out+=str(i).encode()+b' 0 obj\n'+obj+b'\nendobj\n'
    xref=len(out);out+=b'xref\n0 6\n0000000000 65535 f \n'
    for offset in offsets[1:]: out+=f'{offset:010d} 00000 n \n'.encode()
    out+=b'trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n'+str(xref).encode()+b'\n%%EOF\n'
    return bytes(out)

def main():
    global SESSION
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
            SESSION=request('/api/create', token, 'POST', {'password':PASSWORD,'keyFile':KEYFILE})['session']
            assert not request('/api/status',token,session='')['unlocked']
            assert request('/api/status',token)['keyFileRequired']
            request('/api/documents',token,expected=401,session='')
            body = {'fields':{'title':'Fictional transcript','category':'','type':'','expiresOn':'','notes':'Synthetic note','relatedIds':[]},'bytes':base64.b64encode(PAYLOAD).decode(),'extract':False}
            doc = request('/api/documents', token, 'POST', body)
            assert doc['category']=='Education' and doc['type']=='Transcript'
            ident = doc['id']
            request('/api/documents', token, 'POST', body, expected=400)
            assert len(request('/api/documents?q=fictional', token))==1
            assert request(f'/api/documents/{ident}/download', token)==PAYLOAD
            assert 'FICTIONAL' in request(f'/api/documents/{ident}/preview',token)['text']
            pdfbody={**body,'fields':{**body['fields'],'title':'Fictional PDF'},'bytes':base64.b64encode(synthetic_pdf()).decode()}
            pdf=request('/api/documents',token,'POST',pdfbody)
            png=request(f"/api/documents/{pdf['id']}/preview",token)
            assert png['pages']==1 and png['mime']=='image/png' and base64.b64decode(png['image']).startswith(b'\x89PNG')
            assert 'Fictional preview test' in request(f"/api/documents/{pdf['id']}",token)['text']
            conversion={'format':'JPG','width':200,'height':230,'minBytes':0,'maxBytes':50000,'page':1}
            converted=request(f"/api/documents/{pdf['id']}/convert",token,'POST',conversion)
            assert converted.startswith(b'\xff\xd8') and len(converted)<=50000
            temporary=request('/api/convert-file',token,'POST',{'bytes':png['image'],'options':conversion})
            assert temporary.startswith(b'\xff\xd8') and len(temporary)<=50000
            request(f"/api/documents/{pdf['id']}/convert",token,'POST',{**conversion,'maxBytes':10},expected=400)
            request('/api/applications/analyze',token,'POST',{'url':'https://127.0.0.1/'},expected=400)
            suggestions=request('/api/applications/analyze',token,'POST',{'text':'Transcript PDF max 200 KB\nPhoto JPG 20-50 KB 200 x 230 pixels'})
            assert len(suggestions)==2 and suggestions[0]['maxKb']==200 and suggestions[1]['width']==200
            application=request('/api/applications',token,'POST',{'name':'Synthetic vacancy','url':'https://example.com/apply','items':suggestions})
            saved=request('/api/applications',token)
            assert saved[0]['requirements'][0]['candidates'][0]['id']==ident and not saved[0]['requirements'][1]['candidates']
            request('/api/applications',token,expected=401,session='')

            if PACKAGED or shutil.which('tesseract'):
                imagebody={**body,'fields':{**body['fields'],'title':'Fictional image'},'bytes':png['image']}
                image=request('/api/documents',token,'POST',imagebody)
                assert 'fictional' in request(f"/api/documents/{image['id']}",token)['text'].lower()
                assert request(f"/api/documents/{image['id']}/preview",token)['mime']=='image/png'
                request(f"/api/documents/{image['id']}",token,'DELETE')
            request(f"/api/documents/{pdf['id']}",token,'DELETE')
            blank={**body,'bytes':base64.b64encode(b'   ').decode()}
            request('/api/documents',token,'POST',blank,expected=400)
            old=SESSION
            SESSION=request('/api/unlock',token,'POST',{'password':PASSWORD,'keyFile':KEYFILE})['session']
            assert old!=SESSION
            request('/api/documents',token,expected=401,session=old)

            check = request('/api/checklists', token)
            assert any(r['type']=='Transcript' and r['available'] for r in check[0]['requirements'])
            backup=request('/api/backup', token)
            assert backup == (home/'vault.bin').read_bytes()
            assert PAYLOAD not in backup and b'Fictional transcript' not in backup and b'Synthetic vacancy' not in backup
            request('/api/lock',token,'POST',{})
            request('/api/documents',token,expected=401)
            SESSION=request('/api/unlock',token,'POST',{'password':PASSWORD,'keyFile':KEYFILE})['session']
            assert request(f'/api/documents/{ident}/download',token)==PAYLOAD
        finally:
            stop(proc)
        SESSION=''
        proc, token = start(Path(temp)/'second')
        try:
            restored=request('/api/restore',token,'POST',{'password':PASSWORD,'keyFile':KEYFILE,'bytes':base64.b64encode(backup).decode()})
            assert restored['initialized'] and not restored['unlocked']
            SESSION=request('/api/unlock',token,'POST',{'password':PASSWORD,'keyFile':KEYFILE})['session']
            assert request(f'/api/documents/{ident}/download',token)==PAYLOAD
            assert request('/api/applications',token)[0]['name']=='Synthetic vacancy'
            request(f'/api/applications/{application["id"]}',token,'DELETE')
            request(f'/api/documents/{ident}',token,'DELETE')
            assert request('/api/status',token)['count']==0
        finally:
            stop(proc)
    print('HTTP smoke test passed: UI, access checks, encrypted import, search, duplicate rejection, export, lock/unlock, backup restore, application analysis and encrypted checklists, image conversion, size rejection, delete.')

if __name__ == '__main__':
    main()
