package com.oniimediaworks.wwlboundary;

import java.util.*;
import static com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.*;

public final class RegionalFeaturePlannerTest {
    static final String DIGEST="0".repeat(64), LEAF="minecraft:oak_leaves[persistent=true]", LOG="minecraft:oak_log[axis=y]";
    static final Pin PIN=new Pin(42L,"wwl/0.1",DIGEST,DIGEST,DIGEST);
    static final Rect A=new Rect(-16,0,-1,15),B=new Rect(0,0,15,15);
    static Pos p(int x,int y,int z){return new Pos(x,y,z);}
    static Candidate feature(String id,int x,int z,Pos... points){
        Map<Pos,String> f=new HashMap<>(); f.put(p(x,73,z),LOG);
        for(Pos point:points)f.put(point,LEAF);
        return new Candidate(id,p(x,73,z),f);
    }
    static final Candidate cross=feature("oak:boundary",-1,3,p(-1,74,3),p(0,74,3),p(1,74,3));
    static final Candidate local=feature("oak:interior",10,5,p(11,74,5));
    static final Candidate rival=feature("oak:rival",2,3,p(1,74,3),p(0,74,3));
    static final class Ctx implements Context {
        final List<Candidate> candidates; final Map<Pos,Ownership> ownership;final boolean complete;final Map<Pos,String> committed;
        Ctx(List<Candidate> c,Map<Pos,Ownership> o,boolean complete){this(c,o,complete,Map.of());}
        Ctx(List<Candidate> c,Map<Pos,Ownership> o,boolean complete,Map<Pos,String> committed){this.candidates=c;this.ownership=o;this.complete=complete;this.committed=committed;}
        public Pin pin(){return PIN;}
        public boolean complete(Rect area){return complete;}
        public Ownership ownership(Pos p,String state){return ownership.getOrDefault(p,Ownership.AVAILABLE);}
        public Emission emission(Pos p,String s){return !committed.containsKey(p)?Emission.UNPUBLISHED:Objects.equals(committed.get(p),s)?Emission.SAME_PLAN_COMMITTED:Emission.INCONSISTENT;}
        public Collection<Candidate> enumerate(Rect r){return candidates.stream().filter(c->r.contains(c.origin())).toList();}
    }
    static Slice plan(Context c,Rect t){return RegionalFeaturePlanner.plan(c,t,4,100,1000);}
    static void eq(Object a,Object b){if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
    static void reject(Runnable r){try{r.run();throw new AssertionError("must reject");}catch(IllegalArgumentException expected){}}
    public static void main(String[] args){
        var clean=new Ctx(List.of(cross,local),Map.of(),true);
        var sa=plan(clean,A);var sb=plan(clean,B);eq(sa.acceptedIds(),Set.of(cross.key()));eq(sb.acceptedIds(),Set.of(cross.key(),local.key()));
        Map<Pos,String> joined=new HashMap<>(sb.writes()); joined.putAll(sa.writes());
        Map<Pos,String> all=new HashMap<>(cross.footprint());all.putAll(local.footprint());eq(joined,all);
        var reverse=new Ctx(List.of(local,cross),Map.of(),true);
        eq(plan(reverse,B),sb);eq(plan(reverse,A),sa);
        // Exactly committed part of SAME frozen plan is evidence, never a new write.
        var continued=new Ctx(List.of(local,cross),Map.of(),true,sa.writes());
        eq(plan(continued,B),sb);eq(plan(continued,A).writes(),Map.of());
        eq(plan(continued,A).acceptedIds(),sa.acceptedIds());
        // Immutable existing chunk: one old affected cell invalidates entire feature, even A's slice.
        var old=new Ctx(List.of(local,cross),Map.of(p(1,74,3),Ownership.OLD),true);
        eq(plan(old,A).writes(),Map.of());eq(plan(old,B).writes(),local.footprint());
        eq(plan(old,A).rejectedIds(),Set.of(cross.key()));
        // Distant root contends at the same leaf regardless of region request or enumeration order.
        var c1=new Ctx(List.of(cross,rival,local),Map.of(),true);
        var c2=new Ctx(List.of(local,rival,cross),Map.of(),true);
        var a1=plan(c1,A);var b1=plan(c1,B);eq(plan(c2,B),b1);eq(plan(c2,A),a1);
        Map<Pos,String> conflict=new HashMap<>(a1.writes());conflict.putAll(b1.writes());
        Map<Pos,String> expected=new HashMap<>(b1.acceptedIds().contains(cross.key())?cross.footprint():rival.footprint());expected.putAll(local.footprint());
        eq(conflict,expected);
        // Different complete regional evidence-window digests cannot reorder competition.
        Context otherEvidence=new Context(){
            public Pin pin(){return new Pin(PIN.worldSeed(),PIN.engineVersion(),"1".repeat(64),PIN.registryDigest(),PIN.rulesDigest());}
            public boolean complete(Rect r){return true;}
            public Ownership ownership(Pos p,String s){return Ownership.AVAILABLE;}
            public Emission emission(Pos p,String s){return Emission.UNPUBLISHED;}
            public Collection<Candidate> enumerate(Rect r){return c1.enumerate(r);}
        };
        eq(plan(otherEvidence,A).writes(),a1.writes());eq(plan(otherEvidence,B).writes(),b1.writes());

        eq(plan(new Ctx(List.of(cross,rival,local),Map.of(),true,a1.writes()),B),b1);
        reject(()->plan(new Ctx(List.of(local,cross),Map.of(),true,Map.of(p(-1,73,3),"minecraft:stone")),B));
        reject(()->plan(new Ctx(List.of(cross),Map.of(p(1,74,3),Ownership.UNKNOWN),true),A));
        reject(()->plan(new Ctx(List.of(cross),Map.of(),false),A));
        reject(()->plan(new Ctx(List.of(cross,cross),Map.of(),true),A));
        reject(()->plan(new Ctx(List.of(feature("oversize",-1,3,p(7,74,3))),Map.of(),true),A));
        System.out.println("RegionalFeaturePlanner PASS: whole cross-border feature, reverse order, old boundary reject, stable conflict, unknown/duplicate/oversize fail-closed");
    }
}
