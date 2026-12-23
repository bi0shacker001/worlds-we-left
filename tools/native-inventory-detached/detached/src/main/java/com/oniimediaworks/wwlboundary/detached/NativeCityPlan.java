package com.oniimediaworks.wwlboundary.detached;

import com.google.gson.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import java.nio.file.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

/** Bounded exact surface city import for public CI: virtual qualify before
 * any physical write. Not a player admission or typed metadata adapter. */
final class NativeCityPlan {
 record Key(int x,int z){}
 record Op(int x0,int y0,int z0,int x1,int y1,int z1,String state){}
 record Slice(int[] grade,List<Op> structure,List<Op> ecology,List<Op> bridge,List<Op> perimeter,List<Op> wetWall,Map<Integer,PerimeterWetGuard.Column> wetColumns){}
 record Support(int x,int z,int bottom,int top,boolean anchored){}
 record Entry(DetachedTerrain.Snapshot terrain,DetachedTerrain.Snapshot structure,DetachedTerrain.Snapshot output,String pin,List<Support> support,BitSet protectedCells){}
 final long seed;
 final String digest;
 final Map<Key,Slice> slices;
 final int maxCutFill;
 final JsonObject cycleAuthorityBinding;
 static String semanticDigest(int x,int z,DetachedTerrain.Snapshot snapshot){
  return digest(x,z,snapshot,null);
 }
 static String protectedDigest(int x,int z,Entry e){return digest(x,z,e.output,e.protectedCells);}
 private static String digest(int x,int z,DetachedTerrain.Snapshot snapshot,BitSet only){
  try{
   var h=java.security.MessageDigest.getInstance("SHA-256");var d=new java.io.DataOutputStream(new java.security.DigestOutputStream(java.io.OutputStream.nullOutputStream(),h));
   d.writeInt(x);d.writeInt(z);
   for(int i=0;i<snapshot.blocks().size();i++)if(only==null||only.get(i)){if(only!=null)d.writeInt(i);put(d,snapshot.blocks().get(i));}
   for(String v:snapshot.biomes())put(d,v);d.flush();return HexFormat.of().formatHex(h.digest());
  }catch(Exception ex){throw new IllegalStateException(ex);}
 }
 private static void put(java.io.DataOutputStream d,String s)throws java.io.IOException{byte[] b=s.getBytes(StandardCharsets.UTF_8);d.writeInt(b.length);d.write(b);}
 static void need(boolean ok,String why){if(!ok)throw new IllegalArgumentException(why);}
 static int integer(JsonElement e){String s=e.getAsString();need(s.matches("-?[0-9]+"),"integer required");return Integer.parseInt(s);}
 static int idx(int x,int y,int z){return (y+64)*256+z*16+x;}
 static boolean air(String s){return Set.of("minecraft:air","minecraft:cave_air","minecraft:void_air").contains(s);}
 private static final Map<String,Boolean> SOLID=new java.util.concurrent.ConcurrentHashMap<>();
 static boolean solid(String s){return SOLID.computeIfAbsent(s,k->Bukkit.createBlockData(k).getMaterial().isSolid());}
 static boolean fluid(String s){return s.startsWith("minecraft:water")||s.startsWith("minecraft:lava")||s.contains("waterlogged=true");}
 static String canonical(String s){
  need(s.startsWith("minecraft:"),"only exact vanilla registry");
  var data=(CraftBlockData)Bukkit.createBlockData(s);
  need(!data.getState().hasBlockEntity()&&(!fluid(data.getAsString())||data.getAsString().equals("minecraft:water[level=0]")),"unsupported BE/fluid op "+s);
  return data.getAsString();
 }
 static List<Op> ops(JsonObject c,String field,int[] grades){
  if(!c.has(field))return List.of();
  ArrayList<Op> list=new ArrayList<>();long volume=0;
  for(var raw:c.getAsJsonArray(field)){
   var a=raw.getAsJsonArray();need(a.size()==7,"operation length");
   int x=integer(a.get(0)),y=integer(a.get(1)),z=integer(a.get(2)),xx=integer(a.get(3)),yy=integer(a.get(4)),zz=integer(a.get(5));
   need(x>=0&&xx<=15&&xx>=x&&z>=0&&zz<=15&&zz>=z&&y>=-63&&yy<320&&yy>=y,"invalid local op");
   for(int iz=z;iz<=zz;iz++)for(int ix=x;ix<=xx;ix++){
    int g=grades[ix+16*iz];need((g!=Integer.MIN_VALUE&&y>=g)||(field.equals("bridge_operations")&&g==Integer.MIN_VALUE&&y>=63&&yy<=68)||(field.equals("perimeter_wet_operations")&&g==Integer.MIN_VALUE),"op outside owned grade or bridge permit");
   }
   volume+=(long)(xx-x+1)*(yy-y+1)*(zz-z+1);need(volume<=400000,"slice volume bound");
   list.add(new Op(x,y,z,xx,yy,zz,canonical(a.get(6).getAsString())));
  }
  return List.copyOf(list);
 }
 NativeCityPlan(Path p)throws Exception{this(p,true);}
 NativeCityPlan(Path p,boolean publicOnly)throws Exception{
  byte[] raw=Files.readAllBytes(p);need(raw.length<80_000_000,"plan size bound");
  digest=RegistryFingerprint.sha(raw);
  var d=JsonParser.parseString(new String(raw,StandardCharsets.UTF_8)).getAsJsonObject();
  need(integer(d.get("schema_version"))==1&&d.get("stage").getAsString().equals("terrain-confirmed"),"confirmed public plan required");
  maxCutFill=d.has("max_cut_fill")?integer(d.get("max_cut_fill")):12;need(maxCutFill>=0&&maxCutFill<=32,"explicit bounded cut/fill");
  seed=d.get("world_seed").getAsLong();need(!publicOnly||Set.of(42L,123L,20261223L,8675309L).contains(seed),"public test seed only");
  cycleAuthorityBinding=d.has("cycle_authority_binding")?d.getAsJsonObject("cycle_authority_binding"):null;
  Set<Key> ownership=new HashSet<>();
  if(cycleAuthorityBinding!=null){
   need(cycleAuthorityBinding.get("world_seed").getAsLong()==seed&&cycleAuthorityBinding.get("provider").getAsString().equals("wwl-cycle-chunks-v1"),"invalid Cycle ownership binding");
   for(var rawKey:cycleAuthorityBinding.getAsJsonArray("protected_chunks")){
    var a=rawKey.getAsJsonArray();need(a.size()==2&&ownership.add(new Key(integer(a.get(0)),integer(a.get(1)))),"duplicate/invalid Cycle owned chunk");
   }
   need(!ownership.isEmpty(),"empty Cycle ownership binding");
  }
  var chunks=d.getAsJsonObject("chunks");need(chunks.size()>0&&chunks.size()<=(cycleAuthorityBinding==null?1600:2400),"bounded city");
  Map<Key,Slice> result=new LinkedHashMap<>();
  for(var e:chunks.entrySet()){
   String[] xy=e.getKey().split(",",-1);need(xy.length==2,"key");
   Key k=new Key(Integer.parseInt(xy[0]),Integer.parseInt(xy[1]));
   need(Math.abs(k.x)<=1024&&Math.abs(k.z)<=1024&&!result.containsKey(k),"coordinate scope");
   need(cycleAuthorityBinding==null||ownership.contains(k),"city slice outside Cycle ownership");
   var c=e.getValue().getAsJsonObject();int[] grades=new int[256];Arrays.fill(grades,Integer.MIN_VALUE);
   need(!c.has("block_entities")||c.getAsJsonArray("block_entities").isEmpty(),"typed BE not in surface qualification");
   for(var r:c.getAsJsonArray("grade_columns")){
    var a=r.getAsJsonArray();need(a.size()==5,"grade record");
    int x=integer(a.get(0)),z=integer(a.get(1)),xx=integer(a.get(2)),zz=integer(a.get(3)),y=integer(a.get(4));
    need(x>=0&&xx<=15&&xx>=x&&z>=0&&zz<=15&&zz>=z&&y>=-32&&y<=200,"grade rectangle");
    for(int iz=z;iz<=zz;iz++)for(int ix=x;ix<=xx;ix++){int i=ix+16*iz;need(grades[i]==Integer.MIN_VALUE,"duplicate grade");grades[i]=y;}
   }
   var bridge=ops(c,"bridge_operations",grades);
   var perimeter=ops(c,"perimeter_operations",grades);
   var wet=ops(c,"perimeter_wet_operations",grades);
   Map<Integer,PerimeterWetGuard.Column> wetColumns=new HashMap<>();
   if(c.has("perimeter_wet_columns"))for(var rawColumn:c.getAsJsonArray("perimeter_wet_columns")){
    var a=rawColumn.getAsJsonArray();need(a.size()==5,"wet column record");
    int x=integer(a.get(0)),z=integer(a.get(1)),bed=integer(a.get(2)),water=integer(a.get(3));
    need(x>=0&&x<16&&z>=0&&z<16&&grades[x+16*z]==Integer.MIN_VALUE&&a.get(4).isJsonPrimitive()&&a.get(4).getAsJsonPrimitive().isBoolean(),"invalid wet column");
    need(wetColumns.putIfAbsent(x+16*z,new PerimeterWetGuard.Column(x,z,bed,water,a.get(4).getAsBoolean()))==null,"duplicate wet column");
   }
   need((perimeter.isEmpty()&&wet.isEmpty()&&wetColumns.isEmpty())||cycleAuthorityBinding!=null,"perimeter lacks active authority binding");
   need(Arrays.stream(grades).anyMatch(v->v!=Integer.MIN_VALUE)||!bridge.isEmpty()||!wet.isEmpty(),"empty slice");
   result.put(k,new Slice(grades,ops(c,"operations",grades),ops(c,"ecology_operations",grades),bridge,perimeter,wet,Map.copyOf(wetColumns)));
  }
  slices=Map.copyOf(result);
 }
 void verifyActiveCycle(String actualSnapshot){verifyCycleSnapshot(actualSnapshot,"active-runtime");}
 void verifyCycleSnapshot(String actualSnapshot,String status){
  if(cycleAuthorityBinding==null)return;
  var active=JsonParser.parseString(actualSnapshot).getAsJsonObject();
  need(active.has("authority_status")&&active.get("authority_status").getAsString().equals(status),"incorrect Cycle protection status");
  for(var e:cycleAuthorityBinding.entrySet())
   need(e.getValue().equals(active.get(e.getKey())),"Cycle authority changed: "+e.getKey());
 }
 static DetachedTerrain.Snapshot blocks(DetachedTerrain.Snapshot s,List<String> b,BitSet mask){return new DetachedTerrain.Snapshot(List.copyOf(b),s.biomes(),s.postprocess(),Arrays.stream(mask.toLongArray()).boxed().toList(),0,0,0,0);}
 static DetachedTerrain.Snapshot blocks(DetachedTerrain.Snapshot s,List<String> b,BitSet mask,Set<Integer> removed){
  if(removed.isEmpty())return blocks(s,b,mask);
  List<List<Integer>> filtered=new ArrayList<>();
  for(int section=0;section<24;section++){
   final int n=section;
   filtered.add(s.postprocess().get(section).stream().filter(p->!removed.contains(n*4096+(p&15)+16*((p>>>8)&15)+256*((p>>>4)&15))).toList());
  }
  return new DetachedTerrain.Snapshot(List.copyOf(b),s.biomes(),List.copyOf(filtered),Arrays.stream(mask.toLongArray()).boxed().toList(),0,0,0,0);
 }
 static boolean carver(DetachedTerrain.Snapshot s,int i){return i/64<s.airCarvingMask().size()&&(s.airCarvingMask().get(i/64)&(1L<<(i%64)))!=0;}
 static void edit(List<String> b,DetachedTerrain.Snapshot s,Set<Integer> marks,BitSet mask,int i,String next,boolean terrain){
  if(b.get(i).equals(next))return;
  need(!marks.contains(i),"write intersects native postprocess intent "+i+" "+b.get(i)+" -> "+next);
  // Native AIR carvers already ran in the detached source. An exact authored
  // replacement supersedes this historical bit only at its own changed voxel.
  need(!fluid(b.get(i)),"write intersects native fluid "+i);
  b.set(i,next);mask.clear(i);
 }
 Entry resolve(VirtualTerrainSource source,Key k){
  Slice slice=Objects.requireNonNull(slices.get(k),"unowned city slice");
  var e=source.chunk(k.x,k.z);var old=e.snapshot();var list=new ArrayList<>(old.blocks());
  List<Support> supports=new ArrayList<>();Set<Integer> marks=new HashSet<>();var mask=BitSet.valueOf(old.airCarvingMask().stream().mapToLong(Long::longValue).toArray());
  for(int section=0;section<24;section++)for(int p:old.postprocess().get(section))marks.add(section*4096+(p&15)+16*((p>>>8)&15)+256*((p>>>4)&15));
  for(int z=0;z<16;z++)for(int x=0;x<16;x++){
   int grade=slice.grade[x+16*z];if(grade==Integer.MIN_VALUE)continue;
   var column=source.sample(k.x*16+x,k.z*16+z).orElseThrow(()->new IllegalArgumentException("unknown terrain substrate"));
   int ground=column.groundY();
   need(Math.abs(grade-ground)<=maxCutFill,"grade exceeds explicit city cut/fill bound at "+k+" "+x+","+z+" actual="+ground+" state="+column.state(ground)+" planned="+grade);
   int sy=Math.min(grade,ground)-1,base=sy;
   int bottom=Math.max(-64,sy-32);
   while(base>=bottom&&air(list.get(idx(x,base,z))))base--;
   String anchor=base>=bottom?list.get(idx(x,base,z)):"minecraft:air";
   boolean anchored=base>=bottom&&!fluid(anchor)&&!air(anchor)&&solid(anchor);
   // Deep cavity/water is NOT filled to force a vertical pillar. For this
   // owned dry column reserve a shallow dry slab and qualify its actual
   // connected lateral support against the entire resolved grade domain.
   int start=anchored?base+1:Math.max(base+1,sy-1);
   for(int y=start;y<=sy;y++)if(air(list.get(idx(x,y,z))))edit(list,old,marks,mask,idx(x,y,z),"minecraft:stone",true);
   for(int y=Math.min(grade,ground);y<grade;y++)edit(list,old,marks,mask,idx(x,y,z),"minecraft:dirt",true);
   edit(list,old,marks,mask,idx(x,grade,z),"minecraft:grass_block[snowy=false]",true);
   for(int y=grade+1;y<320;y++){
    String a=list.get(idx(x,y,z));if(air(a))continue;
    need(y<=ground||a.startsWith("minecraft:snow["),"unknown surface obstruction "+a);
    edit(list,old,marks,mask,idx(x,y,z),"minecraft:air",true);
   }
   int low=grade;
   while(low>Math.max(-64,grade-34)){
    String q=list.get(idx(x,low-1,z));if(air(q)||fluid(q)||!solid(q))break;low--;
   }
   supports.add(new Support(k.x*16+x,k.z*16+z,low,grade,anchored));
  }
  var terrain=blocks(old,list,mask);
  for(var op:slice.structure)apply(op,list,old,marks,mask);
  for(var op:slice.bridge){
   for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++)if(slice.grade[x+16*z]==Integer.MIN_VALUE){
    need(old.blocks().get(idx(x,62,z)).equals("minecraft:water[level=0]"),"bridge wet column missing exact native source water");
    for(int y=op.y0;y<=op.y1;y++)need(air(old.blocks().get(idx(x,y,z))),"bridge upper native obstruction");
   }
   apply(op,list,old,marks,mask);
  }
  for(var op:slice.perimeter)apply(op,list,old,marks,mask);
  // Mixed wet perimeter has separate narrow authorization; every written
  // column validates its exact native bed, source-water and upper air first.
  Map<Integer,Map<Integer,String>> writes=new HashMap<>();
  for(var op:slice.wetWall)for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++){
   int col=x+16*z;need(slice.wetColumns.containsKey(col),"wet write without explicit column");
   var m=writes.computeIfAbsent(col,k0->new HashMap<>());
   for(int y=op.y0;y<=op.y1;y++)need(m.putIfAbsent(y,op.state)==null,"duplicate wet wall voxel");
  }
  need(writes.keySet().equals(slice.wetColumns.keySet()),"wet column permit not exactly used");
  Set<Integer> removedWaterMarks=new HashSet<>();
  for(var w:writes.entrySet()){
   var c=slice.wetColumns.get(w.getKey());
   try{PerimeterWetGuard.validate(c,w.getValue(),y->old.blocks().get(idx(c.x(),y,c.z())),NativeCityPlan::solid);}
   catch(IllegalArgumentException ex){throw new IllegalArgumentException("wet wall "+k+" local "+c.x()+","+c.z()+" bed="+c.bed()+" surface="+c.water()+" pier="+c.pier()+": "+ex.getMessage(),ex);}
   for(var v:w.getValue().entrySet()){
    int y=v.getKey(),i=idx(c.x(),y,c.z());String prior=old.blocks().get(i);
    need(list.get(i).equals(prior),"wet wall overlaps earlier layer");
    if(y<=c.water()){
     need(c.pier()&&PerimeterWetGuard.ordinaryWater(prior),"native fluid replacement not authorized");
     if(marks.remove(i))removedWaterMarks.add(i);
     list.set(i,v.getValue());mask.clear(i);
    }else edit(list,old,marks,mask,i,v.getValue(),false);
   }
  }
  var structure=blocks(old,list,mask,removedWaterMarks);
  for(var op:slice.ecology)apply(op,list,old,marks,mask);
  var finalSlice=blocks(old,list,mask,removedWaterMarks);
  String pin=RegistryFingerprint.sha((digest+":"+e.digest()+":"+k).getBytes(StandardCharsets.UTF_8));
  BitSet protectedCells=new BitSet(98304);
  for(int i=0;i<list.size();i++)if(!old.blocks().get(i).equals(list.get(i)))protectedCells.set(i);

  // A fill-only slope below sea level may sit in a naturally draining hollow.
  // Protect the new ground and every authored voxel. Only previously open,
  // unoccupied air over that slope is native drainage, never walking space.
  BitSet occupied=new BitSet(256);
  for(var ops:List.of(slice.structure,slice.ecology,slice.bridge,slice.perimeter,slice.wetWall))for(var op:ops)
   for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++)occupied.set(x+z*16);
  for(var c:supports){
   int x=Math.floorMod(c.x,16),z=Math.floorMod(c.z,16);
   boolean drainage=c.top<62&&!occupied.get(x+z*16)&&air(old.blocks().get(idx(x,c.top,z)));
   for(int y=Math.max(c.bottom,c.top-2);y<=Math.min(319,c.top+2);y++){
    int index=idx(x,y,z);
    if(!drainage||y<=c.top||!air(old.blocks().get(index))||!air(list.get(index)))protectedCells.set(index);
   }
  }
  for(var ops:List.of(slice.structure,slice.ecology,slice.bridge,slice.perimeter,slice.wetWall))for(var op:ops)
   for(int y=op.y0;y<=op.y1;y++)for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++)protectedCells.set(idx(x,y,z));
  return new Entry(terrain,structure,finalSlice,pin,List.copyOf(supports),protectedCells);
 }
 static long columnKey(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
 static boolean nativeBankPath(Support c,Map<Long,Support> by,VirtualTerrainSource source){
  java.util.function.Predicate<NativeBankSupport.Voxel> anchoredVoxel=p->{
   if(p.y()<=-64||p.y()>=319||by.containsKey(columnKey(p.x(),p.z())))return false;
   var bank=source.sample(p.x(),p.z());
   if(bank.isEmpty())return false;
   var v=bank.get();
   if(p.y()>v.groundY()||v.groundY()>=319||fluid(v.state(v.groundY()+1)))return false;
   String q=v.state(p.y());
   return !fluid(q)&&!air(q)&&solid(q);
  };
  return NativeBankSupport.hasAnchor(c.x,c.z,c.bottom,c.top,anchoredVoxel);
 }
 static String verifySupport(Collection<Support> support,VirtualTerrainSource source){
  Map<Long,Support> by=new HashMap<>();Map<Long,Integer> dist=new HashMap<>();ArrayDeque<Long> queue=new ArrayDeque<>();
  for(var c:support){
   long key=columnKey(c.x,c.z);need(by.putIfAbsent(key,c)==null,"duplicate support proof");
   if(c.anchored){dist.put(key,0);queue.add(key);}
  }
  int max=0,unanchored=0,nativeBankAnchors=0;
  for(var c:support)if(!c.anchored){
   unanchored++;long k=columnKey(c.x,c.z);
   boolean connected=nativeBankPath(c,by,source);
   if(connected){dist.put(k,0);queue.add(k);nativeBankAnchors++;}
  }
  while(!queue.isEmpty()){
   long k=queue.remove();Support a=by.get(k);int d=dist.get(k);
   for(int[] m:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
    long next=columnKey(a.x+m[0],a.z+m[1]);Support b=by.get(next);
    if(b!=null&&!dist.containsKey(next)&&Math.max(a.bottom,b.bottom)<=Math.min(a.top,b.top)){
     dist.put(next,d+1);max=Math.max(max,d+1);queue.add(next);
    }
   }
  }
  List<String> detached=by.entrySet().stream().filter(e->!dist.containsKey(e.getKey())).limit(15).map(e->e.getValue().toString()).toList();
  need(by.size()==dist.size(),"unanchored detached terrain support columns "+(by.size()-dist.size())+" examples="+detached);
  return "support="+by.size()+" laterally-supported="+unanchored+" untouched-native-bank anchors="+nativeBankAnchors+" max graph span="+max;
 }
 record WorldPos(int x,int y,int z){}
 void verifyIrrigation(VirtualTerrainSource source){
  Set<WorldPos> water=new HashSet<>();
  for(var e:slices.entrySet())for(var ops:List.of(e.getValue().structure,e.getValue().ecology))for(var op:ops)if(op.state.equals("minecraft:water[level=0]"))
   for(int y=op.y0;y<=op.y1;y++)for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++)water.add(new WorldPos(e.getKey().x*16+x,y,e.getKey().z*16+z));
  need(water.size()<=128,"bounded authored irrigation");
  Map<Key,Entry> cache=new HashMap<>();
  java.util.function.Function<WorldPos,String> at=p->{
   Key k=new Key(Math.floorDiv(p.x,16),Math.floorDiv(p.z,16));
   need(slices.containsKey(k),"irrigation edge unowned");
   return cache.computeIfAbsent(k,x->resolve(source,x)).output.blocks().get(idx(Math.floorMod(p.x,16),p.y,Math.floorMod(p.z,16)));
  };
  for(var p:water){
   need(at.apply(p).equals("minecraft:water[level=0]"),"authored water overridden");
   for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
    String a=at.apply(new WorldPos(p.x+d[0],p.y,p.z+d[1]));
    need(a.equals("minecraft:stone_bricks")||a.equals("minecraft:farmland[moisture=7]"),"authored irrigation side unsupported "+a);
   }
   String below=at.apply(new WorldPos(p.x,p.y-1,p.z));
   need(!fluid(below)&&!air(below)&&solid(below),"authored irrigation substrate");
  }
 }
 static void apply(Op op,List<String> list,DetachedTerrain.Snapshot nativeStates,Set<Integer> marks,BitSet mask){
  for(int y=op.y0;y<=op.y1;y++)for(int z=op.z0;z<=op.z1;z++)for(int x=op.x0;x<=op.x1;x++){
   int i=idx(x,y,z);edit(list,nativeStates,marks,mask,i,op.state,false);
  }
 }
 static void physical(ProtoChunk p,Entry e){
  DirectVirtualEmission.emit(p,e.terrain);
  delta(p,e.terrain,e.structure);
  delta(p,e.structure,e.output);
  Heightmap.primeHeightmaps(p,EnumSet.of(Heightmap.Types.WORLD_SURFACE_WG,Heightmap.Types.OCEAN_FLOOR_WG));
 }
 static void delta(ProtoChunk p,DetachedTerrain.Snapshot a,DetachedTerrain.Snapshot b){
  need(DetachedTerrain.snapshot(p).blocks().equals(a.blocks()),"physical phase preimage");
  Map<String,net.minecraft.world.level.block.state.BlockState> decoded=new HashMap<>();
  BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
  for(int i=0;i<a.blocks().size();i++){
   String old=a.blocks().get(i),now=b.blocks().get(i);if(old.equals(now))continue;
   var nms=decoded.computeIfAbsent(now,s->((CraftBlockData)Bukkit.createBlockData(s)).getState());
   p.setBlockState(pos.set(p.getPos().getMinBlockX()+i%16,i/256-64,p.getPos().getMinBlockZ()+i/16%16),nms,false);
  }
  need(DetachedTerrain.snapshot(p).blocks().equals(b.blocks()),"physical phase exact");
 }
}
