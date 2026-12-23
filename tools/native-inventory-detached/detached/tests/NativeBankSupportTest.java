package com.oniimediaworks.wwlboundary.detached;
import java.util.Set;
import com.oniimediaworks.wwlboundary.detached.NativeBankSupport.Voxel;
public final class NativeBankSupportTest{
 public static void main(String[] args){
  Voxel face=new Voxel(0,63,1),upper=new Voxel(0,64,1),edge=new Voxel(-1,64,1),base=new Voxel(-1,63,1);
  if(!NativeBankSupport.hasAnchor(0,0,63,63,Set.of(face,upper,edge,base,new Voxel(-1,62,1))::contains))throw new AssertionError("continuous rising bank");
  if(NativeBankSupport.hasAnchor(0,0,63,63,Set.of(face,new Voxel(-2,64,1),new Voxel(-2,63,1),new Voxel(-2,62,1))::contains))throw new AssertionError("disconnected anchor");
  if(NativeBankSupport.hasAnchor(0,0,63,63,Set.of(face,new Voxel(0,65,1))::contains))throw new AssertionError("air gap");
  if(NativeBankSupport.hasAnchor(0,0,63,63,Set.of(face,upper)::contains))throw new AssertionError("floating pair");
  if(!NativeBankSupport.hasAnchor(0,0,63,63,Set.of(face,new Voxel(0,62,1))::contains))throw new AssertionError("direct anchor");
  System.out.println("PASS bounded exact native bank contact");
 }
}
