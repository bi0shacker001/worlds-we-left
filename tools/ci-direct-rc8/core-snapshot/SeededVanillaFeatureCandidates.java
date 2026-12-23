package com.oniimediaworks.wwlboundary;

import java.util.*;
import static com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.*;

/** A small, explicit vanilla-compatible authored vegetation policy, not Mojang's native
 * weighted feature tables or exact native tree/mushroom shapes. Pure analytical candidate
 * distributor: actual world seed + pinned terrain, biome and per-feature identities.
 * Terrains are immutable, feature-free surfaces. No chunk loading or native callbacks.
 */
public final class SeededVanillaFeatureCandidates {
    public static final int MAX_RADIUS=3;
    public static final int GRID=7;
    public enum Kind { OAK, BIRCH, RED_MUSHROOM, BROWN_MUSHROOM }
    /** Density multiplier, 0..1000, from the globally frozen organic apron field. */
    public record Surface(int groundY,String biome,String surfaceState,int densityPermille,int smallDensityPermille,int maxHeight,int maxRadius) {
        public Surface(int y,String biome,String state,int density){this(y,biome,state,density,density,8,MAX_RADIUS);}
        public Surface {
            Objects.requireNonNull(biome);Objects.requireNonNull(surfaceState);
            if(densityPermille<0||densityPermille>1000||smallDensityPermille<0||smallDensityPermille>1000||maxHeight<1||maxHeight>64||maxRadius<1||maxRadius>64)throw new IllegalArgumentException("invalid density");
        }
    }
    public interface Terrain {
        Pin pin();
        boolean complete(Rect area);
        Surface surface(int x,int z);
        String state(Pos p);
        int minY();
        int maxY();
    }
    // Explicit 1.21.1 vanilla-compatible policy only. Unknown biome is not silently populated.
    private record Policy(int density,Kind... kinds) {}
    private static Policy policy(String biome){
        return switch(biome){
            case "minecraft:plains","minecraft:sunflower_plains","minecraft:meadow"->new Policy(100,Kind.OAK,Kind.BIRCH);
            case "minecraft:forest","minecraft:flower_forest"->new Policy(760,Kind.OAK,Kind.OAK,Kind.BIRCH);
            case "minecraft:birch_forest","minecraft:old_growth_birch_forest"->new Policy(780,Kind.BIRCH);
            case "minecraft:dark_forest"->new Policy(950,Kind.OAK,Kind.OAK,Kind.RED_MUSHROOM,Kind.BROWN_MUSHROOM);
            case "minecraft:mushroom_fields"->new Policy(850,Kind.RED_MUSHROOM,Kind.BROWN_MUSHROOM);
            default->new Policy(0);
        };
    }
    private static long mix(long z){z=(z^(z>>>30))*0xbf58476d1ce4e5b9L;z=(z^(z>>>27))*0x94d049bb133111ebL;return z^(z>>>31);}
    private static long gridSeed(long seed,int gx,int gz){return mix(seed^mix((long)gx*0x9e3779b97f4a7c15L)^mix((long)gz*0xd1b54a32d192ed03L)^0x57574c4654523031L);}
    private static int bounded(long n,int bound){return (int)Long.remainderUnsigned(n,bound);}
    private static boolean air(String s){return s.equals("minecraft:air")||s.equals("minecraft:cave_air");}
    private static String block(String state){return state.split("\\[",2)[0];}
    private static boolean soil(String s){return Set.of("minecraft:grass_block","minecraft:dirt","minecraft:coarse_dirt","minecraft:podzol","minecraft:mycelium","minecraft:rooted_dirt").contains(block(s));}
    private static boolean treeSoil(String s){return soil(s)&&!block(s).equals("minecraft:mycelium");}
    private static boolean support(String s){return soil(s)||Set.of("minecraft:stone","minecraft:deepslate","minecraft:gravel","minecraft:sand").contains(block(s));}
    private static String requiredState(Terrain t,Pos p){String s=t.state(p);if(s==null)throw new IllegalArgumentException("unknown terrain state: "+p);return s;}
    /**
     * Enumerate every canonical jittered grid origin in a requested origin rectangle.
     * The region resolver separately requires the 4R evidence halo. The original terrain
     * snapshot and policy must not change between calls for neighboring target slices.
     */
    public static List<Candidate> enumerate(Terrain t,Rect origins){
        if(t.minY()>=t.maxY()||!t.complete(origins.expand(MAX_RADIUS)))throw new IllegalArgumentException("incomplete feature terrain");
        Pin pin=t.pin();ArrayList<Candidate> out=new ArrayList<>();
        long nx=(long)Math.floorDiv(origins.maxX(),GRID)-Math.floorDiv(origins.minX(),GRID)+1;
        long nz=(long)Math.floorDiv(origins.maxZ(),GRID)-Math.floorDiv(origins.minZ(),GRID)+1;
        if(nx>10000||nz>10000||nx*nz>100000)throw new IllegalArgumentException("candidate enumeration exceeds bound");
        for(int gz=Math.floorDiv(origins.minZ(),GRID);gz<=Math.floorDiv(origins.maxZ(),GRID);gz++)
            for(int gx=Math.floorDiv(origins.minX(),GRID);gx<=Math.floorDiv(origins.maxX(),GRID);gx++){
                long n=gridSeed(pin.worldSeed(),gx,gz);
                int x=Math.addExact(Math.multiplyExact(gx,GRID),bounded(n,GRID));
                int z=Math.addExact(Math.multiplyExact(gz,GRID),bounded(mix(n),GRID));
                if(!origins.contains(new Pos(x,0,z)))continue;
                Surface s=Objects.requireNonNull(t.surface(x,z),"unknown biome/surface");
                Policy p=policy(s.biome());
                int density=p.density()*s.densityPermille()/1000;
                if(p.kinds().length==0||bounded(mix(n^0x1234abL),1000)>=density)continue;
                Kind k=p.kinds()[bounded(mix(n^0x1137e5L),p.kinds().length)];
                Candidate c=construct(t,s,x,z,k,mix(n^0x7777bfL));if(c!=null)out.add(c);
            }
        // Separate deterministic small-groundcover lattice, not clipped trees.
        enumerateSmall(t,origins,out);
        if(!pin.equals(t.pin()))throw new IllegalArgumentException("terrain/registry inputs drifted");
        out.sort(Comparator.comparing(Candidate::key));
        return List.copyOf(out);
    }
    private static String[] smallKinds(String biome){
      return switch(biome){
       case "minecraft:plains","minecraft:sunflower_plains","minecraft:meadow"->new String[]{"short_grass","short_grass","dandelion","poppy","azure_bluet"};
       case "minecraft:forest","minecraft:flower_forest","minecraft:birch_forest","minecraft:old_growth_birch_forest"->new String[]{"fern","short_grass","short_grass","dandelion"};
       case "minecraft:dark_forest"->new String[]{"fern","short_grass","short_grass"};
       case "minecraft:mushroom_fields"->new String[]{"brown_mushroom","red_mushroom"};
       default->new String[0];};
    }
    private static void enumerateSmall(Terrain t,Rect origins,List<Candidate> out){
      final int smallGrid=4;
      long nx=(long)Math.floorDiv(origins.maxX(),smallGrid)-Math.floorDiv(origins.minX(),smallGrid)+1;
      long nz=(long)Math.floorDiv(origins.maxZ(),smallGrid)-Math.floorDiv(origins.minZ(),smallGrid)+1;
      if(nx>10000||nz>10000||nx*nz>100000)throw new IllegalArgumentException("small feature enumeration exceeds bound");
      for(int gz=Math.floorDiv(origins.minZ(),smallGrid);gz<=Math.floorDiv(origins.maxZ(),smallGrid);gz++)
       for(int gx=Math.floorDiv(origins.minX(),smallGrid);gx<=Math.floorDiv(origins.maxX(),smallGrid);gx++){
        long n=gridSeed(t.pin().worldSeed()^0x534d414c4c464c4fL,gx,gz);
        int x=Math.addExact(Math.multiplyExact(gx,smallGrid),bounded(n,smallGrid));
        int z=Math.addExact(Math.multiplyExact(gz,smallGrid),bounded(mix(n),smallGrid));
        if(!origins.contains(new Pos(x,0,z)))continue;
        Surface surface=Objects.requireNonNull(t.surface(x,z),"unknown small feature surface");
        String[] species=smallKinds(surface.biome());int density=420*surface.smallDensityPermille()/1000;
        if(species.length==0||bounded(mix(n^0x99813L),1000)>=density)continue;
        String kind=species[bounded(mix(n^0x4421L),species.length)];int gy=surface.groundY();
        if(gy<=t.minY()||gy>=t.maxY())continue;
        String base=requiredState(t,new Pos(x,gy,z));
        if(!block(base).equals(block(surface.surfaceState())))throw new IllegalArgumentException("small surface evidence mismatch");
        boolean shroom=kind.endsWith("_mushroom");
        if(!(shroom?soil(base):treeSoil(base))||!support(requiredState(t,new Pos(x,gy-1,z))))continue;
        Pos origin=new Pos(x,gy+1,z);if(!air(requiredState(t,origin)))continue;
        out.add(new Candidate("minecraft:"+kind+":wwl-small-v1:"+x+","+(gy+1)+","+z,origin,Map.of(origin,"minecraft:"+kind)));
       }
    }
    private static Candidate construct(Terrain t,Surface s,int x,int z,Kind k,long seed){
        int gy=s.groundY();if(gy<=t.minY()||gy>t.maxY()-10)return null;
        boolean shroom=k==Kind.RED_MUSHROOM||k==Kind.BROWN_MUSHROOM;
        if(!Objects.equals(block(requiredState(t,new Pos(x,gy,z))),block(s.surfaceState())))throw new IllegalArgumentException("surface report disagrees with terrain");
        if(!(shroom?soil(s.surfaceState()):treeSoil(s.surfaceState()))||!support(requiredState(t,new Pos(x,gy-1,z))))return null;
        int y=gy+1,h=Math.min(5+bounded(seed,3),s.maxHeight()-1),radius=Math.min(MAX_RADIUS,s.maxRadius());
        if(h<3)return null;
        Map<Pos,String> cells=shroom?mushroom(x,y,z,h,k,radius):tree(x,y,z,h,k,seed,radius);
        for(Pos pos:cells.keySet()){
            if(pos.y()<t.minY()||pos.y()>t.maxY()||!air(requiredState(t,pos)))return null;
        }
        String id="minecraft:"+k.name().toLowerCase(Locale.ROOT)+":wwl-v1:"+x+","+y+","+z;
        return new Candidate(id,new Pos(x,y,z),cells);
    }
    private static Map<Pos,String> tree(int x,int y,int z,int h,Kind k,long seed,int radius){
        String type=k==Kind.BIRCH?"birch":"oak";Map<Pos,String> cells=new HashMap<>();
        for(int dy=0;dy<h;dy++)cells.put(new Pos(x,y+dy,z),"minecraft:"+type+"_log[axis=y]");
        for(int dy=h-3;dy<=h;dy++){
            int r=Math.min(radius,dy>=h-1?1:2);
            for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++){
                if(Math.abs(dx)==r&&Math.abs(dz)==r&&(dy>=h-1||bounded(mix(seed^((long)dx<<32)^dz^dy),4)==0))continue;
                Pos p=new Pos(x+dx,y+dy,z+dz);if(cells.containsKey(p))continue;
                // Shortest six-neighbor path to the vertical trunk. Crown is contiguous.
                int distance=Math.min(7,Math.abs(dx)+Math.abs(dz)+Math.max(0,dy-h+1));
                cells.put(p,"minecraft:"+type+"_leaves[distance="+Math.max(1,distance)+",persistent=false,waterlogged=false]");
            }
        }
        return cells;
    }
    private static String faceState(String block,Pos p,Set<Pos> shape){
        return "minecraft:"+block+"[down="+!shape.contains(new Pos(p.x(),p.y()-1,p.z()))+
                ",east="+!shape.contains(new Pos(p.x()+1,p.y(),p.z()))+
                ",north="+!shape.contains(new Pos(p.x(),p.y(),p.z()-1))+
                ",south="+!shape.contains(new Pos(p.x(),p.y(),p.z()+1))+
                ",up="+!shape.contains(new Pos(p.x(),p.y()+1,p.z()))+
                ",west="+!shape.contains(new Pos(p.x()-1,p.y(),p.z()))+"]";
    }
    private static Map<Pos,String> mushroom(int x,int y,int z,int h,Kind k,int radius){
        Map<Pos,String> cells=new HashMap<>();Set<Pos> stem=new HashSet<>(),cap=new HashSet<>();
        for(int dy=0;dy<h;dy++)stem.add(new Pos(x,y+dy,z));
        int top=y+h;
        if(k==Kind.BROWN_MUSHROOM){
            for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++)
                if(Math.abs(dx)+Math.abs(dz)<2*radius)cap.add(new Pos(x+dx,top,z+dz));
        }else{
            int r=Math.min(2,radius);
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)cap.add(new Pos(x+dx,top,z+dz));
            for(int yy=top-2;yy<top;yy++)for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++)
                if((Math.abs(dx)==r||Math.abs(dz)==r)&&Math.abs(dx)+Math.abs(dz)<2*r)cap.add(new Pos(x+dx,yy,z+dz));
            // Fill shoulder ring so cap sides and roof connect by face adjacency.
            for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++)
                if(Math.abs(dx)+Math.abs(dz)<2*r)cap.add(new Pos(x+dx,top-1,z+dz));
        }
        stem.removeAll(cap);
        Set<Pos> shape=new HashSet<>(stem);shape.addAll(cap);
        for(Pos p:stem)cells.put(p,faceState("mushroom_stem",p,shape));
        String b=k==Kind.RED_MUSHROOM?"red_mushroom_block":"brown_mushroom_block";
        for(Pos p:cap)cells.put(p,faceState(b,p,shape));
        return cells;
    }
}
