package com.oniimediaworks.wwl.youerprobe;
public final class NativeRefinementTest{
 public static void main(String[] args){
  check(YouerCityPlan.refinementAllowed(16,1,17));
  check(!YouerCityPlan.refinementAllowed(16,1,18));
  check(!YouerCityPlan.refinementAllowed(16,0,17));
  check(!YouerCityPlan.refinementAllowed(32,2,33));
  check(!YouerCityPlan.refinementAllowed(16,3,17));
  check(YouerCityPlan.refinementColumnBudget(97747,64)==64);
  check(YouerCityPlan.refinementColumnBudget(10000,64)==10);
  check(YouerCityPlan.refinementColumnBudget(999,64)==1);
  check(YouerCityPlan.refinementColumnBudget(97747,0)==0);
  System.out.println("WWL local native refinement boundary tests PASS; actual full native support checked in resolve");
 }
 static void check(boolean b){if(!b)throw new AssertionError();}
}
