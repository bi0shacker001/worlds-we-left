package com.oniimediaworks.wwlboundary;
import java.util.*;
import static com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.*;
import static com.oniimediaworks.wwlboundary.SeededVanillaFeatureCandidates.*;
public final class SeededVanillaFeatureCandidatesTest {
 static final String H="a".repeat(64);
 record Analytical(long s,String biome,int density,Pos blocked) implements Terrain {
    public Pin pin(){return new Pin(s,"wwl-test",H,H,H);}
    public boolean complete(Rect b){return true;}
    public int minY(){return -64;}public int maxY(){return 319;}
    public Surface surface(int x,int z){return new Surface(72,biome,"minecraft:grass_block[snowy=false]",density);}
    public String state(Pos p){if(p.equals(blocked))return "minecraft:stone";return p.y()>72?"minecraft:air":p.y()==72?"minecraft:grass_block[snowy=false]":"minecraft:dirt";}
 }
 record Ctx(Analytical t,Map<Pos,String> committed) implements Context {
    public Pin pin(){return t.pin();}public boolean complete(Rect r){return t.complete(r);}
    public Ownership ownership(Pos p,String n){return Ownership.AVAILABLE;}
    public Emission emission(Pos p,String n){return !committed.containsKey(p)?Emission.UNPUBLISHED:committed.get(p).equals(n)?Emission.SAME_PLAN_COMMITTED:Emission.INCONSISTENT;}
    public Collection<Candidate> enumerate(Rect bounds){return SeededVanillaFeatureCandidates.enumerate(t,bounds);}
 }
 static void eq(Object a,Object b){if(!Objects.equals(a,b))throw new AssertionError();}
 static Slice plan(Context c,Rect r){return RegionalFeaturePlanner.plan(c,r,MAX_RADIUS,10000,1000000);}
 public static void main(String[] a){
    var terrain=new Analytical(8397010567049089709L,"minecraft:dark_forest",1000,null);
    var all=new Rect(-64,-64,63,63);var features=enumerate(terrain,all);
    if(features.size()<100||features.stream().noneMatch(c->c.key().contains("mushroom"))||features.stream().noneMatch(c->c.key().contains("oak")))throw new AssertionError("missing species");
    var no=enumerate(new Analytical(5,"minecraft:dark_forest",0,null),all);
    eq(no.size(),0);eq(enumerate(terrain,all),features);
    if(enumerate(new Analytical(1,"minecraft:dark_forest",1000,null),all).equals(features))throw new AssertionError("seed ignored");
    // Check species shape exact full support and face connectivity; no unanchored voxel allowed.
    for(Candidate c:features){
        Set<Pos> pending=new HashSet<>(c.footprint().keySet());ArrayDeque<Pos> q=new ArrayDeque<>();q.add(c.origin());pending.remove(c.origin());
        while(!q.isEmpty()){Pos p=q.removeFirst();for(int[] d:new int[][]{{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}}){Pos n=new Pos(p.x()+d[0],p.y()+d[1],p.z()+d[2]);if(pending.remove(n))q.add(n);}}
        if(!pending.isEmpty())throw new AssertionError("disconnected shape "+c.key());
        for(Pos p:c.footprint().keySet())if(Math.abs(p.x()-c.origin().x())>MAX_RADIUS||Math.abs(p.z()-c.origin().z())>MAX_RADIUS||p.y()<=72)throw new AssertionError("invalid feature bounds");
    }
    var first=features.get(0);var blocked=new Analytical(terrain.s(),terrain.biome(),1000,first.origin());
    if(enumerate(blocked,all).stream().anyMatch(c->c.key().equals(first.key())))throw new AssertionError("partially placed blocked candidate");
    Rect l=new Rect(-16,0,-1,15),r=new Rect(0,0,15,15),both=new Rect(-16,0,15,15);var ctx=new Ctx(terrain,Map.of());
    var ls=plan(ctx,l);var rs=plan(ctx,r);var joined=new HashMap<>(rs.writes());joined.putAll(ls.writes());eq(joined,plan(ctx,both).writes());
    eq(plan(ctx,r),rs);eq(plan(ctx,l),ls);
    eq(plan(new Ctx(terrain,ls.writes()),r),rs);eq(plan(new Ctx(terrain,ls.writes()),l).writes(),Map.of());
    System.out.println("SeededVanillaFeatureCandidates PASS: "+features.size()+" canonical supported tree/mushroom candidates, seeded variation, density zero, entire blocked rejection, exact negative-coordinate slice union and same-plan reverse continuation.");
 }
}
