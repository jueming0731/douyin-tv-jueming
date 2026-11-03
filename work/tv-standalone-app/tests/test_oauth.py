import importlib.util
import io
import json
from pathlib import Path
import unittest
from urllib.parse import parse_qs, urlsplit, urlencode
spec=importlib.util.spec_from_file_location('oauth',Path(__file__).parents[1]/'tools/oauth_connect.py')
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
class OAuthTest(unittest.TestCase):
 def flow(self): return m.Authorization('approved-key','https://callback.example/oauth',now=lambda:10)
 def callback(self,f,**extra):
  q=dict(state=f.state,code='one-time-code',scopes='user_info');q.update(extra)
  return f.redirect+'?'+urlencode(q)
 def test_missing_setup(self):
  for key,uri in [(None,'https://a.test/'),('k','http://a.test/'),('k','https://a.test/?x=1'),('k','https://u@a.test/'),('k','https://a.test/#x')]:
   with self.assertRaises(m.AuthError):m.Authorization(key,uri)
 def test_login_request(self):
  f=self.flow();q=parse_qs(urlsplit(f.login_url()).query)
  self.assertEqual(q['scope'],['user_info']);self.assertNotIn('client_secret',q);self.assertEqual(q['state'],[f.state])
 def test_callback_and_replay(self):
  f=self.flow();self.assertEqual(f.accept(self.callback(f)),'one-time-code')
  with self.assertRaises(m.AuthError):f.accept(self.callback(f))
 def test_invalid_callback(self):
  for change in [dict(state='wrong'),dict(scopes='video.list'),dict(error='denied'),dict(code='')]:
   f=self.flow()
   with self.assertRaises(m.AuthError):f.accept(self.callback(f,**change))
  for mutate in [lambda s:s.replace('callback.example','evil.example'),lambda s:s+'&code=second',lambda s:s+'#x',lambda s:s+'&state=second',lambda s:s+'&scopes=user_info']:
   f=self.flow()
   with self.assertRaises(m.AuthError):f.accept(mutate(self.callback(f)))
 def test_timeout(self):
  f=self.flow();f.now=lambda:611
  with self.assertRaises(m.AuthError):f.accept(self.callback(f))
 def test_form_and_no_credentials_returned(self):
  f=self.flow();code=f.accept(self.callback(f));seen=[]
  class Opener:
   def open(self,request,timeout):
    seen.append(request);return io.BytesIO(json.dumps({'data':{'error_code':0,'access_token':'secret-token','open_id':'private-id','scope':'user_info','expires_in':100}}).encode())
  result=f.exchange(code,'client-secret',Opener());self.assertTrue(result['authorized']);self.assertFalse(result['recommendation_connected'])
  self.assertNotIn('secret',json.dumps(result));self.assertEqual(parse_qs(seen[0].data.decode())['grant_type'],['authorization_code'])
  with self.assertRaises(m.AuthError):f.exchange(code,'client-secret',Opener())
 def test_error_and_null_responses(self):
  for response in [{'data':None},{'data':{'error_code':10007}},{'data':{'error_code':0,'access_token':None}},None]:
   f=self.flow();code=f.accept(self.callback(f))
   class Opener:
    def open(self,*args,**kwargs):return io.BytesIO(json.dumps(response).encode())
   with self.assertRaises(m.AuthError):f.exchange(code,'secret',Opener())
 def test_redirect_denied(self):
  with self.assertRaises(m.AuthError):m.NoRedirect().redirect_request(None,None,302,'','', 'https://evil.test')
if __name__=='__main__':unittest.main()
