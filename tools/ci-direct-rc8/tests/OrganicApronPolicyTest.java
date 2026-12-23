package com.oniimediaworks.wwlboundary;
import static com.oniimediaworks.wwlboundary.OrganicApronPolicy.*;
public final class OrganicApronPolicyTest{
 public static void main(String[] args){
   long s=42L;
   for(int x=-50;x<=50;x+=5)for(int z=-50;z<=50;z+=5){
      if(weight(s,x,z,0,48)!=0||weight(s,x,z,48,48)!=1)throw new AssertionError("edge mismatch");
      if(limits(s,x,z,0,48,true).densityPermille()!=240||limits(s,x,z,0,48,false).densityPermille()!=580||
         limits(s,x,z,48,48,true).densityPermille()!=1000||limits(s,x,z,0,48,true).maxHeight()!=4)
         throw new AssertionError("density/size endpoint");
   }
   if(weight(s,-11,9,20,48)==weight(55,-11,9,20,48)||weight(s,-11,9,20,48)==weight(s,101,9,20,48))
      throw new AssertionError("seed/location noise not used");
   double a=weight(s,-11,9,20,48),b=weight(s,-10,9,20,48);
   if(a!=weight(s,-11,9,20,48)||!(a>0&&a<1))throw new AssertionError("synthetic deterministic interior weight");
   if(Math.abs(a-b)>.1)throw new AssertionError("noise discontinuity");
   System.out.println("OrganicApronPolicy PASS: nonzero near-edge density, smaller near-wall limits, exact native outer policy endpoint, seed-stable smooth spatial variation.");
 }
}
