package com.oniimediaworks.firstlightworld;
/** Pure deterministic rounded-rectangle smoothstep blend. All distances in block columns. */
public final class TransitionBlend {
 private TransitionBlend(){}
 public static double distance(WorldManifest m,int x,int z) {
  long dx=Math.max(0,Math.max((long)m.minX()-x,(long)x-m.maxX()));
  long dz=Math.max(0,Math.max((long)m.minZ()-z,(long)z-m.maxZ()));
  return StrictMath.hypot(dx,dz);
 }
 public static boolean apron(WorldManifest m,int x,int z,boolean planned) {
  if(planned||m.zone(x,z)!=WorldManifest.Zone.CITY)return false;
  return Math.min(Math.min(x-m.minX(),m.maxX()-x),Math.min(z-m.minZ(),m.maxZ()-z))<4;
 }
 public static boolean eligible(WorldManifest m,int x,int z,boolean planned) {
  if(m.transitionWidth()==0)return false;
  double d=distance(m,x,z);
  return d==0?apron(m,x,z,planned):d<m.transitionWidth();
 }
 /** Exact original target at or beyond outer boundary; deterministic at chunk and signed-coordinate edges. */
 public static int target(WorldManifest m,int x,int z,int nativeHeight) {
  return target(m.cityGradeY(),m.transitionWidth(),distance(m,x,z),nativeHeight);
 }
 public static int target(int grade,int width,double d,int nativeHeight){
  if(width==0||d>=width)return nativeHeight;
  double t=d/width,smooth=t*t*(3-2*t);
  return (int)StrictMath.round(grade+(nativeHeight-grade)*smooth);
 }
}
