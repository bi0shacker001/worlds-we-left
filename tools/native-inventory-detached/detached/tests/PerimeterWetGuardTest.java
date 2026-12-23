package com.oniimediaworks.wwlboundary.detached;
import java.util.*;
import java.util.function.*;
public final class PerimeterWetGuardTest{
 static final IntFunction<String> N=y->y<=60?"minecraft:stone":y<=63?"minecraft:water[level=0]":"minecraft:air";
 static final Predicate<String> SOLID=s->s!=null&&!PerimeterWetGuard.air(s)&&!s.startsWith("minecraft:water");
 static void refuse(Runnable r){try{r.run();throw new AssertionError("unsafe wet wall admitted");}catch(IllegalArgumentException expected){}}
 public static void main(String[] args){
  var pier=new PerimeterWetGuard.Column(0,0,60,63,true);var deck=new PerimeterWetGuard.Column(1,0,60,63,false);
  Map<Integer,String> p=new HashMap<>();
  for(int y=61;y<=67;y++)p.put(y,"minecraft:stone_bricks");
  p.put(68,"minecraft:air");p.put(69,"minecraft:air");
  PerimeterWetGuard.validate(pier,p,N,SOLID);
  PerimeterWetGuard.validate(deck,Map.of(67,"minecraft:stone_bricks",68,"minecraft:air"),N,SOLID);
  PerimeterWetGuard.validate(deck,Map.of(67,"minecraft:stone_brick_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]",68,"minecraft:air"),N,s->SOLID.test(s)&&!s.contains("_stairs"));
  refuse(()->PerimeterWetGuard.validate(deck,p,N,SOLID));
  PerimeterWetGuard.validate(pier,p,y->y==62?"minecraft:water[level=1]":N.apply(y),SOLID);
  PerimeterWetGuard.validate(deck,Map.of(67,"minecraft:stone_bricks",68,"minecraft:air"),y->y==59?"minecraft:cave_air":N.apply(y),SOLID);
  refuse(()->PerimeterWetGuard.validate(pier,p,y->y==59?"minecraft:cave_air":N.apply(y),SOLID));
  refuse(()->PerimeterWetGuard.validate(pier,p,y->y==62?"minecraft:lava[level=0]":N.apply(y),SOLID));
  refuse(()->PerimeterWetGuard.validate(pier,p,y->y==66?"minecraft:oak_log[axis=y]":N.apply(y),SOLID));
  var gap=new HashMap<>(p);gap.remove(65);refuse(()->PerimeterWetGuard.validate(pier,gap,N,SOLID));
  var lava=new HashMap<>(p);lava.put(62,"minecraft:lava[level=0]");refuse(()->PerimeterWetGuard.validate(pier,lava,N,SOLID));
  System.out.println("PASS exact source-water pier, air deck, all unsafe cases refused");
 }
}
