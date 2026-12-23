package com.oniimediaworks.wwlboundary.detached;

import com.oniimediaworks.wwlboundary.AnalyticalTerrainSampler;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Ordered sparse NOISE_ONLY scouting. Approximate site ranking, never
 * final terrain, placement evidence, global optimum, or physical generation. */
public final class NativeSeedScout {
 private NativeSeedScout(){}
 @FunctionalInterface interface HeightSource{Heights sample(int x,int z);}
 public record Heights(int surfaceY,int oceanFloorY){}
 public record Window(int minX,int maxX,int minZ,int maxZ,int orientation,int samples,int wetSamples,int relief,long heightVarianceNumerator,long meanSlopePermille,long score,String tie){}
 public record Result(List<Window> ranked,int uniqueNoiseSamples,int considered,String stage){
  public Result{ranked=List.copyOf(ranked);}
 }
 public static Result rank(VirtualTerrainSource source,int minX,int maxX,int minZ,int maxZ,int cityWidth,int cityLength,int ring,int lattice,int candidateStride,int limit){
  return source.scout(minX,maxX,minZ,maxZ,cityWidth,cityLength,ring,lattice,candidateStride,limit);
 }
 private static int aligned(int n){return Math.multiplyExact(Math.floorDiv(Math.addExact(n,15),16),16);}
 private static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
 static Result rankInternal(AnalyticalTerrainSampler.Identity identity,HeightSource source,int minX,int maxX,int minZ,int maxZ,int cw,int cl,int ring,int lattice,int stride,int limit){
  long width=(long)maxX-minX+1,len=(long)maxZ-minZ+1;
  if(width<=0||len<=0||width>16384||len>16384||width*len>16_000_000L||
     Math.floorMod(minX,16)!=0||Math.floorMod(minZ,16)!=0||Math.floorMod(maxX,16)!=15||Math.floorMod(maxZ,16)!=15||
     cw<16||cl<16||cw>4096||cl>4096||ring<0||ring>512||
     lattice<16||lattice>128||lattice%16!=0||stride<lattice||stride%lattice!=0||limit<1||limit>16)
   throw new IllegalArgumentException("bounded sparse scout settings");
  int w=aligned(Math.addExact(cw,2*ring)),h=aligned(Math.addExact(cl,2*ring));
  Map<Long,Heights> samples=new HashMap<>();
  Comparator<Window> order=Comparator.comparingLong(Window::score).thenComparing(Window::tie);
  // Avoid exhausting the shortlist on near-identical translations: one
  // deterministic winner per 256-block origin bucket and orientation.
  Map<String,Window> regional=new HashMap<>();
  int considered=0;
  for(int orientation=0;orientation<(w==h?1:2);orientation++){
   int ww=orientation==0?w:h,hh=orientation==0?h:w;
   if(ww>width||hh>len)continue;
   int lastX=maxX-ww+1,lastZ=maxZ-hh+1;
   for(int x=minX;x<=lastX;x+=stride)for(int z=minZ;z<=lastZ;z+=stride){
    if(++considered>16384)throw new IllegalArgumentException("too many sparse scout windows");
    int n=0,wet=0,lo=Integer.MAX_VALUE,hi=Integer.MIN_VALUE;long sum=0,squares=0,edges=0,slope=0;
    for(int sx=x+lattice/2;sx<x+ww;sx+=lattice)for(int sz=z+lattice/2;sz<z+hh;sz+=lattice){
     Heights here=obtain(samples,source,sx,sz);int gy=here.oceanFloorY();
     if(here.surfaceY()>gy)wet++;
     lo=Math.min(lo,gy);hi=Math.max(hi,gy);sum+=gy;squares+=(long)gy*gy;n++;
     if(sx+lattice<x+ww){slope+=Math.abs((long)gy-obtain(samples,source,sx+lattice,sz).oceanFloorY());edges++;}
     if(sz+lattice<z+hh){slope+=Math.abs((long)gy-obtain(samples,source,sx,sz+lattice).oceanFloorY());edges++;}
    }
    if(n<4)continue;
    long variance=Math.max(0,n*squares-sum*sum),meanSlope=edges==0?0:slope*1000/edges;
    // Integer score: wet fraction first, then local relief/roughness;
    // heuristic not equivalent to final site planner.
    long score=1000000L*wet/n + 1000L*(hi-lo) + variance*100/(n*(long)n) + 10*meanSlope;
    String tie=RegistryFingerprint.sha(("wwl-sparse-noise-scout/v1:"+identity.seed()+":"+x+":"+z+":"+orientation).getBytes(StandardCharsets.UTF_8));
    Window candidate=new Window(x,x+ww-1,z,z+hh-1,orientation*90,n,wet,hi-lo,variance,meanSlope,score,tie);
    String bucket=orientation+":"+Math.floorDiv(x-minX,256)+":"+Math.floorDiv(z-minZ,256);
    regional.merge(bucket,candidate,(a,b)->order.compare(a,b)<=0?a:b);
   }
  }
  var out=new ArrayList<>(regional.values());out.sort(order);
  return new Result(out.subList(0,Math.min(limit,out.size())),samples.size(),considered,"NOISE_ONLY_SCOUT_NOT_FINAL");
 }
 private static Heights obtain(Map<Long,Heights> cache,HeightSource source,int x,int z){
  long key=key(x,z);Heights value=cache.get(key);if(value!=null)return value;
  if(cache.size()>=65536)throw new IllegalArgumentException("sparse scout sample limit");
  value=Objects.requireNonNull(source.sample(x,z));
  if(value.surfaceY()< -65||value.surfaceY()>319||value.oceanFloorY()< -65||value.oceanFloorY()>value.surfaceY())
   throw new IllegalArgumentException("unqualified native base-height sample");
  cache.put(key,value);return value;
 }
}
