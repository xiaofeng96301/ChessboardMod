"""JDK 25: validate production pieces; compare the approved design if present."""
import json,subprocess,tempfile
from pathlib import Path
from collections import Counter
root=Path(__file__).resolve().parents[1]
assets=root/'src/main/resources/assets'
models=assets/'chessboard/models/block'
design=root/'design/piece-study'
def load(path):return json.loads(path.read_text(encoding='utf-8'))
body=load(models/'chinese_chesspiece.json')
assert body['textures']['1']=='minecraft:block/stripped_oak_log'
assert all(face['texture']=='#1' for e in body['elements'] for face in e['faces'].values())
cap=load(models/'piece_char_template.json')
assert max(e['to'][1] for e in body['elements']) < min(e['to'][1] for e in cap['elements'])
assert Counter(e['faces']['up']['texture'] for e in cap['elements'])=={'#ring':8,'#0':1}
chars=sorted(f for f in models.glob('piece_char_*.json') if f.stem!='piece_char_template')
assert len(chars)==14
for f in chars:
    rec=load(f);name=f.stem.removeprefix('piece_char_');side=name.split('_')[-1]
    assert rec['parent']=='chessboard:block/piece_char_template'
    for key,suffix in [('0',name),('ring','rim_'+side)]:
        assert rec['textures'][key]=='chessboard:block/piece_char/'+suffix
        assert (assets/'chessboard/textures/block/piece_char'/(suffix+'.png')).is_file()
print('PASS Xiangqi: skin body, separate 14 glyphs and team rings')
classic=load(assets/'chessboard/blockstates/classic_char.json')['variants']
assert len(classic)==14
for prop, variant in classic.items():
    path=variant['model'].split('/')[-1]
    data=load(models/(path+'.json'))
    assert data['parent']=='chessboard:block/classic_char_template'
    assert data['textures']=={'0':'chessboard:block/piece_char/'+prop.split('=')[1]}
assert len(load(models/'classic_char_template.json')['elements'])==1
for key in ('xq','black','white','gray'):
    old=load(models/('classic_'+key+'.json'))
    assert old['parent']=='chessboard:block/piece_flat' and old['textures']['1'].startswith('minecraft:block/')
print('PASS classic pieces: four bodies, 14 glyphs without modern ring')
mesh=root/'src/main/java/com/chessboard/client/renderer/GomokuMesh.java'
with tempfile.TemporaryDirectory() as tmp:
    probe=Path(tmp)/'Dump.java'
    probe.write_text('''package com.chessboard.client.renderer;
class Dump { public static void main(String[] args) {
 for(var f:GomokuMesh.FACES) for(var c:java.util.List.of(f.a(),f.b(),f.c(),f.d())) {
  var p=c.point();System.out.println(p.x()+" "+p.y()+" "+p.z()+" "+c.u()+" "+c.v());
 }
}}''')
    subprocess.run(['javac','-encoding','UTF-8','-d',tmp,mesh,probe],check=True)
    rows=subprocess.check_output(['java','-cp',tmp,'com.chessboard.client.renderer.Dump'],text=True).splitlines()
verts=[tuple(map(float,l.split())) for l in rows]
assert len(verts)==160 and len({v[:3] for v in verts})==42
edges=Counter()
for i in range(0,len(verts),4):
    quad=[v[:3] for v in verts[i:i+4]]
    for a,b in zip(quad,quad[1:]+quad[:1]):edges[(a,b)]+=1
assert len(edges)==160 and all(n==1 and edges[b,a]==1 for (a,b),n in edges.items())
for x,y,z,u,v in verts:assert 0<=x<=5/16 and 0<=z<=5/16 and 0<=y<=1.081/16 and 0<=u<=1 and 0<=v<=1
for key in ['black','white','gray']:
    assert load(models/('gomoku_pieces_'+key+'.json'))['textures']['1']=='chessboard_stone:block/'+key
    tex=assets/'chessboard_stone/textures/block'/(key+'.png');assert tex.is_file()
    if (design/'gomoku-v7').exists():assert tex.read_bytes()==(design/'gomoku-v7'/tex.name).read_bytes()
print('PASS Gomoku: 42 vertices, 40 closed quads, 3 swappable textures')
obj=design/'gomoku-v7/stones.obj'
if obj.exists():
    xyz=[];uv=[];count=0
    for line in obj.read_text().splitlines():
        fields=line.split()
        if not fields:continue
        if fields[0]=='o':offset={'black':-5.9,'white':0,'gray':5.9}[fields[1]]
        if fields[0]=='v':xyz.append(tuple(map(float,fields[1:])))
        if fields[0]=='vt':uv.append(tuple(map(float,fields[1:])))
        if fields[0]=='f':
            for corner in fields[1:]:
                vi,ti=map(int,corner.split('/')[:2]);x,y,z=xyz[vi-1];u,v=uv[ti-1]
                expected=((x-offset+2.5)/16,y/16,(z+2.5)/16,u,1-v)
                assert max(abs(a-b) for a,b in zip(verts[count%160],expected))<1e-6,(count,expected,verts[count%160])
                count+=1
    assert count==480
    print('PASS V7 OBJ: all 480 positions and UV pairs')
