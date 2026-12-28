"""One-shot integration check against the project's real API. No credentials printed."""
import json,os,secrets,urllib.request,urllib.error
from pathlib import Path
conf=json.loads(Path('app/src/main/assets/backend.json').read_text())
base=conf['url']; key=conf['key']; anon=conf['anon_jwt']
def req(path,method='GET',body=None,token=None):
    h={'apikey':anon if token==anon else key,'Content-Type':'application/json','Accept':'application/json'}
    if token: h['Authorization']='Bearer '+token
    r=urllib.request.Request(base+path,data=None if body is None else json.dumps(body).encode(),headers=h,method=method)
    with urllib.request.urlopen(r,timeout=30) as x:
        b=x.read();return json.loads(b) if b else None
def account(action,login,pw,code=''):
    return req('/functions/v1/nikoh-account','POST',dict(action=action,login=login,password=pw,code=code),anon)
def sign(login,pw):
    return req('/auth/v1/token?grant_type=password','POST',dict(email=login+'@accounts.nikohapp.invalid',password=pw))
def rest(table,method='GET',body=None,token=None):
    return req('/rest/v1/'+table,method,body,token)
suffix=os.environ.get('GITHUB_RUN_ID','local')[-12:]+'_'+secrets.token_hex(2)
names=['nikoh_ci_'+suffix+'_a','nikoh_ci_'+suffix+'_b']
sessions=[]
print('CI test accounts:', ', '.join(names),flush=True)
try:
    for i,login in enumerate(names):
        password=secrets.token_urlsafe(18)
        recovery=account('register',login,password)['recovery_code']
        assert len(recovery)==48
        session=sign(login,password);assert session['user']['id']
        if i==0:
            newpassword=secrets.token_urlsafe(18)
            newcode=account('reset',login,newpassword,recovery)['recovery_code']
            assert newcode!=recovery
            try: sign(login,password);raise AssertionError('Old password still works')
            except urllib.error.HTTPError as e: assert e.code in (400,401,403)
            try: account('reset',login,password,recovery);raise AssertionError('Consumed code reused')
            except urllib.error.HTTPError as e: assert e.code in (400,401,403)
            session=sign(login,newpassword)
        sessions.append(session)
        print('PASS: actual registration/login'+ ('; reset, old password and old code rejected' if i==0 else ''),flush=True)
    a,b=sessions; at,bt=a['access_token'],b['access_token']; aid,bid=a['user']['id'],b['user']['id']
    refreshed=req('/auth/v1/token?grant_type=refresh_token','POST',{'refresh_token':a['refresh_token']});assert refreshed['access_token'];at=refreshed['access_token'];a.update(refreshed)
    for s,t,gender,seek in [(a,at,'man','woman'),(b,bt,'woman','man')]:
        uid=s['user']['id'];rest('profiles','POST',{'id':uid,'name':'Nikoh CI check','age':28,'city':'Test','gender':gender,'seeking':seek},t)
    assert rest('profiles?id=eq.'+aid,token=at)[0]['id']==aid
    try: rest('messages','POST',{'sender':aid,'recipient':bid,'body':'before mutual'},at);raise AssertionError('Non-mutual chat allowed')
    except urllib.error.HTTPError as e: assert e.code in (400,401,403)
    rest('likes','POST',dict(sender=aid,recipient=bid),at);rest('likes','POST',dict(sender=bid,recipient=aid),bt)
    assert len(rest('likes?sender=eq.'+aid+'&recipient=eq.'+bid,token=at))==1
    rest('messages','POST',dict(sender=aid,recipient=bid,body='CI check'),at)
    assert any(x['body']=='CI check' for x in rest('messages?sender=eq.'+aid+'&recipient=eq.'+bid,token=bt))
    rest('reports','POST',dict(reporter=aid,reported=bid,reason='CI check'),at)
    rest('blocks','POST',dict(blocker=aid,blocked=bid),at)
    assert not rest('messages?sender=eq.'+aid+'&recipient=eq.'+bid,token=bt)
    rest('blocks?blocker=eq.'+aid+'&blocked=eq.'+bid,'DELETE',token=at)
    assert rest('messages?sender=eq.'+aid+'&recipient=eq.'+bid,token=bt)
    print('PASS: refresh, profiles, likes, mutual chat, report, block and unblock',flush=True)
finally:
    for s in sessions:
        try:rest('profiles?id=eq.'+s['user']['id'],'DELETE',token=s['access_token'])
        except Exception:pass
        try:req('/auth/v1/logout','POST',token=s['access_token'])
        except Exception:pass
