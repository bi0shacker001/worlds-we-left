package com.oniimediaworks.wwlboundary;

import java.util.*;
import static com.oniimediaworks.wwlboundary.NativeOriginPolicy.*;
import static com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.Pos;

public final class NativeOriginPolicyTest{
 static final String D="a".repeat(64),P="b".repeat(64);
 static final Pin PIN=new Pin(42L,"minecraft:overworld",D,D,P);
 static final Pos STEM=new Pos(-1,73,0),NEST=new Pos(-1,74,0),CROWN=new Pos(0,74,0),SUPPORT=new Pos(-1,72,0);
 static final byte[] NBT={1,2,3};
 static String sha(byte[] b){try{return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(b));}catch(Exception e){throw new IllegalStateException(e);}}
 static Origin origin(Source source,boolean complete,boolean sideEffects,boolean replay){
    return new Origin(PIN,"tree:native:01","minecraft:oak",source,complete,sideEffects,
        Map.of(STEM,"minecraft:oak_log[axis=y]",NEST,"minecraft:bee_nest[facing=north,honey_level=0]",CROWN,"minecraft:oak_leaves[distance=1,persistent=false,waterlogged=false]"),
        Map.of(SUPPORT,"minecraft:grass_block[snowy=false]"),Set.of(NEST),
        List.of(new NativeMetadata(NEST,"minecraft:beehive",NBT,sha(NBT),"bee-test/v1",replay)),D);
 }
 static Cell cell(Ownership o,String s,boolean tile){return new Cell(o,s,tile?MetadataIntent.PRESERVE_NATIVE:MetadataIntent.NONE,o==Ownership.COMMITTED_SAME_PLAN);}
 static Map<Pos,Cell> fresh(Origin o){
    Map<Pos,Cell> m=new HashMap<>();o.blocks().forEach((p,s)->m.put(p,cell(Ownership.FRESH_FEATURE_OWNED,s,p.equals(NEST))));
    m.put(SUPPORT,cell(Ownership.FRESH_NATIVE_UNOWNED,o.supports().get(SUPPORT),false));return m;
 }
 record Ctx(Pin pin,Map<Pos,Cell> cells) implements Context{
    public Cell finalCell(Pos p){return cells.get(p);}
 }
 static void eq(Object x,Object y){if(!Objects.equals(x,y))throw new AssertionError(x+" != "+y);}
 static void blocked(Decision d){eq(d.action(),Action.BLOCKED);eq(d.freshNativeBlocks(),Map.of());eq(d.freshNativeMetadata(),List.of());eq(d.nonInstantiation(),Set.of());}
 public static void main(String[] args){
    Origin o=origin(Source.CERTIFIED_PRISTINE_GENERATOR_GROUP,true,true,true);
    var c=fresh(o);var grant=new OmissionGrant(P,originDigest(o),o.blocks().keySet());
    var kept=decide(o,new Ctx(PIN,c),Optional.empty());
    eq(kept.action(),Action.PRESERVE_WHOLE);eq(kept.freshNativeBlocks(),o.blocks());eq(kept.freshNativeMetadata().size(),1);
    eq(chunkSlice(kept,-1,0).blocks().size(),2);eq(chunkSlice(kept,0,0).blocks().size(),1);
    // Same-plan already committed source half is immutable evidence, not replay.
    c.put(CROWN,cell(Ownership.COMMITTED_SAME_PLAN,o.blocks().get(CROWN),false));
    var cont=decide(o,new Ctx(PIN,c),Optional.empty());
    eq(cont.action(),Action.PRESERVE_WHOLE);eq(cont.freshNativeBlocks().size(),2);
    c.put(NEST,new Cell(Ownership.FRESH_FEATURE_OWNED,"minecraft:air",MetadataIntent.REPLACE_AUTHORED,false));
    blocked(decide(o,new Ctx(PIN,c),Optional.of(grant))); // cannot omit committed half
    c.put(CROWN,cell(Ownership.FRESH_NATIVE_UNOWNED,o.blocks().get(CROWN),false));
    blocked(decide(o,new Ctx(PIN,c),Optional.of(grant))); // cannot clip unowned half
    c.put(CROWN,cell(Ownership.FRESH_FEATURE_OWNED,o.blocks().get(CROWN),false));
    blocked(decide(o,new Ctx(PIN,c),Optional.empty()));
    blocked(decide(o,new Ctx(PIN,c),Optional.of(new OmissionGrant(P,originDigest(o),Set.of(NEST)))));
    var omit=decide(o,new Ctx(PIN,c),Optional.of(grant));
    eq(omit.action(),Action.OMIT_WHOLE_FRESH_ORIGIN);eq(omit.nonInstantiation(),o.blocks().keySet());
    eq(omit.freshNativeMetadata(),List.of());eq(chunkSlice(omit,-1,0).nonInstantiation().size(),2);
    for(Origin unknown:List.of(origin(Source.INFERRED_PRISTINE_RECORD,true,true,true),origin(Source.UNKNOWN,true,true,true),
       origin(Source.CERTIFIED_PRISTINE_GENERATOR_GROUP,false,true,true),origin(Source.CERTIFIED_PRISTINE_GENERATOR_GROUP,true,false,true),
       origin(Source.CERTIFIED_PRISTINE_GENERATOR_GROUP,true,true,false)))
       blocked(decide(unknown,new Ctx(PIN,fresh(unknown)),Optional.empty()));
    Origin old=origin(Source.AUTHORITATIVE_OLD,false,false,false);var oldCells=fresh(old);
    old.blocks().forEach((p,s)->oldCells.put(p,cell(Ownership.OLD_FOREIGN,s,p.equals(NEST))));
    eq(decide(old,new Ctx(PIN,oldCells),Optional.empty()).action(),Action.PRESERVE_OLD_IN_PLACE);
    oldCells.put(CROWN,cell(Ownership.FRESH_FEATURE_OWNED,old.blocks().get(CROWN),false));
    blocked(decide(old,new Ctx(PIN,oldCells),Optional.empty()));
    var supportChanged=fresh(o);supportChanged.put(SUPPORT,cell(Ownership.FRESH_NATIVE_UNOWNED,"minecraft:air",false));
    blocked(decide(o,new Ctx(PIN,supportChanged),Optional.empty()));
    var drift=new Pin(PIN.seed(),PIN.dimension(),D,D,D);
    blocked(decide(o,new Ctx(drift,fresh(o)),Optional.empty()));
    System.out.println("NativeOriginPolicy PASS: exact whole compatible group and typed replay, shared cross-chunk slice, prior same-plan no writes, owned whole fresh omission only explicit grant, unowned/old/unknown/unverified never clip or copy.");
 }
}
