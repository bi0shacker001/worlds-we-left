package com.oniimediaworks.wwlboundary;
import java.util.*;
import static com.oniimediaworks.wwlboundary.ExteriorAudit.*;
/**
 * Conservative 3-D occupancy conditioning of exact seed donor BEFORE target generation.
 * A qualified cave-band milestone, not native density, fluid, mod structure or biome synthesis.
 * All old inputs immutable. Only inert qualified geology/air may be changed; all other states
 * and exact donor biome cells retained. Unknown neighbor provenance fails closed.
 */
public final class VoxelBoundaryConditioner {
 public record Voxel(int x,int y,int z){}
 public record Settings(int lowY,int highY,int band,int maxEdits){
  public Settings{if(lowY>highY||highY-lowY>128||band<1||band>4||maxEdits<1||maxEdits>16384)throw new IllegalArgumentException("bounded cave conditioning settings");}
 }
 public record Edit(Voxel position,String exactBefore,String exactAfter,boolean boundaryConstraint){}
 public record Plan(List<Edit> edits,int eligibleBoundaryCells,int unqualifiedBoundaryContacts,int cornerConflicts,int qualifiedBoundaryMismatches,int interiorEdits,
                    String donorDigest,List<String> neighborDigests){
  public Plan{edits=List.copyOf(edits);neighborDigests=List.copyOf(neighborDigests);}
 }
 private static final Set<String> SOLID=Set.of("minecraft:stone","minecraft:deepslate","minecraft:deepslate[axis=x]","minecraft:deepslate[axis=y]","minecraft:deepslate[axis=z]","minecraft:granite","minecraft:diorite","minecraft:andesite","minecraft:tuff");
 private static final Set<String> AIR=Set.of("minecraft:air","minecraft:cave_air");
 private static final int[][] D6={{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
 private static boolean qualified(Cell c){return !c.structureEvidence()&&(SOLID.contains(c.canonicalState())||AIR.contains(c.canonicalState()));}
 private static boolean solid(Cell c){return c.kind()==Kind.GEOLOGY&&SOLID.contains(c.canonicalState());}
 private static boolean fluid(Cell c){return c.kind()==Kind.WATER||c.kind()==Kind.LAVA;}
 private static boolean inside(Volume v,Voxel p){return p.x>=0&&p.x<16&&p.z>=0&&p.z<16&&p.y>=v.minY()&&p.y<=v.maxY();}
 private static Cell cell(Volume v,Voxel p){return v.at(p.x,p.y,p.z);}
 private static boolean protectedNeighborhood(Volume v,Voxel p){
  for(int[] d:D6){Voxel n=new Voxel(p.x+d[0],p.y+d[1],p.z+d[2]);if(inside(v,n)){Cell c=cell(v,n);if(fluid(c)||c.structureEvidence()||!qualified(c))return true;}}
  return false;
 }
 private static Integer coherentGround(Volume v,int x,int z){
  for(int y=v.maxY();y>=v.minY()+2;y--)if(v.at(x,y,z).kind()==Kind.GEOLOGY&&v.at(x,y-1,z).kind()==Kind.GEOLOGY&&v.at(x,y-2,z).kind()==Kind.GEOLOGY)return y;
  return null;
 }
 public static Plan condition(Volume donor,List<Neighbor> neighbors,Settings s){
  if(donor.provenance()!=Evidence.KNOWN_NATIVE||neighbors.size()!=8||s.lowY<donor.minY()+3||s.highY>donor.maxY()-3)throw new IllegalArgumentException("certified native cave-band donor required");
  Map<Coordinates,Neighbor> bySide=new HashMap<>();var digests=new ArrayList<String>();
  for(Neighbor n:neighbors){
   if(bySide.put(new Coordinates(n.dx(),n.dz()),n)!=null||n.availability()==Availability.UNAVAILABLE)throw new IllegalArgumentException("unknown/duplicate boundary context");
   if(n.availability()==Availability.CAPTURED){
    Volume v=n.volume();if(v.provenance()!=Evidence.KNOWN_NATIVE||!v.pin().equals(donor.pin())||v.minY()!=donor.minY()||v.maxY()!=donor.maxY()||v.coordinate().x()!=donor.coordinate().x()+n.dx()||v.coordinate().z()!=donor.coordinate().z()+n.dz())throw new IllegalArgumentException("uncertified boundary provenance");
    digests.add(n.dx()+","+n.dz()+"="+v.digest());
   }else digests.add(n.dx()+","+n.dz()+"=confirmed-absent");
  }
  digests.sort(String::compareTo);
  var votes=new HashMap<Voxel,List<Cell>>();int excluded=0;
  for(Neighbor n:neighbors){
   if(n.availability()!=Availability.CAPTURED)continue;
   int count=n.dx()!=0&&n.dz()!=0?1:16;
   for(int i=0;i<count;i++){
    int x=n.dx()<0?0:n.dx()>0?15:i,z=n.dz()<0?0:n.dz()>0?15:i,bx=n.dx()<0?15:n.dx()>0?0:i,bz=n.dz()<0?15:n.dz()>0?0:i;
    Integer ga=coherentGround(donor,x,z),gb=coherentGround(n.volume(),bx,bz);
    for(int y=s.lowY;y<=s.highY;y++){
     Voxel p=new Voxel(x,y,z),q=new Voxel(bx,y,bz);Cell a=cell(donor,p),b=cell(n.volume(),q);
     if(ga==null||gb==null||y>Math.min(ga,gb)-4||!qualified(a)||!qualified(b)||protectedNeighborhood(donor,p)||protectedNeighborhood(n.volume(),q)){excluded++;continue;}
     votes.computeIfAbsent(p,k->new ArrayList<>()).add(b);
    }
   }
  }
  var fixed=new HashMap<Voxel,Boolean>();var changed=new HashMap<Voxel,Edit>();int conflicts=0;
  for(var entry:votes.entrySet()){
   Voxel p=entry.getKey();List<Cell> list=entry.getValue();int n=(int)list.stream().filter(VoxelBoundaryConditioner::solid).count();boolean was=solid(cell(donor,p));
   if(n!=0&&n!=list.size())conflicts++;
   boolean want=n*2==list.size()?was:n*2>list.size();fixed.put(p,want);
   if(want!=was)changed.put(p,new Edit(p,cell(donor,p).canonicalState(),want?solidState(donor,p,list):"minecraft:cave_air",true));
  }
  // Extend all face corrections simultaneously, with donor occupancy as a regularizer.
  // No categorical copying from structures, ores, surface, vegetation, fluids or unknown states.
  var seed=Map.copyOf(changed);var scores=new HashMap<Voxel,Integer>();
  for(Edit e:seed.values()){
   Voxel p=e.position;int sign=AIR.contains(e.exactAfter)?-1:1;
   for(int dx=-s.band;dx<=s.band;dx++)for(int dz=-s.band;dz<=s.band;dz++)for(int dy=-1;dy<=1;dy++){
    int dist=Math.abs(dx)+Math.abs(dz)+Math.abs(dy);
    if(dist==0||dist>=s.band)continue;
    Voxel q=new Voxel(p.x+dx,p.y+dy,p.z+dz);
    if(!inside(donor,q)||q.y<s.lowY||q.y>s.highY||q.x==0||q.x==15||q.z==0||q.z==15||fixed.containsKey(q))continue;
    if(!qualified(cell(donor,q))||protectedNeighborhood(donor,q))continue;
    Integer g=coherentGround(donor,q.x,q.z);if(g==null||q.y>g-4)continue;
    scores.merge(q,sign*(s.band-dist),Integer::sum);
   }
  }
  int interior=0;
  for(var e:scores.entrySet()){
   Voxel p=e.getKey();boolean was=solid(cell(donor,p));int score=e.getValue()+(was?s.band:-s.band);
   if(score==0||was==(score>0))continue;
   changed.put(p,new Edit(p,cell(donor,p).canonicalState(),score>0?solidState(donor,p,List.of()):"minecraft:cave_air",false));interior++;
  }
  if(changed.size()>s.maxEdits)throw new IllegalArgumentException("bounded voxel delta exceeded");
  // Require every newly added solid component to connect to an existing donor solid or a
  // certified old boundary solid. Never turn an unanchored new geology island into terrain.
  var newSolid=new HashSet<Voxel>();for(Edit e:changed.values())if(SOLID.contains(e.exactAfter))newSolid.add(e.position);
  var remaining=new HashSet<>(newSolid);
  while(!remaining.isEmpty()){
   Voxel first=remaining.iterator().next();remaining.remove(first);var q=new ArrayDeque<Voxel>();q.add(first);boolean anchored=false;
   while(!q.isEmpty()){
    Voxel p=q.removeFirst();if(Boolean.TRUE.equals(fixed.get(p)))anchored=true;
    for(int[] d:D6){Voxel n=new Voxel(p.x+d[0],p.y+d[1],p.z+d[2]);if(!inside(donor,n))continue;
     if(remaining.remove(n))q.add(n);
     else if(!newSolid.contains(n)&&solid(cell(donor,n))&&!changed.containsKey(n))anchored=true;
    }
   }
   if(!anchored)throw new IllegalArgumentException("unanchored newly created geology component");
  }
  // Reject a carve that turns a previously face-supported donor geology block into an isolated single cell.
  for(Edit e:changed.values())if(AIR.contains(e.exactAfter)){
   Voxel p=e.position;
   for(int[] d:D6){Voxel q=new Voxel(p.x+d[0],p.y+d[1],p.z+d[2]);if(!inside(donor,q)||q.x==0||q.x==15||q.z==0||q.z==15||!solid(cell(donor,q))||changed.containsKey(q))continue;
    boolean support=false;for(int[] dd:D6){Voxel n=new Voxel(q.x+dd[0],q.y+dd[1],q.z+dd[2]);if(!inside(donor,n))continue;Edit edit=changed.get(n);
     if(edit==null?cell(donor,n).kind()==Kind.GEOLOGY:SOLID.contains(edit.exactAfter)){support=true;break;}}
    if(!support)throw new IllegalArgumentException("carve would isolate donor geology");
   }
  }
  int mismatch=0;for(var e:fixed.entrySet()){Edit edit=changed.get(e.getKey());boolean actual=edit==null?solid(cell(donor,e.getKey())):SOLID.contains(edit.exactAfter);if(actual!=e.getValue())mismatch++;}
  if(mismatch!=0)throw new IllegalStateException("qualified constraint not honored");
  var edits=changed.values().stream().sorted(Comparator.comparingInt((Edit e)->e.position.y).thenComparingInt(e->e.position.z).thenComparingInt(e->e.position.x)).toList();
  return new Plan(edits,fixed.size(),excluded,conflicts,mismatch,interior,donor.digest(),digests);
 }
 private static String solidState(Volume d,Voxel p,List<Cell> votes){
  for(int[] diff:D6){Voxel q=new Voxel(p.x+diff[0],p.y+diff[1],p.z+diff[2]);if(inside(d,q)&&solid(cell(d,q)))return cell(d,q).canonicalState();}
  for(Cell c:votes)if(solid(c))return c.canonicalState();
  return p.y<0?"minecraft:deepslate":"minecraft:stone";
 }
}
