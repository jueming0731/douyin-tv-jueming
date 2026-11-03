#!/usr/bin/env python3
"""Developer-side standard OAuth check. No secrets/tokens enter the APK or output files.
Requires an approved website app and its exact registered HTTPS redirect URI.
Not a recommendation API, TV pairing service, or deployed callback server.
"""
import getpass
import json
import os
import secrets
import time
import urllib.parse as url
import urllib.request as http

class AuthError(ValueError):
    pass

class NoRedirect(http.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        raise AuthError('OAuth endpoint redirected; stopped without forwarding credentials')

class Authorization:
    def __init__(self, client_key, redirect_uri, now=time.monotonic):
        u = url.urlsplit(redirect_uri)
        if not client_key or not isinstance(client_key, str) or len(client_key) > 256:
            raise AuthError('Missing or invalid DOUYIN_CLIENT_KEY')
        if u.scheme != 'https' or not u.hostname or u.username or u.password or u.query or u.fragment:
            raise AuthError('Registered redirect must be HTTPS without userinfo, query or fragment')
        self.key, self.redirect, self.now = client_key, redirect_uri, now
        self.state, self.started, self.used = secrets.token_urlsafe(32), now(), False
        self.code, self.exchanged = None, False

    def login_url(self):
        return 'https://open.douyin.com/platform/oauth/connect?' + url.urlencode({
            'client_key': self.key, 'response_type': 'code', 'scope': 'user_info',
            'redirect_uri': self.redirect, 'state': self.state})

    def accept(self, callback):
        if self.used or self.now() - self.started > 600:
            raise AuthError('Authorization expired or already consumed; start again')
        u, expected = url.urlsplit(callback), url.urlsplit(self.redirect)
        if (u.scheme, u.netloc, u.path) != (expected.scheme, expected.netloc, expected.path) or u.fragment:
            raise AuthError('Callback target does not match registered redirect')
        q = url.parse_qs(u.query, keep_blank_values=True)
        if len(q.get('state', [])) != 1 or not secrets.compare_digest(q['state'][0].encode(), self.state.encode()):
            raise AuthError('OAuth state mismatch')
        self.used = True
        if 'error' in q:
            raise AuthError('User/platform declined authorization')
        if len(q.get('code', [])) != 1 or not q['code'][0] or len(q['code'][0]) > 4096:
            raise AuthError('Missing or duplicate authorization code')
        if len(q.get('scopes', [])) != 1:
            raise AuthError('Missing or duplicate scopes')
        scopes = set(q['scopes'][0].split(','))
        if 'user_info' not in scopes:
            raise AuthError('Required user_info permission was not granted')
        self.code = q['code'][0]
        return self.code

    def exchange(self, code, client_secret, opener=None):
        if not self.used or self.exchanged or self.now() - self.started > 600 or not code or code != self.code or not client_secret:
            raise AuthError('Validated callback and configured client secret required')
        self.exchanged = True
        data = url.urlencode({'client_key': self.key, 'client_secret': client_secret,
                              'code': code, 'grant_type': 'authorization_code'}).encode()
        request = http.Request('https://open.douyin.com/oauth/access_token/', data=data,
                               headers={'Content-Type': 'application/x-www-form-urlencoded'})
        opener = opener or http.build_opener(NoRedirect())  # inherited proxy and TLS verification
        with opener.open(request, timeout=15) as response:
            raw = response.read(65537)
            if len(raw) > 65536:
                raise AuthError('Token response exceeds size limit')
        try:
            d = json.loads(raw)['data']
            if type(d['error_code']) is not int or d['error_code'] != 0:
                raise AuthError('Platform rejected token exchange; recheck application/code authorization')
            if not all(isinstance(d.get(k), str) and d[k] for k in ('access_token', 'open_id', 'scope')):
                raise AuthError('Incomplete token response')
            if 'user_info' not in d['scope'].split(',') or type(d.get('expires_in')) is not int or d['expires_in'] <= 0:
                raise AuthError('Missing scope or invalid token expiry')
        except (KeyError, TypeError, json.JSONDecodeError) as error:
            raise AuthError('Malformed token response') from None
        return {'authorized': True, 'scopes': d['scope'].split(','), 'expires_in': d['expires_in'],
                'recommendation_connected': False}  # never serialize credentials

if __name__ == '__main__':
    try:
        flow = Authorization(os.environ.get('DOUYIN_CLIENT_KEY'), os.environ.get('DOUYIN_REDIRECT_URI', ''))
        secret = os.environ.get('DOUYIN_CLIENT_SECRET')
        if not secret:
            raise AuthError('DOUYIN_CLIENT_SECRET must be configured on this developer/server machine')
        print('Open in your normal browser and complete official authorization:\n' + flow.login_url())
        code = flow.accept(getpass.getpass('Paste the complete redirected URL (hidden): '))
        print(json.dumps(flow.exchange(code, secret), ensure_ascii=False))
    except AuthError as error:
        raise SystemExit(str(error))
    except Exception:
        raise SystemExit('Authorization transport failed; inspect network/application setup. No token output.')
