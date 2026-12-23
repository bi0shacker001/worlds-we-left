package com.oniimediaworks.firstlightworld;

import java.io.IOException;
import java.nio.file.*;
import java.security.*;
import java.util.HexFormat;
import com.google.gson.*;

/** Read-only shared world policy contract. The exact manifest bytes and layout digest are bound to a world. */
public record WorldManifest(int schemaVersion,String generatorVersion,long worldSeed,
                            int minX,int maxX,int minZ,int maxZ,int cityGradeY,
                            int transitionWidth,boolean seams,int bandBlocks,int maxDelta,
                            String seamPolicy,String layoutDigest,String manifestDigest,LifecyclePolicy lifecycle,String cityOperationsDigest,String cityGenerationPolicy,String cityBiome,Reserve reserve,String elevationPolicy,Basements basements,Shoreline shoreline,Apron apron) {
    public WorldManifest(int schemaVersion,String generatorVersion,long worldSeed,int minX,int maxX,int minZ,int maxZ,int cityGradeY,int transitionWidth,boolean seams,int bandBlocks,int maxDelta,String seamPolicy,String layoutDigest,String manifestDigest,LifecyclePolicy lifecycle,String cityOperationsDigest,String cityGenerationPolicy,String cityBiome,Reserve reserve,String elevationPolicy,Basements basements){this(schemaVersion,generatorVersion,worldSeed,minX,maxX,minZ,maxZ,cityGradeY,transitionWidth,seams,bandBlocks,maxDelta,seamPolicy,layoutDigest,manifestDigest,lifecycle,cityOperationsDigest,cityGenerationPolicy,cityBiome,reserve,elevationPolicy,basements,null,null);}
    public record Apron(String digest,String profileDigest){public Apron{if(!validDigest(digest)||!validDigest(profileDigest))throw new IllegalArgumentException("invalid apron pin");}}
    public record Shoreline(int minX,int maxX,int minZ,int maxZ,int waterLevel,String profileDigest,String resolvedDigest,String chunksDigest){
      public Shoreline{if(minX>maxX||minZ>maxZ||minX< -29_999_000||maxX>29_999_000||minZ< -29_999_000||maxZ>29_999_000||(long)maxX-minX+1>1024||(long)maxZ-minZ+1>1024||waterLevel< -59||waterLevel>311||!validDigest(profileDigest)||!validDigest(resolvedDigest)||!validDigest(chunksDigest))throw new IllegalArgumentException("invalid shoreline envelope/provenance");}
      public boolean contains(int x,int z){return x>=minX&&x<=maxX&&z>=minZ&&z<=maxZ;}
    }
    private static boolean validDigest(String s){return s!=null&&s.matches("[a-f0-9]{64}");}
    public record Basements(boolean enabled,int minY) {
        public Basements{if(minY< -64||minY>319)throw new IllegalArgumentException("invalid belowground min Y");}
    }
    public record Reserve(int minX,int maxX,int minZ,int maxZ) {
        public Reserve{if(minX>maxX||minZ>maxZ)throw new IllegalArgumentException("invalid natural reserve");}
        public boolean contains(int x,int z){return x>=minX&&x<=maxX&&z>=minZ&&z<=maxZ;}
        boolean intersectsChunk(int cx,int cz){long x=(long)cx*16,z=(long)cz*16;return x<=maxX&&x+15>=minX&&z<=maxZ&&z+15>=minZ;}
    }
    public enum Zone { CITY, TRANSITION, EXTERIOR, MIXED }
    public static WorldManifest read(Path manifest,Path cityLayout)throws IOException {
        byte[] bytes=Files.readAllBytes(manifest);
        var root=JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        if(integer(root,"schema_version")!=1)throw new IllegalArgumentException("unsupported manifest schema");
        var rules=root.getAsJsonObject("rules");
        if(!"vanilla-seeded".equals(rules.get("base_generator").getAsString()))throw new IllegalArgumentException("not a native seeded donor");
        var bounds=root.getAsJsonArray("city_bounds");
        if(bounds.size()!=4)throw new IllegalArgumentException("expected [minX,maxX,minZ,maxZ]");
        int x0=number(bounds.get(0)).intValueExact(),x1=number(bounds.get(1)).intValueExact(),z0=number(bounds.get(2)).intValueExact(),z1=number(bounds.get(3)).intValueExact();
        int grade=integer(root,"city_grade_y"),transition=integer(rules,"transition_width");
        var seam=rules.getAsJsonObject("seam");
        int band=integer(seam,"band_blocks"),delta=integer(seam,"max_delta");
        boolean enabled=seam.get("enabled").getAsBoolean();
        String policy=seam.get("policy").getAsString(),version=root.get("generator_version").getAsString(),digest=root.get("city_layout_sha256").getAsString();
        if(x0>x1||z0>z1||x0< -29_999_000||x1>29_999_000||z0< -29_999_000||z1>29_999_000||
          transition<0||transition>512||band<1||band>8||delta<1||delta>4||
          !("preview".equals(policy)||"apply".equals(policy))||version.isBlank()||grade< -64||grade>319)
            throw new IllegalArgumentException("manifest rules exceed implemented safety bounds");
        if(!sha(Files.readAllBytes(cityLayout)).equals(digest))throw new IllegalArgumentException("city layout digest mismatch");
        String opsDigest=root.has("city_operations_sha256")?root.get("city_operations_sha256").getAsString():"";
        String cityPolicy=rules.has("city")&&rules.getAsJsonObject("city").has("generation_policy")?rules.getAsJsonObject("city").get("generation_policy").getAsString():"preview";
        String cityBiome=rules.has("city")&&rules.getAsJsonObject("city").has("biome")?rules.getAsJsonObject("city").get("biome").getAsString():"minecraft:plains";
        if(!cityBiome.matches("minecraft:[a-z0-9_]+"))throw new IllegalArgumentException("invalid vanilla city biome");
        if(!("preview".equals(cityPolicy)||"apply".equals(cityPolicy)||"fresh-test".equals(cityPolicy))||
          !opsDigest.isEmpty()&&!opsDigest.matches("[a-f0-9]{64}")||!"preview".equals(cityPolicy)&&opsDigest.isEmpty())throw new IllegalArgumentException("invalid city generation policy");
        String elevationPolicy=rules.has("city")&&rules.getAsJsonObject("city").has("elevation_policy")?rules.getAsJsonObject("city").get("elevation_policy").getAsString():"flat-grade-v1";
        if(!("flat-grade-v1".equals(elevationPolicy)||"shared-graded-field-v1".equals(elevationPolicy)))throw new IllegalArgumentException("unknown city elevation policy");
        Basements basements=new Basements(false,-64);
        if(rules.has("city")&&rules.getAsJsonObject("city").has("basements")){
          var b=rules.getAsJsonObject("city").getAsJsonObject("basements");
          boolean active=b.get("enabled").getAsBoolean();
          basements=new Basements(active,active||b.has("min_y")?integer(b,"min_y"):-64);
        }
        if(basements.enabled()&&!"fresh-test".equals(cityPolicy))throw new IllegalArgumentException("basements require explicit fresh-test generation");
        Reserve reserve=null;
        if(rules.has("city")&&rules.getAsJsonObject("city").has("natural_reserve_bounds")){
          var r=rules.getAsJsonObject("city").getAsJsonArray("natural_reserve_bounds");
          if(r.size()!=4)throw new IllegalArgumentException("invalid reserve bounds");
          reserve=new Reserve(number(r.get(0)).intValueExact(),number(r.get(1)).intValueExact(),number(r.get(2)).intValueExact(),number(r.get(3)).intValueExact());
        }
        Shoreline shoreline=null;
        if(rules.has("shoreline")){var sh=rules.getAsJsonObject("shoreline");
          if(sh.get("enabled").getAsBoolean()){
           if(!"fresh-test".equals(cityPolicy)&&!"preview".equals(cityPolicy))throw new IllegalArgumentException("shoreline fresh-test only");
           var sb=sh.getAsJsonArray("bounds"); if(sb.size()!=4)throw new IllegalArgumentException("shoreline bounds");
           shoreline=new Shoreline(number(sb.get(0)).intValueExact(),number(sb.get(1)).intValueExact(),number(sb.get(2)).intValueExact(),number(sb.get(3)).intValueExact(),integer(sh,"water_level"),sh.get("profile_sha256").getAsString(),sh.get("resolved_sha256").getAsString(),sh.get("chunks_sha256").getAsString());
          }
        }
        Apron apron=null;
        if(rules.has("apron")){var ap=rules.getAsJsonObject("apron");
          if(ap.get("enabled").getAsBoolean()){
            if(!"fresh-test".equals(cityPolicy)&&!"preview".equals(cityPolicy))throw new IllegalArgumentException("apron requires fresh-test");
            apron=new Apron(ap.get("sha256").getAsString(),ap.get("profile_sha256").getAsString());
            if(shoreline!=null&&!shoreline.profileDigest().equals(apron.profileDigest()))throw new IllegalArgumentException("shoreline/apron donor mismatch");
          }
        }
        return new WorldManifest(1,version,number(root.get("world_seed")).longValueExact(),
           x0,x1,z0,z1,grade,transition,enabled,band,delta,policy,digest,sha(bytes),LifecyclePolicy.parse(rules),opsDigest,cityPolicy,cityBiome,reserve,elevationPolicy,basements,shoreline,apron);
    }
    private static java.math.BigDecimal number(JsonElement e){
        if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException("expected JSON numeric field");
        return e.getAsBigDecimal();
    }
    private static int integer(JsonObject root,String k){return number(root.get(k)).intValueExact();}
    static String sha(byte[] bytes) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    public Zone zone(int x,int z) {
        long dx=Math.max(0,Math.max((long)minX-x,(long)x-maxX)),dz=Math.max(0,Math.max((long)minZ-z,(long)z-maxZ));
        if(dx==0&&dz==0)return Zone.CITY;
        return Math.max(dx,dz)<=transitionWidth?Zone.TRANSITION:Zone.EXTERIOR;
    }
    /** Every cell is classified so boundary chunks cannot accidentally run an exterior overlay. */
    public Zone chunkZone(int cx,int cz) {
        if(Math.abs((long)cx)>1_875_001||Math.abs((long)cz)>1_875_001)throw new IllegalArgumentException("chunk outside world bounds");
        int x=cx*16,z=cz*16;Zone first=zone(x,z);
        for(int dx=0;dx<16;dx++)for(int dz=0;dz<16;dz++)if(zone(x+dx,z+dz)!=first)return Zone.MIXED;
        return first;
    }
    public void verifySeed(long actualSeed){
        if(actualSeed!=worldSeed)throw new IllegalArgumentException("manifest seed mismatch");
    }
    /** Never silently switch rules in a previously bound world. A separate migration tool is required. */
    public void bind(Path directory,java.util.UUID worldUid,long seed)throws IOException {
        verifySeed(seed);
        Files.createDirectories(directory);
        Path binding=directory.resolve(worldUid+".binding");
        String exact="schema="+schemaVersion+"\nseed="+worldSeed+"\nmanifest="+manifestDigest+"\nlayout="+layoutDigest+"\n";
        if(Files.exists(binding)) {
           if(!Files.readString(binding).equals(exact)) throw new IllegalArgumentException("world is bound to different immutable rules; explicit migration required");
           return;
        }
        try { Files.writeString(binding,exact,StandardOpenOption.CREATE_NEW,StandardOpenOption.SYNC); }
        catch(FileAlreadyExistsException e) { if(!Files.readString(binding).equals(exact))throw new IllegalArgumentException("world binding changed concurrently"); }
    }
}
