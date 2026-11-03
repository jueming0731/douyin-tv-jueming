#!/usr/bin/env python3
"""Request-local public media headers; preserve original sources and native authorization."""
from pathlib import Path

root=Path(__file__).resolve().parents[2]
base=root/'work/carplay-tv-patch/smali_classes4'
helper='Lorg/tv/douyin/patch/PublicMediaHeaders;'

def patch(relative, signature, marker, transform):
    path=base/relative;text=path.read_text();start=text.index('.method '+signature+'\n');end=text.index('.end method',start);body=text[start:end]
    if marker not in body:
        body=transform(body)
        assert marker in body,(relative,marker)
        text=text[:start]+body+text[end:];path.write_text(text)

def insert(body,anchor,added,before=True):
    assert body.count(anchor)==1,anchor
    return body.replace(anchor,added+'\n'+anchor if before else anchor+'\n'+added,1)

flow='f/b/a/a/a/q0/e/l.smali'
# Initial source and redirect paths both have this flow's actual provider and concrete request URL.
path=base/flow;text=path.read_text()
if '# TV_PUBLIC_INITIAL_REQUEST' not in text:
    anchor='    invoke-interface {v2, v5}, Lf/b/a/a/a/q0/e/i;->f(Lf/b/a/a/a/q0/e/v1;)V'
    text=insert(text,anchor,'    # TV_PUBLIC_INITIAL_REQUEST\n    invoke-static {v0, v5}, '+helper+'->bindRequest(Ljava/lang/Object;Ljava/lang/Object;)V')
if '# TV_PUBLIC_REDIRECT_REQUEST' not in text:
    anchor='    invoke-interface {v2, v1, v10, v3, v4}, Lf/b/a/a/a/q0/e/i;->c(Ljava/lang/String;Ljava/lang/String;ZI)V'
    text=insert(text,anchor,'    # TV_PUBLIC_REDIRECT_REQUEST\n    invoke-static {v2, v0, v1}, '+helper+'->bindRedirect(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;)V')
path.write_text(text)
for cls in ('f','h'):
    anchor='    invoke-virtual {p0, v0}, Lf/b/a/a/a/q0/h/'+cls+';->f(Lf/b/a/a/a/q0/e/v1;)V'
    patch('f/b/a/a/a/q0/h/'+cls+'.smali','public c(Ljava/lang/String;Ljava/lang/String;ZI)V','# TV_PUBLIC_REDIRECT_BIND',lambda b:insert(b,anchor,'    # TV_PUBLIC_REDIRECT_BIND\n    invoke-static {p0, v0}, '+helper+'->consumeRedirect(Ljava/lang/Object;Ljava/lang/Object;)V'))
    patch('f/b/a/a/a/q0/h/'+cls+'.smali','public f(Lf/b/a/a/a/q0/e/v1;)V','# TV_PUBLIC_STALE_REQUEST',lambda b:insert(b,'    # TV_QUALITY_POLICY','''    # TV_PUBLIC_STALE_REQUEST
    invoke-static {p1}, '''+helper+'''->shouldReject(Ljava/lang/Object;)Z
    move-result v0
    if-eqz v0, :tv_public_request_current
    return-void
    :tv_public_request_current
'''))

patch('f/b/a/a/a/q0/h/f.smali','public f(Lf/b/a/a/a/q0/e/v1;)V','# TV_PUBLIC_EXO_FACTORY',lambda b:insert(b,'    check-cast v2, Lcom/google/android/exoplayer2/source/ProgressiveMediaSource$Factory;','''
    # TV_PUBLIC_EXO_FACTORY
    invoke-static {v2, p1}, '''+helper+'''->exoFactory(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
    move-result-object v2
    check-cast v2, Lcom/google/android/exoplayer2/source/ProgressiveMediaSource$Factory;
''',False))

path=base/'f/b/a/a/a/q0/h/h$d.smali';text=path.read_text()
if '# TV_PUBLIC_TT_REQUEST' not in text:
    anchor='    invoke-static {}, Landroid/webkit/CookieManager;->getInstance()Landroid/webkit/CookieManager;'
    text=insert(text,anchor,'    # TV_PUBLIC_TT_REQUEST\n    invoke-static {p2, p1}, '+helper+'->configureTt(Ljava/lang/Object;Ljava/lang/Object;)Z\n    move-result v0\n    if-nez v0, :cond_2\n')
path.write_text(text)

path=base/'com/ss/ttvideoengine/TTVideoEngineLooperThread$MessageHandler.smali';text=path.read_text()
if '# TV_PUBLIC_TT_SCOPE_MESSAGE' not in text:
    anchor='    :pswitch_18\n    check-cast v5, Ljava/lang/String;'
    assert text.count(anchor)==1
    text=text.replace(anchor,'    :pswitch_18\n    # TV_PUBLIC_TT_SCOPE_MESSAGE\n    invoke-static {v0, v5}, '+helper+'->consumeTtDirective(Ljava/lang/Object;Ljava/lang/Object;)Z\n    move-result p1\n    if-nez p1, :goto_7\n    check-cast v5, Ljava/lang/String;',1)
path.write_text(text)

