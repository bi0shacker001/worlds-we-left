"""Actual stopped-world overhead PNG, never reconstructs absent native chunks.
Uses only saved FULL region sections. Unknown/unvisited cells transparent.
No Minecraft screenshots, playerdata, or world-region export."""
from array import array
import gzip,hashlib,json,struct,zlib,pathlib
import native_nbt as f

AIR={'minecraft:air','minecraft:cave_air','minecraft:void_air'}
def color(s):
    b=s.split('[',1)[0].removeprefix('minecraft:')
    if 'water' in b:return 44,88,172
    if 'lava' in b:return 240,93,20
    if 'cherry_leaves' in b:return 224,137,177
    if 'leaves' in b or 'azalea' in b:return 61,106,46
    if b in ('grass_block','short_grass','tall_grass','fern','large_fern'):return 115,157,70
    if 'dirt_path' in b:return 170,136,70
    if 'farmland' in b:return 119,83,51
    if any(t in b for t in ('wheat','carrots','potatoes','beetroots')):return 161,160,51
    if 'sand' in b:return 219,204,151
    if 'snow' in b:return 235,240,242
    if 'ice' in b:return 168,208,228
    if 'brick' in b and 'stone_brick' not in b:return 161,88,71
    if 'copper' in b:return 106,157,143
    if 'dark_oak' in b:return 87,57,39
    if 'spruce' in b:return 111,80,51
    if 'oak' in b or 'wood' in b or 'log' in b or 'planks' in b:return 158,120,75
    if 'polished_andesite' in b:return 168,170,164
    if 'stone' in b or 'andesite' in b or 'gravel' in b or 'deepslate' in b:return 133,135,130
    if 'glowstone' in b or 'lantern' in b:return 225,181,82
    if 'glass' in b:return 143,195,201
    if 'dirt' in b or 'mud' in b:return 117,83,59
    if 'terracotta' in b:return 178,139,116
    if 'quartz' in b or 'white' in b:return 227,220,208
    if 'flower' in b or 'poppy' in b:return 213,75,79
    # Stable restrained fallback, explicit actual block state not invented.
    k=hashlib.sha256(b.encode()).digest();return tuple(105+x%46 for x in k[:3])

def png(path,width,height,rgba,heights,scale):
    def chunk(kind,payload):
        return struct.pack('>I',len(payload))+kind+payload+struct.pack('>I',zlib.crc32(kind+payload)&0xffffffff)
    out=path.open('wb')
    with out:
        out.write(b'\x89PNG\r\n\x1a\n')
        out.write(chunk(b'IHDR',struct.pack('>IIBBBBB',width*scale,height*scale,8,6,0,0,0)))
        comp=zlib.compressobj(6)
        for z in range(height):
            row=bytearray()
            for x in range(width):
                i=z*width+x;r,g,b,a=rgba[i*4:i*4+4]
                if a:
                    north=heights[i-width] if z and rgba[(i-width)*4+3] else heights[i]
                    west=heights[i-1] if x and rgba[(i-1)*4+3] else heights[i]
                    shade=max(-30,min(30,(heights[i]-north)*4+(heights[i]-west)*3))
                    r,g,b=(max(0,min(255,v+shade)) for v in (r,g,b))
                row.extend(bytes((r,g,b,a))*scale)
            raw=b'\x00'+row
            for _ in range(scale):
                data=comp.compress(raw)
                if data:out.write(chunk(b'IDAT',data))
        out.write(chunk(b'IDAT',comp.flush()));out.write(chunk(b'IEND',b''))

def render(world,targets,seed,out,scale=4):
    f.check_closed(world);out.mkdir(exist_ok=True)
    x0=min(x for x,z in targets)-1;X=max(x for x,z in targets)+1
    z0=min(z for x,z in targets)-1;Z=max(z for x,z in targets)+1
    width=(X-x0+1)*16;height=(Z-z0+1)*16
    if width*height>4_000_000:raise ValueError('map domain too broad')
    rgba=bytearray(width*height*4);heights=array('h',[-64])*(width*height)
    regions={};hashes={};full=set()
    with f.offline_lock(world):
        _,lv=f.decode(gzip.decompress((world/'level.dat').read_bytes()));g=f.val(f.val(lv,b'Data',10),b'WorldGenSettings',10)
        assert f.scalar(g,b'seed',4,'>q')==seed
        for z in range(z0,Z+1):
            for x in range(x0,X+1):
                name=f'r.{x//32}.{z//32}.mca';path=world/'region'/name
                if not path.exists():continue
                if name not in regions:
                    raw=path.read_bytes();regions[name]=f.Region(raw);hashes[name]=hashlib.sha256(raw).hexdigest()
                region=regions[name]
                if region.location(f.index(x,z))==(0,0):continue
                _,doc=f.decode(region.chunk(x,z))
                if f.val(doc,b'Status',8)!=b'minecraft:full':continue
                full.add((x,z))
                sections=[]
                for sv in f.val(doc,b'sections',9)[1]:
                    if b'block_states' not in sv:continue
                    pa,seq=f.ids(f.val(sv,b'block_states',10))
                    palette=[f.state_id(v).decode() for v in pa]
                    if all(v in AIR for v in palette):continue
                    sections.append((f.ybyte(sv),palette,seq))
                remaining=set(range(256))
                for sy,pa,seq in sorted(sections,reverse=True):
                    for ly in range(15,-1,-1):
                        for i in tuple(remaining):
                            s=pa[seq[ly*256+i]]
                            if s in AIR:continue
                            lx,lz=i%16,i//16;index=((z-z0)*16+lz)*width+(x-x0)*16+lx
                            rgba[index*4:index*4+4]=bytes((*color(s),255));heights[index]=sy*16+ly;remaining.remove(i)
                        if not remaining:break
                    if not remaining:break
        assert set(targets)<=full,'map would omit actual owned FULL slices'
        for name,h in hashes.items():assert hashlib.sha256((world/'region'/name).read_bytes()).hexdigest()==h
    mapfile=out/'actual-cold-perimeter-map.png';png(mapfile,width,height,rgba,heights,scale)
    metadata={'source':'actual saved FULL region block states; transparent ungenerated/native partial cells; no planned pixels',
              'world_seed':seed,'bounds':[x0*16,X*16+15,z0*16,Z*16+15],
              'owned_full_chunks':len(targets),'rendered_full_chunks':len(full),'scale_px_per_block':scale,
              'pixel_dimensions':[width*scale,height*scale],'png_sha256':hashlib.sha256(mapfile.read_bytes()).hexdigest()}
    (out/'actual-cold-perimeter-map.json').write_text(json.dumps(metadata,sort_keys=True)+'\n')
    return metadata
