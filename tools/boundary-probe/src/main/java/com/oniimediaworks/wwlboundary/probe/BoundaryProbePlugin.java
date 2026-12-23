package com.oniimediaworks.wwlboundary.probe;

import com.oniimediaworks.wwlboundary.BoundaryConditioner;
import static com.oniimediaworks.wwlboundary.BoundaryConditioner.*;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import org.bukkit.Material;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import org.bukkit.plugin.java.JavaPlugin;

/** One-target disposable native pre-noise probe; never install in a player world. */
public final class BoundaryProbePlugin extends JavaPlugin {
 @Override public ChunkGenerator getDefaultWorldGenerator(String worldName,String id){
  if(!"disposable-boundary-probe".equals(id))throw new IllegalArgumentException("explicit disposable boundary probe id required");
  try {
    var a=JsonParser.parseString(Files.readString(getDataFolder().toPath().resolve("probe.json"))).getAsJsonObject();
    if(!a.get("authorized_disposable_test").getAsBoolean()||!worldName.equals(a.get("world_name").getAsString()))
      throw new IllegalArgumentException("wrong authorized fixture world");
    Objects.requireNonNull(a.get("all_target_halo_full_before_trim"));
    if(!a.get("all_target_halo_full_before_trim").getAsBoolean())throw new IllegalArgumentException("missing full target halo proof");
    var identity=new Identity(UUID.fromString(a.get("world_uuid").getAsString()),a.get("world_seed").getAsBigDecimal().longValueExact(),a.get("generator_fingerprint").getAsString());
    var p=a.getAsJsonArray("target");Chunk target=new Chunk(p.get(0).getAsInt(),p.get(1).getAsInt());
    Donor donor=new Donor(identity,target,ints(a.getAsJsonArray("donor_heights")),a.get("donor_digest").getAsString());
    var neighbors=new ArrayList<Neighbor>();
    for(var e:a.getAsJsonArray("neighbors")){
      var n=e.getAsJsonObject();Side side=Side.valueOf(n.get("side").getAsString());
      if(Presence.valueOf(n.get("presence").getAsString())!=Presence.EXISTING)
        throw new IllegalArgumentException("native probe requires all eight existing neighbors and complete halo");
      neighbors.add(new Neighbor(identity,new Chunk(n.get("cx").getAsInt(),n.get("cz").getAsInt()),side,
       Presence.EXISTING,ints(n.getAsJsonArray("heights")),ints(n.getAsJsonArray("slopes")),n.get("digest").getAsString(),true,null));
    }
    Plan plan=condition(donor,neighbors,new Settings(-64,319,64,12,768));
    getLogger().info("BOUNDARY-FIRST PROBE resolved before generation: target "+target+", donor "+donor.digest()+", planned "+plan.plannedDigest()+", constraints "+plan.constraints().size());
    return new Probe(worldName,plan);
  }catch(Exception ex){throw new IllegalStateException("invalid disposable boundary probe: refusing generation",ex);}
 }
 private static List<Integer> ints(JsonArray a){return a.asList().stream().map(x->x.getAsBigDecimal().intValueExact()).toList();}
 private final class Probe extends ChunkGenerator {
  private final String worldName;private final Plan plan;
  Probe(String worldName,Plan plan){this.worldName=worldName;this.plan=plan;}
  private boolean target(WorldInfo info,int cx,int cz){
   if(cx!=plan.target().x()||cz!=plan.target().z())return false;
   if(!info.getUID().equals(plan.identity().world())||info.getSeed()!=plan.identity().seed()||!info.getName().equals(worldName))
      throw new IllegalStateException("boundary probe world or seed mismatch");
   return true;
  }
  @Override public boolean shouldGenerateNoise(WorldInfo i,Random r,int x,int z){return !target(i,x,z);}
  @Override public boolean shouldGenerateSurface(WorldInfo i,Random r,int x,int z){return !target(i,x,z);}
  @Override public boolean shouldGenerateCaves(WorldInfo i,Random r,int x,int z){return !target(i,x,z);}
  @Override public boolean shouldGenerateDecorations(WorldInfo i,Random r,int x,int z){return !target(i,x,z);}
  @Override public boolean shouldGenerateMobs(WorldInfo i,Random r,int x,int z){return !target(i,x,z);}
  @Override public boolean shouldGenerateStructures(WorldInfo i,Random r,int x,int z){return false;}
  @Override public void generateNoise(WorldInfo info,Random random,int cx,int cz,ChunkData data){
   if(!target(info,cx,cz))return; // Standard native noise untouched outside single probe target.
   int min=data.getMinHeight(),max=data.getMaxHeight();
   for(int x=0;x<16;x++)for(int z=0;z<16;z++){
     int h=plan.height(x,z);
     if(h<min+5||h>=max)throw new IllegalStateException("probe target height outside qualified fixed column range");
     data.setRegion(x,min,z,x+1,min+1,z+1,Material.BEDROCK);
     if(min+1<h-3)data.setRegion(x,min+1,z,x+1,h-3,z+1,Material.STONE);
     data.setRegion(x,h-3,z,x+1,h,z+1,Material.DIRT);
     data.setBlock(x,h,z,Material.GRASS_BLOCK);
   }
   getLogger().info("BOUNDARY-FIRST PROBE emitted 256 columns directly in generateNoise at "+cx+","+cz+" (no target native noise/surface/caves/decorations)");
  }
 }
}
