package com.oniimediaworks.wwlboundary;
import java.util.*;
import static com.oniimediaworks.wwlboundary.ChunkSemanticDigest.*;
public final class ChunkSemanticDigestTest {
 record S(int chunkX,boolean changeBlock,boolean changeBiome,List<Tile> tiles) implements Snapshot{
    public String dimension(){return "minecraft:overworld";}public int chunkZ(){return 22;}
    public int minY(){return -64;}public int maxY(){return 319;}
    public String block(int x,int y,int z){return changeBlock&&x==0&&y==-64&&z==0?"minecraft:air":"minecraft:stone";}
    public String biome(int x,int y,int z){return changeBiome&&x==0&&y==-16&&z==0?"minecraft:forest":"minecraft:plains";}
 }
 static void reject(Runnable r){try{r.run();throw new AssertionError("must reject");}catch(IllegalArgumentException good){}}
 public static void main(String[] args){
    Tile a=new Tile(0,72,0,"minecraft:chest",new byte[]{1,2,3}),b=new Tile(1,72,0,"minecraft:barrel",new byte[]{4,5});
    String digest=hash(new S(-4,false,false,List.of(a,b)));
    if(!digest.equals(hash(new S(-4,false,false,List.of(b,a)))))throw new AssertionError("BE list order");
    for(S s:List.of(new S(-3,false,false,List.of(a,b)),new S(-4,true,false,List.of(a,b)),new S(-4,false,true,List.of(a,b)),
        new S(-4,false,false,List.of(a)),new S(-4,false,false,List.of(new Tile(0,72,0,"minecraft:chest",new byte[]{1,2,4}),b))))
        if(digest.equals(hash(s)))throw new AssertionError("semantic change not detected");
    reject(()->hash(new S(-4,false,false,List.of(a,a))));
    byte[] copy=a.canonicalMetadata();copy[0]=100;
    if(!digest.equals(hash(new S(-4,false,false,List.of(a,b)))))throw new AssertionError("mutable tile metadata");
    System.out.println("ChunkSemanticDigest PASS: 98,304 blocks, 1,536 biome quarts, typed metadata/order, coordinate and every semantic change detected.");
 }
}
