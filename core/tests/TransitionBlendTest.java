package com.oniimediaworks.firstlightworld;
public final class TransitionBlendTest {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var m=new WorldManifest(1,"test",42,-362,137,-272,227,72,48,false,6,3,"preview","","",new LifecyclePolicy(false,"protective",true,true,null,1),"","fresh-test","minecraft:plains",null,"flat-grade-v1",new WorldManifest.Basements(false,-64));
  check(!TransitionBlend.apron(m,-362,0,true));
  check(TransitionBlend.apron(m,-362,0,false));
  check(!TransitionBlend.apron(m,-350,0,false));
  check(TransitionBlend.target(m,-362,0,45)==72);
  check(TransitionBlend.target(m,-363,0,45)==72);
  int prev=72;
  for(int d=1;d<48;d++){int next=TransitionBlend.target(m,-362-d,0,45);check(next<=prev&&next>=45);prev=next;}
  check(TransitionBlend.target(m,-410,0,45)==45);
  check(!TransitionBlend.eligible(m,-410,0,false));
  check(TransitionBlend.target(m,185,0,102)==102);
  check(TransitionBlend.target(m,-387,-297,45)==TransitionBlend.target(m,162,252,45));
  check(!TransitionBlend.eligible(m,-410,-320,false));
  check(TransitionBlend.target(m,-370,-16,63)==TransitionBlend.target(m,-370,-15,63));
  System.out.println("Transition smoothstep, negative/cross-chunk symmetry, exact outer donor and apron exclusions passed");
 }
}
