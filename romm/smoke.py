"""Disposable CI stack only. Never run this bootstrap against a user's server."""
import json
import secrets
import urllib.request
import urllib.parse
import urllib.error

base = 'http://127.0.0.1:8093'

def request(path, body=None, token=None, form=False):
    data = urllib.parse.urlencode(body).encode() if form else json.dumps(body).encode() if body is not None else None
    headers = {'Content-Type': 'application/x-www-form-urlencoded' if form else 'application/json'}
    if token:
        headers['Authorization'] = f'Bearer {token}'
    with urllib.request.urlopen(urllib.request.Request(base + path, data=data, headers=headers), timeout=30) as response:
        return json.load(response)

schema = request('/openapi.json')
for path in ('/api/platforms', '/api/roms', '/api/roms/{id}/content/{file_name}', '/api/client-tokens/exchange'):
    assert path in schema['paths'], f'Missing adapter endpoint: {path}'
password = 'Ci-' + secrets.token_hex(24) + '!'
request('/api/users', {'username': 'pockethub-ci', 'email': '', 'password': password, 'role': 'admin'})
oauth = request('/api/token', {'grant_type': 'password', 'username': 'pockethub-ci', 'password': password, 'scope': 'me.write platforms.read roms.read'}, form=True)
created = request('/api/client-tokens', {'name': 'PocketHub CI read-only', 'scopes': ['platforms.read', 'roms.read']}, oauth['access_token'])
token = created['raw_token']
assert token.startswith('rmm_') and len(token) == 68
assert isinstance(request('/api/platforms', token=token), list)
catalog = request('/api/roms?limit=100&offset=0&with_files=true&with_provider_metadata=false&with_char_index=false&with_rom_id_index=false', token=token)
assert isinstance(catalog['items'], list)
try:
    request('/api/users', token=token)
    raise AssertionError('Read token unexpectedly accessed user administration')
except urllib.error.HTTPError as error:
    assert error.code == 403
print('PASS: pinned RomM boots, real client-token authentication, catalogue contract and restricted scopes.')
