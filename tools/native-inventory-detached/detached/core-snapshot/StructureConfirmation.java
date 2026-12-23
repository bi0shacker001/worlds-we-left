package com.oniimediaworks.wwlboundary;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import static com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.*;

/** Whole-region pre-structure confirmation. Pure data; never generates a chunk,
 * mutates a world, or infers old-chunk ownership from current blocks. */
public final class StructureConfirmation {
 private StructureConfirmation(){}
 public enum Stage { NOISE_ONLY, FINAL_TERRAIN }
 public enum Owner { FRESH, OLD, RESERVED, UNKNOWN }
 public record Identity(long seed,String dimension,String ruleDigest,String registryDigest,
                        String preliminaryDigest) {
  public Identity {
   Objects.requireNonNull(dimension);
   for(String v:List.of(ruleDigest,registryDigest,preliminaryDigest))digest(v);
  }
 }
 /** Exact native/authored terrain evidence; registry and metadata qualification
  * must come from trusted adapter, not the structure/mod requesting placement. */
 public interface Terrain {
  Identity identity();Stage stage();String terrainDigest();boolean complete(Rect envelope);
  String state(Pos p);Owner owner(Pos p);
  boolean registeredState(String s);boolean requiresTypedMetadata(String s);boolean typedMetadataQualified(Pos pos,String state,String digest);
 }
 /** An alternative is a whole proposed origin. Requirements are exact allowed
  * final terrain states at support/substrate/clearance cells. Writes include
  * explicit excavation air, reserves are final air/headroom/no-other-write.
  * Metadata digest points to qualified exact typed immutable payload. */
 public record Alternative(String id,int preference,Map<Pos,String> writes,
      Map<Pos,Set<String>> requirements,Set<Pos> clearance,Map<Pos,String> metadata) {
  public Alternative {
   if(id==null||id.isBlank()||preference<0||writes.isEmpty())throw new IllegalArgumentException("invalid alternative");
   writes=Map.copyOf(writes);clearance=Set.copyOf(clearance);metadata=Map.copyOf(metadata);
   Map<Pos,Set<String>> req=new HashMap<>();requirements.forEach((p,v)->{
    if(v.isEmpty())throw new IllegalArgumentException("empty allowed evidence");req.put(p,Set.copyOf(v));});
   requirements=Map.copyOf(req);
   for(String state:writes.values())state(state);
   for(var set:requirements.values())for(String v:set)state(v);
   for(var e:metadata.entrySet()){digest(e.getValue());if(!writes.containsKey(e.getKey()))throw new IllegalArgumentException("metadata outside whole structure");}
  }
 }
 public record Proposal(String id,boolean required,List<Alternative> alternatives) {
  public Proposal {
   if(id==null||id.isBlank()||alternatives.isEmpty())throw new IllegalArgumentException("invalid proposal");
   alternatives=List.copyOf(alternatives);
   Set<String> seen=new HashSet<>();for(var a:alternatives)if(!seen.add(a.id))throw new IllegalArgumentException("duplicate variant");
  }
 }
 public record Preliminary(Identity identity,Rect region,List<Proposal> proposals) {
  public Preliminary {
   Objects.requireNonNull(identity);Objects.requireNonNull(region);proposals=List.copyOf(proposals);
   Set<String> seen=new HashSet<>();for(var p:proposals)if(!seen.add(p.id))throw new IllegalArgumentException("duplicate origin");
   // A proposal's complete alternatives, dependencies and clearance are
   // bound to one canonical region rather than recomputed per target chunk.
   for(var p:proposals)for(var a:p.alternatives)for(Pos pos:all(a))
    if(!region.contains(pos))throw new IllegalArgumentException("incomplete region footprint");
   if(!identity.preliminaryDigest.equals(contentDigest(region,proposals)))throw new IllegalArgumentException("preliminary plan digest mismatch");
  }
 }
 public record Slice(int cx,int cz,Map<Pos,String> writes,Map<Pos,String> typedMetadata){
  public Slice{writes=Map.copyOf(writes);typedMetadata=Map.copyOf(typedMetadata);}
 }
 public record Confirmed(Identity identity,String terrainDigest,String confirmationDigest,
         Map<String,String> selected,Set<String> omitted,Map<Pos,String> writes,Map<Pos,String> metadata,Set<Pos> clearance) {
  public Confirmed{
   digest(terrainDigest);digest(confirmationDigest);selected=Map.copyOf(selected);omitted=Set.copyOf(omitted);
   writes=Map.copyOf(writes);metadata=Map.copyOf(metadata);clearance=Set.copyOf(clearance);
  }
  public Slice slice(int cx,int cz){
   Map<Pos,String> w=new HashMap<>(),m=new HashMap<>();writes.forEach((p,s)->{if(inChunk(p,cx,cz))w.put(p,s);});
   metadata.forEach((p,s)->{if(inChunk(p,cx,cz))m.put(p,s);});return new Slice(cx,cz,w,m);
  }
 }
 static boolean inChunk(Pos p,int cx,int cz){return Math.floorDiv(p.x(),16)==cx&&Math.floorDiv(p.z(),16)==cz;}
 static Set<Pos> all(Alternative a){Set<Pos> p=new HashSet<>(a.writes.keySet());p.addAll(a.requirements.keySet());p.addAll(a.clearance);return p;}
 static String rank(Identity i,String id){return hash(List.of("structure-rank/v1",Long.toString(i.seed),i.dimension,i.ruleDigest,i.registryDigest,id));}
 public static Confirmed confirm(Preliminary plan,Terrain terrain,int maxAlternatives,int maxCells){
  Objects.requireNonNull(plan);Objects.requireNonNull(terrain);
  if(maxAlternatives<1||maxCells<1||terrain.stage()!=Stage.FINAL_TERRAIN||!plan.identity.equals(terrain.identity())
     ||!terrain.complete(plan.region))throw new IllegalArgumentException("unqualified final regional terrain");
  String td=terrain.terrainDigest();digest(td);long alternatives=0,cells=0;
  for(var p:plan.proposals)for(var a:p.alternatives){
   if(++alternatives>maxAlternatives||(cells+=all(a).size())>maxCells)throw new IllegalArgumentException("bounded confirmation budget");
  }
  List<Proposal> proposals=new ArrayList<>(plan.proposals);
  proposals.sort(Comparator.comparing(Proposal::required).reversed().thenComparing(p->rank(plan.identity,p.id)).thenComparing(Proposal::id));
  Map<String,String> selected=new TreeMap<>();Set<String> omitted=new TreeSet<>();
  Map<Pos,String> writes=new HashMap<>(),metadata=new HashMap<>();Set<Pos> clearance=new HashSet<>(),priorReads=new HashSet<>();
  for(Proposal p:proposals){
   List<Alternative> choices=new ArrayList<>(p.alternatives);
   choices.sort(Comparator.comparingInt(Alternative::preference).thenComparing(Alternative::id));
   Alternative accepted=null;
   for(Alternative a:choices)if(compatible(a,terrain,writes,clearance,priorReads)){accepted=a;break;}
   if(accepted==null){if(p.required)throw new IllegalArgumentException("mandatory anchor cannot be confirmed: "+p.id);omitted.add(p.id);continue;}
   selected.put(p.id,accepted.id);writes.putAll(accepted.writes);metadata.putAll(accepted.metadata);
   clearance.addAll(accepted.clearance);priorReads.addAll(accepted.requirements.keySet());
  }
  // Canonical exact digest includes finalized terrain and immutable rule/input
  // identity, chosen variants, explicit omissions, reserved clearance and writes.
  List<String> tokens=new ArrayList<>(List.of("structure-confirmation/v1",Long.toString(plan.identity.seed),plan.identity.dimension,
      plan.identity.ruleDigest,plan.identity.registryDigest,plan.identity.preliminaryDigest,td,
      plan.region.minX()+","+plan.region.minZ()+","+plan.region.maxX()+","+plan.region.maxZ()));
  selected.forEach((k,v)->{tokens.add("selected");tokens.add(k);tokens.add(v);});
  for(String id:omitted){tokens.add("omitted");tokens.add(id);}
  append(tokens,"write",writes);append(tokens,"metadata",metadata);
  TreeMap<Pos,String> reserves=new TreeMap<>(positionOrder());for(Pos pos:clearance)reserves.put(pos,"air");
  append(tokens,"clearance",reserves);
  return new Confirmed(plan.identity,td,hash(tokens),selected,omitted,writes,metadata,clearance);
 }
 static boolean compatible(Alternative a,Terrain t,Map<Pos,String> prior,Set<Pos> priorClear,Set<Pos> priorReads){
  // Unknown evidence is a region failure, never silently skip an optional placement.
  for(Pos pos:all(a)){
   if(t.owner(pos)==Owner.UNKNOWN||t.state(pos)==null)throw new IllegalArgumentException("unknown complete terrain/ownership evidence");
  }
  for(var e:a.writes.entrySet()){
   Pos p=e.getKey();String s=e.getValue();
   if(!t.registeredState(s))throw new IllegalArgumentException("unqualified structure registry state");
   if(t.requiresTypedMetadata(s)!=a.metadata.containsKey(p))throw new IllegalArgumentException("typed structure state/metadata completeness mismatch");
   if(t.owner(p)!=Owner.FRESH||prior.containsKey(p)||priorClear.contains(p)||priorReads.contains(p))return false;
  }
  for(var e:a.requirements.entrySet())if(prior.containsKey(e.getKey())||!e.getValue().contains(t.state(e.getKey()))
      ||!e.getValue().contains(a.writes.getOrDefault(e.getKey(),t.state(e.getKey()))))return false;
  for(Pos p:a.clearance){
   String after=a.writes.getOrDefault(p,t.state(p));
   if(!air(after)||prior.containsKey(p)||t.owner(p)!=Owner.FRESH)return false;
  }
  for(var e:a.metadata.entrySet())if(!t.typedMetadataQualified(e.getKey(),a.writes.get(e.getKey()),e.getValue()))throw new IllegalArgumentException("unqualified typed structure metadata");
  return true;
 }
 public static String contentDigest(Rect region,List<Proposal> proposals){
  List<String> tokens=new ArrayList<>(List.of("preliminary-content/v1",
      region.minX()+","+region.minZ()+","+region.maxX()+","+region.maxZ()));
  var ps=new ArrayList<>(proposals);ps.sort(Comparator.comparing(Proposal::id));
  for(var p:ps){
   tokens.add("origin");tokens.add(p.id);tokens.add(Boolean.toString(p.required));
   var variants=new ArrayList<>(p.alternatives);variants.sort(Comparator.comparing(Alternative::id));
   for(var a:variants){
    tokens.add("variant");tokens.add(a.id);tokens.add(Integer.toString(a.preference));
    append(tokens,"write",a.writes);append(tokens,"metadata",a.metadata);
    var req=new TreeMap<Pos,String>(positionOrder());
    a.requirements.forEach((pos,states)->req.put(pos,String.join("|",new TreeSet<>(states))));append(tokens,"support",req);
    var clear=new TreeMap<Pos,String>(positionOrder());for(Pos pos:a.clearance)clear.put(pos,"air");append(tokens,"clearance",clear);
   }
  }
  return hash(tokens);
 }
 static boolean air(String s){return Set.of("minecraft:air","minecraft:cave_air","minecraft:void_air").contains(s);}
 static Comparator<Pos> positionOrder(){return Comparator.comparingInt(Pos::x).thenComparingInt(Pos::z).thenComparingInt(Pos::y);}
 static void append(List<String> tokens,String kind,Map<Pos,String> map){
  var sorted=new TreeMap<Pos,String>(positionOrder());sorted.putAll(map);
  sorted.forEach((p,v)->{tokens.add(kind);tokens.add(p.x()+","+p.y()+","+p.z());tokens.add(v);});
 }
 static void state(String s){if(s==null||!s.matches("[a-z0-9_.-]+:[a-z0-9_./-]+(\\[[a-z0-9_=,.-]+\\])?"))throw new IllegalArgumentException("noncanonical state");}
 static void digest(String d){if(d==null||!d.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("digest");}
 static String hash(List<String> tokens){
  try{MessageDigest md=MessageDigest.getInstance("SHA-256");for(String token:tokens){byte[] b=token.getBytes(StandardCharsets.UTF_8);md.update(java.nio.ByteBuffer.allocate(4).putInt(b.length).array());md.update(b);}return HexFormat.of().formatHex(md.digest());}
  catch(Exception ex){throw new IllegalStateException(ex);}
 }
}
