package com.oniimediaworks.wwlboundary.detached;
import java.util.*;
import java.util.function.Predicate;
/** Bounded exact native solid bank contact; admission callback excludes all
 * authored columns, unknown material, and native fluids. No writes. */
final class NativeBankSupport{
 record Voxel(int x,int y,int z){}
 static boolean hasAnchor(int x,int z,int bottom,int top,Predicate<Voxel> anchoredVoxel){
  final int[][] cardinal={{1,0,0},{-1,0,0},{0,0,1},{0,0,-1},{0,1,0},{0,-1,0}};
  Set<Voxel> visited=new HashSet<>();ArrayDeque<Voxel> queue=new ArrayDeque<>();
  for(int[] m:cardinal)if(m[1]==0)for(int y=bottom;y<=top;y++){
   var p=new Voxel(x+m[0],y,z+m[2]);
   if(anchoredVoxel.test(p)&&visited.add(p))queue.add(p);
  }
  while(!queue.isEmpty()){
   var p=queue.remove();var below=new Voxel(p.x,p.y-1,p.z);
   // Same two-solid-depth anchor rule as before; the exact native
   // contact leading to that anchor can follow a short rising bank.
   if(anchoredVoxel.test(below)&&(p.y<=top||anchoredVoxel.test(new Voxel(p.x,p.y-2,p.z))))return true;
   for(int[] m:cardinal){
    var q=new Voxel(p.x+m[0],p.y+m[1],p.z+m[2]);
    if(Math.abs(q.x-x)+Math.abs(q.z-z)>4||q.y<bottom-3||q.y>top+3||visited.contains(q))continue;
    if(anchoredVoxel.test(q)&&visited.add(q))queue.add(q);
   }
  }
  return false;
 }
}
