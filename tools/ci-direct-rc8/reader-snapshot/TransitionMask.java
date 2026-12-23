package com.oniimediaworks.firstlightworld;
import java.util.*;
/** Whole resolved grade mask -> exact Euclidean distance field, exterior flood only.
 *  Does not sample any world or derive city geometry per generated chunk.
 */
final class TransitionMask {
 private static final int INF=1_000_000_000;
 private final WorldManifest manifest;
 private final int xmin,zmin,w,h;
 private final BitSet anchors,protectedColumns,external;
 private final int[] squared,nearest,anchorGround;
 TransitionMask(WorldManifest m,CityOperations ops){
  manifest=m;
  xmin=m.minX()-m.transitionWidth();zmin=m.minZ()-m.transitionWidth();
  w=Math.toIntExact((long)m.maxX()-m.minX()+1+2L*m.transitionWidth());
  h=Math.toIntExact((long)m.maxZ()-m.minZ()+1+2L*m.transitionWidth());
  if(w<1||h<1||w>8192||h>8192||(long)w*h>4_000_000L)throw new IllegalArgumentException("transition raster exceeds bounded area");
  anchors=new BitSet(w*h);protectedColumns=new BitSet(w*h);external=new BitSet(w*h);anchorGround=new int[w*h];
  var wet=new BitSet(w*h);
  for(var c:ops.cityChunks()){
   var p=ops.cityChunk(c.x(),c.z());
   for(var mask:p.gradeMask())for(int lx=mask.x0();lx<=mask.x1();lx++)for(int lz=mask.z0();lz<=mask.z1();lz++)
     {int i=index(c.x()*16+lx,c.z()*16+lz);anchors.set(i);anchorGround[i]=p.groundY(lx,lz,m.cityGradeY());}
   for(var op:p.operations())for(int lx=op.x0();lx<=op.x1();lx++)for(int lz=op.z0();lz<=op.z1();lz++){
     int i=index(c.x()*16+lx,c.z()*16+lz);protectedColumns.set(i);
     // An explicit water basin at grade or below is not a dry grade anchor; preserve the planned basin.
     if((op.state().equals("minecraft:water")||op.state().startsWith("minecraft:water["))&&op.y0()<=m.cityGradeY())wet.set(i);
   }
  }
  protectedColumns.or(anchors);
  for(var c:ops.shoreChunks()){var cols=CityOperations.ownedColumns(ops.shoreChunk(c.x(),c.z()));for(int bit=cols.nextSetBit(0);bit>=0;bit=cols.nextSetBit(bit+1)){int i=indexOrAbsent(c.x()*16+bit%16,c.z()*16+bit/16);if(i>=0)protectedColumns.set(i);}}
  anchors.andNot(wet);
  if(anchors.isEmpty())throw new IllegalArgumentException("transition has no resolved dry grading anchors");
  // Exterior-connected flood ignores planned-water barriers but never writes their columns.
  // Enclosed ungraded parks/pockets remain natural; a harbor connected to the exterior can transition
  // only outside protected/explicit plan positions.
  int[] queue=new int[w*h];int head=0,tail=0;
  for(int x=0;x<w;x++){tail=offer(x,queue,tail);tail=offer((h-1)*w+x,queue,tail);}
  for(int z=1;z<h-1;z++){tail=offer(z*w,queue,tail);tail=offer(z*w+w-1,queue,tail);}
  while(head<tail){int i=queue[head++],x=i%w,z=i/w;
   if(x>0)tail=offer(i-1,queue,tail);if(x+1<w)tail=offer(i+1,queue,tail);
   if(z>0)tail=offer(i-w,queue,tail);if(z+1<h)tail=offer(i+w,queue,tail);
  }
  var distances=field(w,h,anchors);squared=distances.squared();nearest=distances.nearest();
 }
 private int offer(int i,int[] q,int tail){
  if(!anchors.get(i)&&!external.get(i)){external.set(i);q[tail++]=i;}
  return tail;
 }
 private int index(int x,int z){
  if(x<xmin||z<zmin||x>=xmin+w||z>=zmin+h)throw new IllegalArgumentException("outside resolved transition raster");
  return (z-zmin)*w+x-xmin;
 }
 private int indexOrAbsent(int x,int z){
  return x<xmin||z<zmin||x>=xmin+w||z>=zmin+h?-1:(z-zmin)*w+x-xmin;
 }
 double distance(int x,int z){int i=indexOrAbsent(x,z);return i<0?Double.POSITIVE_INFINITY:StrictMath.sqrt(squared[i]);}
 boolean eligible(int x,int z){
  int i=indexOrAbsent(x,z);
  return i>=0&&external.get(i)&&!protectedColumns.get(i)&&squared[i]>0&&squared[i]<(long)manifest.transitionWidth()*manifest.transitionWidth();
 }
 int target(int x,int z,int nativeY){
  int i=indexOrAbsent(x,z);if(i<0||nearest[i]<0)return nativeY;
  return TransitionBlend.target(anchorGround[nearest[i]],manifest.transitionWidth(),distance(x,z),nativeY);
 }
 boolean touchesChunk(int cx,int cz){
  for(int lx=0;lx<16;lx++)for(int lz=0;lz<16;lz++)if(eligible(cx*16+lx,cz*16+lz))return true;
  return false;
 }
 int dryAnchorCount(){return anchors.cardinality();}
 int protectedCount(){return protectedColumns.cardinality();}
 long eligibleCount(){return java.util.stream.IntStream.range(0,w*h).filter(i->external.get(i)&&!protectedColumns.get(i)&&squared[i]>0&&squared[i]<(long)manifest.transitionWidth()*manifest.transitionWidth()).count();}
 record Field(int[] squared,int[] nearest){}
 static int[] distanceField(int w,int h,BitSet mask){return field(w,h,mask).squared();}
 static Field field(int w,int h,BitSet mask){
  int[] horizontal=new int[w*h],horizontalAnchor=new int[w*h],result=new int[w*h],nearest=new int[w*h];
  Arrays.fill(horizontalAnchor,-1);Arrays.fill(nearest,-1);
  // Per-row squared horizontal distance to nearest anchor, two linear sweeps.
  for(int z=0;z<h;z++){
   int last=-INF;
   for(int x=0;x<w;x++){int i=z*w+x;if(mask.get(i))last=x;int d=x-last;horizontal[i]=last<0?INF:d*d;if(last>=0)horizontalAnchor[i]=z*w+last;}
   last=INF;
   for(int x=w-1;x>=0;x--){int i=z*w+x;if(mask.get(i))last=x;int d=last-x;if(last<w&&d*d<horizontal[i]){horizontal[i]=d*d;horizontalAnchor[i]=z*w+last;}}
  }
  // Lower envelope of 1D parabolas in vertical direction; exact integer output.
  int[] v=new int[h];double[] breaks=new double[h+1];
  for(int x=0;x<w;x++){
   int k=-1;
   for(int q=0;q<h;q++){
    int fq=horizontal[q*w+x];if(fq>=INF)continue;
    double s=Double.NEGATIVE_INFINITY;
    while(k>=0){int vk=v[k];s=((double)fq+(long)q*q-horizontal[vk*w+x]-(long)vk*vk)/(2.0*(q-vk));if(s>breaks[k])break;k--;}
    k++;v[k]=q;breaks[k]=k==0?Double.NEGATIVE_INFINITY:s;breaks[k+1]=Double.POSITIVE_INFINITY;
   }
   if(k<0){for(int z=0;z<h;z++)result[z*w+x]=INF;continue;}
   int p=0;
   for(int z=0;z<h;z++){while(p<k&&breaks[p+1]<z)p++;int dz=z-v[p];result[z*w+x]=horizontal[v[p]*w+x]+dz*dz;nearest[z*w+x]=horizontalAnchor[v[p]*w+x];}
  }
  return new Field(result,nearest);
 }
}