tt='com/ss/ttvideoengine/TTVideoEngine.smali'
patch(tt,'private _reset()V','# TV_PUBLIC_TT_RESET',lambda b:insert(b,'    invoke-virtual {v2}, Ljava/util/HashMap;->clear()V','    # TV_PUBLIC_TT_RESET\n    invoke-static {p0}, '+helper+'->resetTt(Ljava/lang/Object;)V',False))
patch(tt,'private _setDataSource(Ljava/lang/String;Ljava/util/HashMap;)V','# TV_PUBLIC_TT_EFFECTIVE_HEADERS',lambda b:insert(b,'    invoke-interface {p2, v0, v1, p1}, Lcom/ss/ttm/player/MediaPlayer;->setDataSource(Landroid/content/Context;Landroid/net/Uri;Ljava/util/Map;)V','    # TV_PUBLIC_TT_EFFECTIVE_HEADERS\n    invoke-static {p0, v1, p1}, '+helper+'->ttHeaders(Ljava/lang/Object;Ljava/lang/Object;Ljava/util/Map;)Ljava/util/Map;\n    move-result-object p1\n'))

cronet='f/b/a/a/a/q0/e/y1/f/b.smali'
def cronet_headers(body):
    body=insert(body,'    invoke-static {}, Landroid/webkit/CookieManager;->getInstance()Landroid/webkit/CookieManager;','    # TV_PUBLIC_CRONET_ANONYMOUS\n    invoke-static {p1}, '+helper+'->isAnonymousSpec(Ljava/lang/Object;)Z\n    move-result v2\n    if-nez v2, :cond_1\n')
    return insert(body,'    invoke-virtual {v1}, Ljava/util/HashMap;->entrySet()Ljava/util/Set;','    invoke-static {p1, v1}, '+helper+'->transportHeaders(Ljava/lang/Object;Ljava/util/Map;)Ljava/util/Map;\n    move-result-object v1\n    check-cast v1, Ljava/util/HashMap;\n')
patch(cronet,'public a(Lcom/google/android/exoplayer2/upstream/DataSpec;)Lcom/ttnet/org/chromium/net/UrlRequest$Builder;','# TV_PUBLIC_CRONET_ANONYMOUS',cronet_headers)
patch('f/b/a/a/a/q0/e/y1/f/b$c.smali','public declared-synchronized onRedirectReceived(Lcom/ttnet/org/chromium/net/UrlRequest;Lcom/ttnet/org/chromium/net/UrlResponseInfo;Ljava/lang/String;)V','# TV_PUBLIC_CRONET_REDIRECT_COOKIE',lambda b:insert(b,'    :try_start_6\n    const-string/jumbo v2, ";"','''    # TV_PUBLIC_CRONET_REDIRECT_COOKIE
    iget-object v2, v1, Lf/b/a/a/a/q0/e/y1/f/b$c;->a:Lf/b/a/a/a/q0/e/y1/f/b;
    iget-object v2, v2, Lf/b/a/a/a/q0/e/y1/f/b;->p:Lcom/google/android/exoplayer2/upstream/DataSpec;
    invoke-static {v2}, '''+helper+'''->isAnonymousSpec(Ljava/lang/Object;)Z
    move-result v2
    if-nez v2, :goto_1
'''))

http='f/b/a/a/a/q0/e/y1/g/a.smali'
patch(http,'public final makeConnection(Ljava/net/URL;I[BJJZZLjava/util/Map;)Ljava/net/HttpURLConnection;','# TV_PUBLIC_HTTP_EFFECTIVE_HEADERS',lambda b:insert(b,'    invoke-virtual {v0}, Ljava/util/HashMap;->entrySet()Ljava/util/Set;','    # TV_PUBLIC_HTTP_EFFECTIVE_HEADERS\n    iget-object v1, p0, Lf/b/a/a/a/q0/e/y1/g/a;->g:Lcom/google/android/exoplayer2/upstream/DataSpec;\n    invoke-static {v1, v0}, '+helper+'->transportHeaders(Ljava/lang/Object;Ljava/util/Map;)Ljava/util/Map;\n    move-result-object v0\n    check-cast v0, Ljava/util/HashMap;\n'))

preload='f/b/a/a/a/g0/a/k/c$a.smali'
patch(preload,'public static final i1(Lf/b/a/a/a/d/m/m;J)Lf/b/a/a/a/q0/l/d/l;','# TV_PUBLIC_NATIVE_PRELOAD_IDENTITY',lambda b:insert(b,'    invoke-direct/range {v0 .. v8}, Lf/b/a/a/a/q0/l/d/l;-><init>(Ljava/lang/String;Ljava/lang/String;JLcom/ss/ttvideoengine/model/VideoModel;Lcom/ss/ttvideoengine/Resolution;Lf/b/a/a/a/q0/e/o1;I)V','    # TV_PUBLIC_NATIVE_PRELOAD_IDENTITY\n    invoke-static {v0, p0}, '+helper+'->bindNativePreload(Ljava/lang/Object;Ljava/lang/Object;)V',False))
patch('f/b/a/a/a/q0/l/l/c.smali','public f(Lf/b/a/a/a/q0/l/d/l;Lf/b/a/a/a/q0/l/d/b;)V','# TV_PUBLIC_TT_PRELOAD',lambda b:insert(b,'    invoke-static {v0}, Lcom/ss/ttvideoengine/TTVideoEngine;->addTask(Lcom/ss/ttvideoengine/PreloaderURLItem;)V','    # TV_PUBLIC_TT_PRELOAD\n    invoke-static {v0, p1}, '+helper+'->configureTtPreload(Ljava/lang/Object;Ljava/lang/Object;)V'))
print('Request-local public media context applied to Exo, TT playback and their preloads; native source headers retained')
