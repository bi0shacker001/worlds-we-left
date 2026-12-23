package com.oniimediaworks.wwlboundary;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Canonical exact full-height block, biome and typed block-entity publication hash.
 * Never hash mutable region headers, timestamps, lighting or entity tick order to certify
 * semantic terrain identity. Typed metadata encoder must normalize equivalent
 * serialization and preserve exact meaningful NBT types/values; unsupported BE is a
 * blocker, not silently excluded. No world access from this core.
 */
public final class ChunkSemanticDigest {
    private ChunkSemanticDigest(){}
    public record Tile(int localX,int y,int localZ,String registryId,byte[] canonicalMetadata){
        public Tile{
            if(localX<0||localX>15||localZ<0||localZ>15||!registryId.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||
                canonicalMetadata==null||canonicalMetadata.length>1_048_576)
                throw new IllegalArgumentException("invalid typed BE evidence");
            canonicalMetadata=canonicalMetadata.clone();
        }
        @Override public byte[] canonicalMetadata(){return canonicalMetadata.clone();}
    }
    public interface Snapshot{
        String dimension();
        int chunkX();
        int chunkZ();
        int minY();
        int maxY();
        /** Exact namespaced block state with all properties explicitly canonicalized. */
        String block(int localX,int y,int localZ);
        /** Horizontal local quart coordinates 0..3, absolute signed vertical quart. */
        String biome(int localQuartX,int quartY,int localQuartZ);
        /** Complete typed BE list (including empty inventories), content normalization
         * defined by exact adapter version; unsupported metadata throws. */
        Collection<Tile> tiles();
    }
    private static void str(DataOutputStream d,String s)throws IOException{
        if(s==null||s.length()>10000)throw new IllegalArgumentException("missing/excessive exact state");
        byte[] b=s.getBytes(StandardCharsets.UTF_8);d.writeInt(b.length);d.write(b);
    }
    private static final java.util.regex.Pattern ID_PATTERN=java.util.regex.Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final java.util.regex.Pattern STATE_PATTERN=java.util.regex.Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+(\\[[a-z0-9_=,.-]+\\])?");
    private static boolean id(String s){return s!=null&&ID_PATTERN.matcher(s).matches();}
    private static boolean state(String s){return s!=null&&STATE_PATTERN.matcher(s).matches();}
    private static void token(DataOutputStream out,String value,Map<String,byte[]> cache,boolean biome)throws IOException{
        if(value==null||value.length()>10000)throw new IllegalArgumentException("missing/excessive state token");
        byte[] encoded=cache.get(value);
        if(encoded==null){
            if(!(biome?id(value):state(value)))throw new IllegalArgumentException("incomplete exact snapshot token");
            if(cache.size()>8192)throw new IllegalArgumentException("too many distinct states in chunk");
            encoded=value.getBytes(StandardCharsets.UTF_8);cache.put(value,encoded);
        }
        out.writeInt(encoded.length);out.write(encoded);
    }
    public static String hash(Snapshot s){
        String dimension=s.dimension();int cx=s.chunkX(),cz=s.chunkZ(),min=s.minY(),max=s.maxY();
        if(!id(dimension)||min>max||(long)max-min>2048)
            throw new IllegalArgumentException("invalid chunk snapshot limits");
        try{
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            DataOutputStream out=new DataOutputStream(new java.security.DigestOutputStream(OutputStream.nullOutputStream(),md));
            str(out,"wwl-semantic-chunk/v1");
            str(out,dimension);out.writeInt(cx);out.writeInt(cz);out.writeInt(min);out.writeInt(max);
            Map<String,byte[]> blocks=new HashMap<>(),biomes=new HashMap<>();
            for(int y=min;y<=max;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++)
                token(out,s.block(x,y,z),blocks,false);
            for(int q=Math.floorDiv(min,4);q<=Math.floorDiv(max,4);q++)
                for(int z=0;z<4;z++)for(int x=0;x<4;x++)
                    token(out,s.biome(x,q,z),biomes,true);
            List<Tile> tiles=new ArrayList<>(Objects.requireNonNull(s.tiles()));
            if(tiles.size()>65536)throw new IllegalArgumentException("too many block entities");
            tiles.sort(Comparator.comparingInt(Tile::y).thenComparingInt(Tile::localZ).thenComparingInt(Tile::localX));
            out.writeInt(tiles.size());long size=0;
            Tile previous=null;
            for(Tile t:tiles){
                if(t.y<min||t.y>max||(previous!=null&&t.y==previous.y&&t.localX==previous.localX&&t.localZ==previous.localZ))
                    throw new IllegalArgumentException("out-of-range or duplicate tile evidence");
                previous=t;
                out.writeInt(t.localX);out.writeInt(t.y);out.writeInt(t.localZ);str(out,t.registryId);
                byte[] b=t.canonicalMetadata();size+=b.length;if(size>64*1024*1024L)throw new IllegalArgumentException("tile evidence exceeds bound");
                out.writeInt(b.length);out.write(b);
            }
            if(!dimension.equals(s.dimension())||cx!=s.chunkX()||cz!=s.chunkZ()||min!=s.minY()||max!=s.maxY())throw new IllegalArgumentException("snapshot identity drift");
            out.flush();return HexFormat.of().formatHex(md.digest());
        }catch(IOException|java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
}
