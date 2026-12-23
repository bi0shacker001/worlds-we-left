package com.oniimediaworks.wwlboundary;

import java.util.*;
import static com.oniimediaworks.wwlboundary.WorldGenerationPolicy.*;
import static com.oniimediaworks.wwlboundary.WorldGenerationPolicy.Stage.*;
import static com.oniimediaworks.wwlboundary.WorldGenerationPolicy.Mode.*;
import static com.oniimediaworks.wwlboundary.WorldGenerationPolicy.Presence.*;

public final class WorldGenerationPolicyTest {
    static final String W="wwl:test", OW="minecraft:overworld", OLD="example:old", ABYSS="example:abyss";
    static final String FEATURES="minecraft:worldgen/placed_feature", STRUCTURES_REG="minecraft:worldgen/structure";
    static final String D="a".repeat(64);
    static Rule rule(Stage s,String reg,String id,Mode m,Presence p){ return new Rule(s,reg,id,m,p); }
    static Key key(Stage s,String reg,String id){return new Key(s,reg,id);}
    static Capability cert(Key k,Mode m){return new Capability(k,"test:fixture",D,Set.of(m),true,true,true);}
    static RegistrySnapshot reg(Set<Key> keys,Map<Key,Capability> caps){
        return new RegistrySnapshot("test:adapter","exact-test-version",D,keys,caps);
    }
    static void eq(Object a,Object b){if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
    static void invalid(Runnable f){try{f.run();throw new AssertionError("expected invalid");}catch(IllegalArgumentException ok){}}
    public static void main(String[] args){
        Key oak=key(VEGETATION,FEATURES,"minecraft:oak");
        Key lava=key(OTHER_FEATURES,FEATURES,"minecraft:lake_lava");
        Key ore=key(ORES,FEATURES,"minecraft:ore_diamond");
        Key mod=key(STRUCTURES,STRUCTURES_REG,"examplemod:city");
        Key other=key(STRUCTURES,STRUCTURES_REG,"examplemod:other");
        Key wrongStage=key(OTHER_FEATURES,STRUCTURES_REG,"examplemod:city");
        Key missing=key(STRUCTURES,STRUCTURES_REG,"optional:missing");
        Rule oakRule=rule(VEGETATION,FEATURES,"minecraft:*",REGIONAL_PLAN,OPTIONAL);
        Rule exclude=rule(OTHER_FEATURES,FEATURES,"minecraft:lake_lava",DENY,OPTIONAL);
        Rule generic=rule(OTHER_FEATURES,FEATURES,"minecraft:*",REGIONAL_PLAN,OPTIONAL);
        Rule oreRule=rule(ORES,FEATURES,"minecraft:*",REGIONAL_PLAN,OPTIONAL);
        Rule modDeny=rule(STRUCTURES,STRUCTURES_REG,"examplemod:*",DENY,OPTIONAL);
        Rule modAllow=rule(STRUCTURES,STRUCTURES_REG,"examplemod:city",REGIONAL_PLAN,OPTIONAL);
        Rule missingRule=rule(STRUCTURES,STRUCTURES_REG,"optional:missing",REGIONAL_PLAN,OPTIONAL);
        Dimension overworld=new Dimension(W,OW,List.of(oakRule,exclude,generic,oreRule));
        Dimension old=new Dimension(W,OLD,List.of(modDeny,modAllow,missingRule));
        Dimension abyss=new Dimension(W,ABYSS,List.of());
        Config config=new Config(1,List.of(overworld,old,abyss));
        var registry=reg(Set.of(oak,lava,ore,mod,other,wrongStage),Map.of(oak,cert(oak,REGIONAL_PLAN),
            ore,cert(ore,REGIONAL_PLAN),mod,cert(mod,REGIONAL_PLAN)));
        eq(decide(config,W,OW,oak,registry).verdict(),Verdict.REGIONAL_PLAN);
        eq(decide(config,W,OW,ore,registry).verdict(),Verdict.REGIONAL_PLAN);
        eq(decide(config,W,OW,lava,registry).reason(),"explicit-exclusion");
        eq(decide(config,W,OW,mod,registry).verdict(),Verdict.DENIED);
        eq(decide(config,W,OLD,mod,registry).verdict(),Verdict.REGIONAL_PLAN);
        eq(decide(config,W,OLD,other,registry).verdict(),Verdict.DENIED);
        eq(decide(config,W,OLD,wrongStage,registry).verdict(),Verdict.DENIED);
        eq(decide(config,W,ABYSS,mod,registry).verdict(),Verdict.DENIED);
        eq(decide(config,W,OLD,missing,registry).verdict(),Verdict.ABSENT_OPTIONAL);
        eq(validate(config,W,OLD,registry).ready(),true);
        eq(validate(config,W,OW,registry).ready(),true);
        eq(validate(config,"other:world",OW,registry).ready(),false);
        // Registry identity is exact; installed mod alone or an incomplete certificate is unsafe.
        eq(validate(config,W,OLD,reg(Set.of(mod),Map.of())).ready(),false);
        var incomplete=new Capability(mod,"test:fixture",D,Set.of(REGIONAL_PLAN),false,true,true);
        eq(validate(config,W,OLD,reg(Set.of(mod),Map.of(mod,incomplete))).ready(),false);
        var absent=reg(Set.of(),Map.of());
        eq(validate(config,W,OLD,absent).ready(),true);
        Config require=new Config(1,List.of(new Dimension(W,OLD,List.of(rule(STRUCTURES,STRUCTURES_REG,
            "examplemod:city",REGIONAL_PLAN,REQUIRED)))));
        eq(validate(require,W,OLD,absent).ready(),false);
        Config requireNamespace=new Config(1,List.of(new Dimension(W,OLD,List.of(rule(STRUCTURES,STRUCTURES_REG,
            "examplemod:*",REGIONAL_PLAN,REQUIRED)))));
        eq(validate(requireNamespace,W,OLD,absent).ready(),false);
        var reordered=new Config(1,List.of(abyss,old,new Dimension(W,OW,List.of(oreRule,generic,exclude,oakRule))));
        eq(policyDigest(config),policyDigest(reordered));
        eq(policyDigest(config).equals(policyDigest(require)),false);
        invalid(()->new Config(9,List.of()));
        invalid(()->new Config(1,List.of(old,old)));
        invalid(()->new Dimension(W,OW,List.of(oakRule,oakRule)));
        invalid(()->rule(VEGETATION,FEATURES,"*:*",REGIONAL_PLAN,OPTIONAL));
        invalid(()->rule(VEGETATION,FEATURES,"minecraft:*",DENY,REQUIRED));
        invalid(()->reg(Set.of(oak),Map.of(oak,cert(ore,REGIONAL_PLAN))));
        System.out.println("WorldGenerationPolicy test PASS");
    }
}
