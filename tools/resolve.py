#!/usr/bin/env python3
"""Мини-резолвер Maven-зависимостей (замена Gradle): POM + BOM + выбор старшей версии.
usage: resolve.py <deps.txt> <outdir>"""
import sys, os, re, urllib.request, xml.etree.ElementTree as ET, concurrent.futures as cf
REPOS=["https://dl.google.com/android/maven2/","https://repo1.maven.org/maven2/"]
deps_file,out=sys.argv[1],sys.argv[2]
os.makedirs(out,exist_ok=True); cache=os.path.join(out,"_pom"); os.makedirs(cache,exist_ok=True)
EXCL=set()
def get(path):
    f=os.path.join(cache,path.replace('/','_'))
    if os.path.exists(f): return open(f,'rb').read()
    order=REPOS if path.startswith(('androidx','com/google/android','com/android')) else REPOS[::-1]
    for r in order:
        try:
            b=urllib.request.urlopen(r+path,timeout=60).read()
            open(f,'wb').write(b); return b
        except Exception: pass
    raise SystemExit("not found "+path)
def vkey(v):
    parts=re.split(r'[.\-+]',v); k=[]
    for p in parts:
        k.append((2,int(p),'') if p.isdigit() else (1 if p.startswith(('rc','RC')) else 0,0,p))
    return k+[(1,9,'')]
pomc={}
def strip(t): return re.sub(r'\{.*?\}','',t)
def pom(g,a,v):
    key=(g,a,v)
    if key in pomc: return pomc[key]
    root=ET.fromstring(get(f"{g.replace('.','/')}/{a}/{v}/{a}-{v}.pom"))
    for e in root.iter(): e.tag=strip(e.tag)
    props={}; mgmt={}
    par=root.find('parent')
    if par is not None:
        pp=pom(par.findtext('groupId'),par.findtext('artifactId'),par.findtext('version'))
        props.update(pp['props']); mgmt.update(pp['mgmt'])
    pr=root.find('properties')
    if pr is not None:
        for e in pr: props[e.tag]=(e.text or '').strip()
    props.update({'project.version':v,'project.groupId':g,'pom.version':v,'version':v})
    def sub(s):
        for _ in range(5):
            if s and '${' in s: s=re.sub(r'\$\{(.*?)\}',lambda m:props.get(m.group(1),''),s)
        return (s or '').strip()
    def rd(d): return dict(g=sub(d.findtext('groupId')),a=sub(d.findtext('artifactId')),v=sub(d.findtext('version')),s=d.findtext('scope') or 'compile',t=d.findtext('type') or 'jar',o=d.findtext('optional')=='true')
    dm=root.find('dependencyManagement/dependencies')
    if dm is not None:
        for d in dm:
            d=rd(d)
            if d['s']=='import': mgmt.update(pom(d['g'],d['a'],d['v'])['mgmt'])
            else: mgmt[(d['g'],d['a'])]=d['v']
    ds=[]
    x=root.find('dependencies')
    if x is not None:
        for d in x:
            d=rd(d)
            if d['s'] not in('compile','runtime') or d['o']: continue
            d['v']=d['v'].strip('[]').split(',')[0] or mgmt.get((d['g'],d['a']),'')
            ds.append(d)
    r=dict(props=props,mgmt=mgmt,deps=ds,pk=root.findtext('packaging') or 'jar'); pomc[key]=r; return r
roots=[]
for l in open(deps_file):
    l=l.split('#')[0].strip()
    if not l: continue
    if l.startswith('!'): EXCL.add(l[1:]); continue
    roots.append(tuple(l.split(':')))
chosen={}
for _ in range(12):
    prev=dict(chosen); seen=set(); q=list(roots); new=dict(chosen)
    while q:
        g,a,v=q.pop()
        if f"{g}:{a}" in EXCL: continue
        cur=new.get((g,a))
        if cur is None or vkey(v)>vkey(cur): new[(g,a)]=v
        v=new[(g,a)]
        if (g,a,v) in seen: continue
        seen.add((g,a,v))
        for d in pom(g,a,v)['deps']: 
            if d['v']: q.append((d['g'],d['a'],d['v']))
    live={(g,a) for g,a,_ in seen}
    chosen={k:v for k,v in new.items() if k in live}
    if chosen==prev: break
# mgmt-constraints (kotlin/coroutines) уже подтянуты старшей версией
def dl(it):
    (g,a),v=it; pk=pom(g,a,v)['pk']
    if pk=='pom': return None
    exts=['aar','jar'] if pk=='aar' else ['jar','aar']
    for e in exts:
        f=os.path.join(out,f"{g}__{a}__{v}.{e}")
        if os.path.exists(f): return f
    for e in exts:
        for r in (REPOS if g.startswith(('androidx','com.google.android')) else REPOS[::-1]):
            try:
                b=urllib.request.urlopen(f"{r}{g.replace('.','/')}/{a}/{v}/{a}-{v}.{e}",timeout=120).read()
                f=os.path.join(out,f"{g}__{a}__{v}.{e}"); open(f,'wb').write(b); return f
            except Exception: pass
    print("!! no artifact",g,a,v); return None
with cf.ThreadPoolExecutor(12) as ex: files=sorted(f for f in ex.map(dl,chosen.items()) if f)
open(os.path.join(out,'files.txt'),'w').write('\n'.join(files))
for f in files: print(os.path.basename(f),os.path.getsize(f)//1024,'KB')
