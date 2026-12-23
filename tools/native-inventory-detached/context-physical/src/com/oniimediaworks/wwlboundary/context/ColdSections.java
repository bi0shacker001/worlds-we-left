package com.oniimediaworks.wwlboundary.context;

import com.oniimediaworks.wwlboundary.detached.DetachedTerrain;
import net.minecraft.nbt.*;
import org.bukkit.Bukkit;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.security.*;
import java.util.zip.InflaterInputStream;

/** Inline-zlib exact vanilla 1.21.1 FULL Anvil slot, cold section semantics. */
public final class ColdSections {
 public record Evidence(String rawSha,DetachedTerrain.Snapshot snapshot){}
 static void need(boolean b,String m){if(!b)throw new IllegalArgumentException(m);}
 public static Evidence read(Path region,int cx,int cz,String expectedRaw)throws Exception{
  Path path=region.resolve("r."+Math.floorDiv(cx,32)+"."+Math.floorDiv(cz,32)+".mca");
  byte[] record;
  try(var f=new RandomAccessFile(path.toFile(),"r")){
   f.seek(4L*(Math.floorMod(cx,32)+32*Math.floorMod(cz,32)));int loc=f.readInt();
   long offset=(long)(loc>>>8)*4096;int count=loc&255;
   need(offset>=8192&&count>0&&offset+4096L*count<=f.length(),"invalid cold slot");
   f.seek(offset);int length=f.readInt();need(length>1&&length<=count*4096-4,"invalid record size");
   record=new byte[length+4];f.seek(offset);f.readFully(record);need(record[4]==2,"inline zlib only");
  }
  String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(record));
  need(expectedRaw==null||hash.equals(expectedRaw),"raw imported slot pin differs");
  CompoundTag root;
  try(var stream=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(record,5,record.length-5)))){
   root=NbtIo.read(stream,NbtAccounter.create(32L*1024*1024));need(stream.read()==-1,"trailing NBT");
  }
  need(root.getInt("DataVersion")==3955&&root.getInt("xPos")==cx&&root.getInt("zPos")==cz&&root.getString("Status").equals("minecraft:full"),"cold FULL version/coords");
  need(root.getList("block_entities",10).isEmpty()&&root.getList("block_ticks",10).isEmpty()&&root.getList("fluid_ticks",10).isEmpty(),"unsupported cold BE/ticks");
  var structures=root.getCompound("structures");need(structures.getCompound("starts").isEmpty()&&structures.getCompound("References").isEmpty(),"unsupported structures");
  List<String> blocks=new ArrayList<>(Collections.nCopies(98304,"minecraft:air"));
  List<String> biomes=new ArrayList<>(Collections.nCopies(1536,""));
  var seen=new HashSet<Integer>();
  var sections=root.getList("sections",10);
  for(int i=0;i<sections.size();i++){
   var section=sections.getCompound(i);int y=section.getByte("Y");
   if(y< -4||y>19){need(!section.contains("block_states")&&!section.contains("biomes"),"out-of-height section states");continue;}
   need(seen.add(y)&&section.contains("block_states")&&section.contains("biomes"),"incomplete section");
   var bs=section.getCompound("block_states");var bpal=bs.getList("palette",10);var bp=new ArrayList<String>();
   for(int j=0;j<bpal.size();j++){
    var state=bpal.getCompound(j);String name=state.getString("Name");need(name.startsWith("minecraft:"),"foreign state");
    var props=state.getCompound("Properties");StringJoiner p=new StringJoiner(",");
    for(String k:new TreeSet<>(props.getAllKeys()))p.add(k+"="+props.getString(k));
    bp.add(Bukkit.createBlockData(name+(p.length()==0?"":"["+p+"]")).getAsString());
   }
   var bi=section.getCompound("biomes");var bipl=bi.getList("palette",8);var bip=new ArrayList<String>();
   for(int j=0;j<bipl.size();j++){String b=bipl.getString(j);need(b.startsWith("minecraft:"),"foreign biome");bip.add(b);}
   unpack(blocks,(y+4)*4096,4096,bp,bs.getLongArray("data"),4);
   unpack(biomes,(y+4)*64,64,bip,bi.getLongArray("data"),1);
  }
  need(seen.size()==24&&biomes.stream().noneMatch(String::isEmpty),"incomplete cold sections");
  // FULL chunks no persisted proto AIR mask. Old boundary semantics, not
  // reconstructed mask. Preserve exact raw identity independently.
  var marks=new ArrayList<List<Integer>>();
  var rows=root.getList("PostProcessing",9);need(rows.size()==24||rows.isEmpty(),"unexpected marks");
  for(int i=0;i<24;i++){
   var m=new ArrayList<Integer>();if(!rows.isEmpty()){
    var row=rows.getList(i);for(int j=0;j<row.size();j++){var tag=row.get(j);need(tag instanceof ShortTag,"nonshort mark");m.add(Short.toUnsignedInt(((ShortTag)tag).getAsShort()));}
   }
   marks.add(List.copyOf(m));
  }
  return new Evidence(hash,new DetachedTerrain.Snapshot(List.copyOf(blocks),List.copyOf(biomes),List.copyOf(marks),List.of(),0,0,0,0));
 }
 static void unpack(List<String> out,int start,int n,List<String> palette,long[] data,int minBits){
  need(!palette.isEmpty(),"missing palette");
  if(palette.size()==1){need(data.length==0,"singleton unexpected data");for(int i=0;i<n;i++)out.set(start+i,palette.get(0));return;}
  int bits=Math.max(minBits,32-Integer.numberOfLeadingZeros(palette.size()-1)), per=64/bits;
  need(data.length==(n+per-1)/per,"unexpected palette packing");
  long mask=(1L<<bits)-1;
  for(int i=0;i<n;i++){int index=(int)((data[i/per]>>>(i%per*bits))&mask);need(index<palette.size(),"palette index");out.set(start+i,palette.get(index));}
 }
}
