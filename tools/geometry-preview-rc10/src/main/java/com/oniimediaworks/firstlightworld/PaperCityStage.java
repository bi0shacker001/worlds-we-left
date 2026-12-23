package com.oniimediaworks.firstlightworld;

import org.bukkit.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.Beehive;
import org.bukkit.block.Biome;
import org.bukkit.block.Container;
import org.bukkit.loot.Lootable;
import org.bukkit.loot.LootTable;
import org.bukkit.block.BlockState;
import org.bukkit.generator.*;
import java.util.*;
import java.util.function.Function;
import java.util.logging.Logger;

/** Exact new central chunk overlay. No world access, cross-chunk writes or deferred external edits. */
final class PaperCityStage {
 record Pos(int x,int y,int z){}
 record Change(Pos pos,BlockData before,BlockData after){}
 record BiomeChange(Pos pos,Biome before,Biome after){}
 private final CityOperations plan;
 private final WorldManifest manifest;
 private final Map<String,BlockData> palette;
 private final boolean apply,fresh,transition;
 private final TransitionMask transitionMask;
 private final ApronPlan apron;
 private final Biome cityBiome;
 private final Map<String,LootTable> lootTables;
 private final Set<CityOperations.Chunk> citySuccess=java.util.concurrent.ConcurrentHashMap.newKeySet(),transitionSuccess=java.util.concurrent.ConcurrentHashMap.newKeySet();
 private final Logger logger;
 PaperCityStage(CityOperations plan,WorldManifest manifest,boolean apply,boolean fresh,boolean transition,Biome cityBiome,Logger logger,Function<String,BlockData> parse) {
  this(plan,manifest,apply,fresh,transition,cityBiome,logger,parse,null);
 }
 PaperCityStage(CityOperations plan,WorldManifest manifest,boolean apply,boolean fresh,boolean transition,Biome cityBiome,Logger logger,Function<String,BlockData> parse,ApronPlan apron) {
  this.apron=apron;this.plan=plan;this.manifest=manifest;this.apply=apply;this.fresh=fresh;this.transition=transition;this.cityBiome=cityBiome;this.logger=logger;
  var p=new HashMap<String,BlockData>();var loot=new HashMap<String,LootTable>();
  for(var c:plan.chunks()){
   var cp=plan.chunk(c.x(),c.z());
   for(var op:cp.operations()){if(fresh)DirectPalette.require(op.state());p.computeIfAbsent(op.state(),parse);}
   for(var op:cp.belowgroundOperations()){if(fresh)DirectPalette.require(op.state());p.computeIfAbsent(op.state(),parse);}
   for(var op:cp.surfaceApertureOperations()){if(fresh)DirectPalette.require(op.state());p.computeIfAbsent(op.state(),parse);}
   for(var be:cp.blockEntities())if(be.lootTable()!=null)loot.computeIfAbsent(be.lootTable(),key->{
    LootTable table=Bukkit.getLootTable(NamespacedKey.fromString(key));if(table==null)throw new IllegalArgumentException("unknown vanilla loot table "+key);return table;
   });
  }
  for(String state:List.of("minecraft:air","minecraft:dirt","minecraft:grass_block","minecraft:stone"))p.computeIfAbsent(state,parse);
  if(apply)for(var entry:p.entrySet())if(!destination(entry.getValue()))throw new IllegalArgumentException("unqualified destination in city stage: "+entry.getKey());
  // Transition-only natural palette is independent of the city block operation palette.
  if(transition) for(String state:List.of("minecraft:sand","minecraft:red_sand","minecraft:gravel","minecraft:clay","minecraft:water[level=0]"))p.computeIfAbsent(state,parse);
  palette=Map.copyOf(p);lootTables=Map.copyOf(loot);
  transitionMask=transition?new TransitionMask(manifest,plan):null;
  if(transition&&manifest.apron()!=null&&apron==null)throw new IllegalArgumentException("frozen apron missing");
  if(transition)logger.info("Resolved transition mask dry anchors "+transitionMask.dryAnchorCount()+", protected columns "+transitionMask.protectedCount()+", eligible exterior ring columns "+transitionMask.eligibleCount());
 }
 boolean hasPlan(int cx,int cz){return plan.chunk(cx,cz)!=null;}
 static boolean natural(Material m){return m==Material.AIR||m==Material.STONE||m==Material.GRASS_BLOCK||m==Material.DIRT||m==Material.DEEPSLATE;}
 static boolean soil(Material m){return m==Material.STONE||m==Material.DIRT||m==Material.DEEPSLATE;}
 static boolean safeDestination(BlockData state){
  // Initial exact writer is qualified only for this explicit inert architectural palette.
  // Broader plan previews still parse every block state but cannot write unsupported materials.
  return switch(state.getMaterial()){
   case AIR,DIRT,GRASS_BLOCK,COARSE_DIRT,GRAVEL,STONE_BRICKS,POLISHED_ANDESITE,DEEPSLATE_TILES,GLASS,
       SPRUCE_PLANKS,WHITE_TERRACOTTA,DEEPSLATE_TILE_STAIRS,STONE_BRICK_STAIRS,SPRUCE_DOOR -> 
       !(state instanceof org.bukkit.block.data.Waterlogged w && w.isWaterlogged());
   default -> false;
  };
 }
 static final Set<String> FRESH_PALETTE=Set.of("AIR","STONE","DIRT","GRASS_BLOCK","COARSE_DIRT","GRAVEL","STONE_BRICKS","POLISHED_ANDESITE",
  "DEEPSLATE_TILES","GLASS","SPRUCE_PLANKS","WHITE_TERRACOTTA","DEEPSLATE_TILE_STAIRS","STONE_BRICK_STAIRS","SPRUCE_DOOR",
  "BIRCH_LEAVES","BIRCH_LOG","BLUE_WOOL","BRICKS","CARROTS","CHERRY_LEAVES","CHERRY_LOG","CHISELED_STONE_BRICKS",
  "DARK_OAK_LEAVES","DARK_OAK_LOG","FARMLAND","GREEN_WOOL","LADDER","OAK_FENCE","OAK_FENCE_GATE","OAK_LEAVES",
  "OAK_LOG","OAK_TRAPDOOR","RED_WOOL","SMOOTH_STONE","SPRUCE_FENCE","SPRUCE_LEAVES","SPRUCE_LOG","SPRUCE_STAIRS",
  "STRIPPED_OAK_LOG","WATER","WHEAT","DEEPSLATE_BRICKS","GLOWSTONE","MOSSY_STONE_BRICKS","CRACKED_STONE_BRICKS","COBBLESTONE","MOSSY_COBBLESTONE","CHEST","BARREL","HOPPER","FURNACE","FLOWERING_AZALEA_LEAVES","AZALEA_LEAVES","LANTERN","POPPY","DANDELION","AZURE_BLUET","OXEYE_DAISY","CORNFLOWER","ALLIUM","SHORT_GRASS","SWEET_BERRY_BUSH","WHITE_WOOL","YELLOW_WOOL","OBSIDIAN","SAND","STONE_BRICK_SLAB","FLOWERING_AZALEA","IRON_BARS","LIGHT_BLUE_STAINED_GLASS","BLAST_FURNACE","BOOKSHELF","CARTOGRAPHY_TABLE","COMPOSTER","CRAFTING_TABLE","FLETCHING_TABLE","LECTERN","RED_BED","SMITHING_TABLE","SMOKER","STONECUTTER","BROWN_MUSHROOM","RED_MUSHROOM","ROSE_BUSH","PODZOL","SPRUCE_SLAB","DIRT_PATH","HAY_BLOCK","WALL_TORCH","WAXED_CUT_COPPER","WAXED_EXPOSED_CUT_COPPER","WAXED_WEATHERED_CUT_COPPER");
 private boolean destination(BlockData d){return fresh?FRESH_PALETTE.contains(d.getMaterial().name()):safeDestination(d)||d.getMaterial()==Material.STONE;}
 static final Set<String> NATURAL_GEO=Set.of("STONE","DEEPSLATE","GRANITE","DIORITE","ANDESITE","TUFF","CALCITE","DRIPSTONE_BLOCK",
  "DIRT","GRASS_BLOCK","COARSE_DIRT","ROOTED_DIRT","PODZOL","MYCELIUM","SAND","RED_SAND","SANDSTONE","RED_SANDSTONE","GRAVEL",
  "CLAY","MUD","PACKED_MUD","MOSS_BLOCK","BEDROCK","NETHERRACK","BASALT","BLACKSTONE","MAGMA_BLOCK","SMOOTH_BASALT","MOSSY_COBBLESTONE","RAW_IRON_BLOCK","RAW_COPPER_BLOCK");
 static final Set<String> NATURAL_SURFACE=Set.of("AIR","CAVE_AIR","VOID_AIR","WATER","LAVA","ICE","PACKED_ICE","BLUE_ICE","FROSTED_ICE",
  "SNOW","SNOW_BLOCK","POWDER_SNOW","MANGROVE_ROOTS","MUDDY_MANGROVE_ROOTS","SHORT_GRASS","TALL_GRASS","FERN","LARGE_FERN","DEAD_BUSH","SEAGRASS","TALL_SEAGRASS","KELP","KELP_PLANT",
  "LILY_PAD","VINE","GLOW_LICHEN","HANGING_ROOTS","CAVE_VINES","CAVE_VINES_PLANT","SPORE_BLOSSOM","AZALEA","FLOWERING_AZALEA","MOSS_CARPET",
  "BROWN_MUSHROOM","RED_MUSHROOM","MUSHROOM_STEM","BROWN_MUSHROOM_BLOCK","RED_MUSHROOM_BLOCK","CACTUS","SUGAR_CANE","BAMBOO","BAMBOO_SAPLING",
  "SWEET_BERRY_BUSH","POINTED_DRIPSTONE","DANDELION","POPPY","BLUE_ORCHID","ALLIUM","AZURE_BLUET","RED_TULIP","ORANGE_TULIP","WHITE_TULIP",
  "PINK_TULIP","OXEYE_DAISY","CORNFLOWER","LILY_OF_THE_VALLEY","SUNFLOWER","LILAC","ROSE_BUSH","PEONY","PINK_PETALS",
  "TERRACOTTA","PUMPKIN","MELON","BIG_DRIPLEAF","BIG_DRIPLEAF_STEM","SMALL_DRIPLEAF","AMETHYST_BLOCK","BUDDING_AMETHYST","AMETHYST_CLUSTER",
  "SMALL_AMETHYST_BUD","MEDIUM_AMETHYST_BUD","LARGE_AMETHYST_BUD");
 static boolean geo(Material m){String n=m.name();return NATURAL_GEO.contains(n)||n.endsWith("_ORE")||n.endsWith("_TERRACOTTA");}
 static boolean nativeFresh(Material m){String n=m.name();return geo(m)||NATURAL_SURFACE.contains(n)||n.endsWith("_LOG")||n.endsWith("_LEAVES")
     ||n.endsWith("_WOOD")||n.endsWith("_CORAL")||n.endsWith("_CORAL_BLOCK")||n.endsWith("_CORAL_FAN")||n.endsWith("_CORAL_WALL_FAN")
     ||n.endsWith("_SAPLING");}
 private void gradeFresh(WorldInfo info,LimitedRegion r,Map<Pos,BlockData> before,Map<Pos,BlockData> finals,Map<Pos,Beehive> hives,int x,int z,int grade) {
  int top=surface(info,r,x,z);
  if(top-grade>192||grade-top>128)throw new IllegalArgumentException("fresh city cut/fill exceeds explicit budget");
  // Only fresh natural source is eligible. Do not excavate below the nearest coherent support.
  int support=grade-4,min=Math.max(info.getMinHeight()+2,grade-128);
  while(support>=min && !(geo(r.getType(x,support,z))&&geo(r.getType(x,support-1,z))&&geo(r.getType(x,support-2,z))))support--;
  if(support<min)throw new IllegalArgumentException("fresh city foundation lacks contiguous natural support");
  for(int y=support+1;y<=grade-4;y++)stage(info,r,before,finals,hives,new Pos(x,y,z),palette.get("minecraft:stone"));
  for(int y=grade-3;y<grade;y++)stage(info,r,before,finals,hives,new Pos(x,y,z),palette.get("minecraft:dirt"));
  stage(info,r,before,finals,hives,new Pos(x,grade,z),palette.get("minecraft:grass_block"));
  for(int y=grade+1;y<=top;y++)if(r.getType(x,y,z)!=Material.AIR)stage(info,r,before,finals,hives,new Pos(x,y,z),palette.get("minecraft:air"));
 }
 void populate(WorldInfo info,int cx,int cz,LimitedRegion r) {
  var chunk=plan.chunk(cx,cz);if(chunk==null)return;
  int x0=cx*16,z0=cz*16,grade=manifest.cityGradeY();
  if(grade<info.getMinHeight()+5||grade>=info.getMaxHeight()-8)return;
  var before=new LinkedHashMap<Pos,BlockData>();var finals=new LinkedHashMap<Pos,BlockData>();
  var hives=new LinkedHashMap<Pos,Beehive>();
  try {
   // Native, bounded dry grass terrain proof for every in-plan graded column.
   var graded=new HashSet<Long>();
   for(var mask:chunk.gradeMask())for(int lx=mask.x0();lx<=mask.x1();lx++)for(int lz=mask.z0();lz<=mask.z1();lz++){
    if(!graded.add(((long)lx<<32)|lz))continue;
    int x=x0+lx,z=z0+lz,localGrade=chunk.groundY(lx,lz,grade);
    if(localGrade<info.getMinHeight()+5||localGrade>=info.getMaxHeight()-8)throw new IllegalArgumentException("local grade outside dimension");
    if(fresh){gradeFresh(info,r,before,finals,hives,x,z,localGrade);continue;}
    int top=surface(info,r,x,z);
    if(Math.abs(top-localGrade)>16||r.getType(x,top,z)!=Material.GRASS_BLOCK||top<info.getMinHeight()+5)
       throw new IllegalArgumentException("non-simple grade column");
    for(int dy=1;dy<=4;dy++)if(!soil(r.getType(x,top-dy,z)))throw new IllegalArgumentException("unsafe foundation");
    if(top<localGrade)for(int y=top;y<localGrade;y++)stage(info,r,before,finals,hives,new Pos(x,y,z),palette.get("minecraft:dirt"));
    if(top>localGrade)for(int y=localGrade+1;y<=top;y++)stage(info,r,before,finals,hives,new Pos(x,y,z),palette.get("minecraft:air"));
    stage(info,r,before,finals,hives,new Pos(x,localGrade,z),palette.get("minecraft:grass_block"));
   }
   // Ordered block state operations; later ops intentionally take precedence.
   for(var op:chunk.operations()){
    BlockData data=palette.get(op.state());
    if(apply&&!destination(data))throw new IllegalArgumentException("destination needs entity/fluid/physics qualification: "+op.state());
    for(int lx=op.x0();lx<=op.x1();lx++)for(int lz=op.z0();lz<=op.z1();lz++){
     int localGrade=chunk.groundY(lx,lz,grade);
     if(op.y0()<localGrade-16||op.y1()>localGrade+96)throw new IllegalArgumentException("surface operation beyond local vertical band");
     for(int y=op.y0();y<=op.y1();y++)stage(info,r,before,finals,hives,new Pos(x0+lx,y,z0+lz),data);
    }
   }
   // Explicit basement volumes are a distinct fresh-only stage; exact ordered belowground overlays win
   // below resolved local ground but cannot change the approved ground surface itself.
   if(!chunk.belowgroundOperations().isEmpty()){
    if(!fresh||!manifest.basements().enabled())throw new IllegalArgumentException("unapproved belowground stage");
    for(var op:chunk.belowgroundOperations()){
     BlockData data=palette.get(op.state());
     if(apply&&!destination(data))throw new IllegalArgumentException("belowground destination not qualified");
     for(int lx=op.x0();lx<=op.x1();lx++)for(int lz=op.z0();lz<=op.z1();lz++)for(int y=op.y0();y<=op.y1();y++)
       stage(info,r,before,finals,hives,new Pos(x0+lx,y,z0+lz),data);
    }
   }
   for(var op:chunk.surfaceApertureOperations()){
    if(!fresh||!manifest.basements().enabled())throw new IllegalArgumentException("unapproved aperture stage");
    BlockData data=palette.get(op.state());
    if(apply&&!destination(data))throw new IllegalArgumentException("aperture destination not qualified");
    for(int lx=op.x0();lx<=op.x1();lx++)for(int lz=op.z0();lz<=op.z1();lz++)
      stage(info,r,before,finals,hives,new Pos(x0+lx,op.y0(),z0+lz),data);
   }
   var biomes=fresh&&apply?biomeChanges(info,cx,cz,r,chunk):List.<BiomeChange>of();
   commit(r,cx,cz,before,finals,hives,biomes,chunk.blockEntities(),p->plan.ownsColumn(p.x(),p.z()),"City/shore");
   if(fresh&&apply)citySuccess.add(new CityOperations.Chunk(cx,cz));
  }catch(IllegalArgumentException ex){logger.warning("City chunk skipped "+cx+","+cz+": "+ex.getMessage());}
 }
 private void commit(LimitedRegion r,int cx,int cz,Map<Pos,BlockData> before,Map<Pos,BlockData> finals,
                     Map<Pos,Beehive> hives,List<BiomeChange> biomes,List<CityOperations.BlockEntitySpec> tiles,java.util.function.Predicate<Pos> authorized,String label){
   var edits=new ArrayList<Change>();
   for(var e:finals.entrySet()){
    var p=e.getKey();BlockData prior=before.get(p),next=e.getValue();
    if(Math.floorDiv(p.x(),16)!=cx||Math.floorDiv(p.z(),16)!=cz||!authorized.test(p))throw new IllegalArgumentException("outside authorized central stage");
    if(!r.getBlockData(p.x(),p.y(),p.z()).equals(prior))throw new IllegalArgumentException("preimage changed");
    if(!prior.equals(next))edits.add(new Change(p,prior,next));
   }
   if(edits.isEmpty()&&biomes.isEmpty()&&tiles.isEmpty())return;
   for(var entry:hives.entrySet()){
    var captured=entry.getValue();var current=nativeNest(r,entry.getKey());
    if(captured.getEntityCount()!=current.getEntityCount()||!captured.getBlockData().equals(current.getBlockData()))
       throw new IllegalArgumentException("native bee nest snapshot changed");
   }
   // Delay destructive native nest cleanup until all ordinary block replacements have succeeded.
   edits.sort(java.util.Comparator.comparing(e->hives.containsKey(e.pos())));
   for(var biome:biomes) {
     Pos p=biome.pos();
     if(Math.floorDiv(p.x(),16)!=cx||Math.floorDiv(p.z(),16)!=cz||!r.isInRegion(p.x(),p.y(),p.z())||r.getBiome(p.x(),p.y(),p.z())!=biome.before())
       throw new IllegalArgumentException("biome preimage changed or quart outside central chunk");
   }
   int done=0,biomeDone=0;
   if(apply)try{
      for(var e:edits){var p=e.pos();done++;r.setBlockData(p.x(),p.y(),p.z(),e.after().clone());}
      if(!hives.isEmpty()) {
       for(BlockState state:r.getTileEntities()) {
        var p=new Pos(state.getX(),state.getY(),state.getZ());
        if(hives.containsKey(p))throw new IllegalArgumentException("native bee nest tile still present after replacement");
       }
       logger.info("Cleaned "+hives.size()+" newly generated bee nest tiles at "+cx+","+cz+" (no spawned drops/entities)");
      }
      for(var tile:tiles)initializeTypedTile(r,tile);
      for(var b:biomes){var p=b.pos();biomeDone++;r.setBiome(p.x(),p.y(),p.z(),b.after());}
      if(!biomes.isEmpty())logger.info("City biome "+cityBiome+" set in "+biomes.size()+" changed full-depth quarts at "+cx+","+cz);
   }catch(RuntimeException ex){
      for(int i=biomeDone-1;i>=0;i--){var b=biomes.get(i);var p=b.pos();r.setBiome(p.x(),p.y(),p.z(),b.before());}
      for(int i=done-1;i>=0;i--){var e=edits.get(i);var p=e.pos();Beehive hive=hives.get(p);
       if(hive!=null)r.setBlockState(p.x(),p.y(),p.z(),hive);
       else r.setBlockData(p.x(),p.y(),p.z(),e.before().clone());
      }
      throw ex;
   }
   logger.info(label+(apply?" applied ":" preview ")+edits.size()+" exact block states at "+cx+","+cz);
 }
 static BitSet biomeQuarts(CityOperations.ChunkPlan chunk) {
   BitSet quarts=new BitSet(16);
   if(chunk==null)return quarts;
   for(var mask:chunk.gradeMask())for(int lx=mask.x0();lx<=mask.x1();lx++)for(int lz=mask.z0();lz<=mask.z1();lz++)
     quarts.set((lz/4)*4+lx/4);
   for(var op:chunk.operations())for(int lx=op.x0();lx<=op.x1();lx++)for(int lz=op.z0();lz<=op.z1();lz++)
     quarts.set((lz/4)*4+lx/4);
   return quarts;
 }
 private List<BiomeChange> biomeChanges(WorldInfo info,int cx,int cz,LimitedRegion r,CityOperations.ChunkPlan chunk){
  BitSet quarts=biomeQuarts(plan.cityChunk(cx,cz));
  var out=new ArrayList<BiomeChange>();
  for(int i=quarts.nextSetBit(0);i>=0;i=quarts.nextSetBit(i+1)){
   int x=cx*16+4*(i%4),z=cz*16+4*(i/4);
   for(int y=info.getMinHeight();y<info.getMaxHeight();y+=4){
    if(!r.isInRegion(x,y,z))throw new IllegalArgumentException("city biome quart unavailable");
    Biome before=r.getBiome(x,y,z);
    if(before!=cityBiome)out.add(new BiomeChange(new Pos(x,y,z),before,cityBiome));
   }
  }
  return out;
 }
 boolean transitionEnabled(){return transition&&apply&&fresh;}
 void populateTransition(WorldInfo info,int cx,int cz,LimitedRegion r) {
  if(!transitionEnabled()||(apron==null?!transitionMask.touchesChunk(cx,cz):!apron.chunks().contains(new CityOperations.Chunk(cx,cz))))return;
  var before=new LinkedHashMap<Pos,BlockData>();var finals=new LinkedHashMap<Pos,BlockData>();
  var hives=new LinkedHashMap<Pos,Beehive>();
  int cols=0;
  try {
   for(int lx=0;lx<16;lx++)for(int lz=0;lz<16;lz++){
    int x=cx*16+lx,z=cz*16+lz;
    if(!transitionEligible(x,z))continue;
    int top=surface(info,r,x,z),ground=top;
    while(ground>=info.getMinHeight()&&!geo(r.getType(x,ground,z)))ground--;
    if(ground<info.getMinHeight()+5)throw new IllegalArgumentException("native transition ground unresolved");
    var frozen=apron==null?null:apron.get(x,z);
    if(frozen!=null&&ground!=frozen.nativeY())throw new IllegalArgumentException("frozen donor ground mismatch "+x+","+z+" native "+ground+" pinned "+frozen.nativeY());
    int target=frozen==null?transitionMask.target(x,z,ground):frozen.targetY();
    if(target==ground)continue;
    if(target<info.getMinHeight()+5||target>=info.getMaxHeight()-8||Math.abs(target-ground)>128||top-target>192)
       throw new IllegalArgumentException("transition cut/fill outside bounded altitude");
    int water=-2048;
    for(int y=ground+1;y<=top;y++){
      Material material=r.getType(x,y,z);
      if(material==Material.WATER||material==Material.KELP||material==Material.KELP_PLANT||material==Material.SEAGRASS||material==Material.TALL_SEAGRASS
          ||r.getBlockData(x,y,z) instanceof org.bukkit.block.data.Waterlogged w&&w.isWaterlogged())water=Math.max(water,y);
    }
    Material nativeGround=r.getType(x,ground,z);
    String cap="minecraft:grass_block";
    double distance=frozen==null?transitionMask.distance(x,z):frozen.distance();
    if(target<=water||distance>manifest.transitionWidth()*0.65){
      cap=switch(nativeGround){
       case SAND,SANDSTONE -> "minecraft:sand";
       case RED_SAND,RED_SANDSTONE -> "minecraft:red_sand";
       case GRAVEL,MAGMA_BLOCK -> "minecraft:gravel";
       case CLAY -> "minecraft:clay";
       case STONE,DEEPSLATE,ANDESITE,GRANITE,DIORITE,TUFF -> target<=water?"minecraft:gravel":"minecraft:stone";
       default -> target<=water?"minecraft:sand":"minecraft:grass_block";
      };
    }
    int support=target-4,min=Math.max(info.getMinHeight()+2,target-128);
    while(support>=min&&!(geo(r.getType(x,support,z))&&geo(r.getType(x,support-1,z))&&geo(r.getType(x,support-2,z))))support--;
    if(support<min)throw new IllegalArgumentException("transition lacks coherent native support");
    for(int y=support+1;y<=target-4;y++)stage(info,r,before,finals,hives,new Pos(x,y,z),palette.get("minecraft:stone"));
    for(int y=target-3;y<target;y++)stage(info,r,before,finals,hives,new Pos(x,y,z),palette.get(cap.equals("minecraft:stone")?"minecraft:stone":"minecraft:dirt"));
    stage(info,r,before,finals,hives,new Pos(x,target,z),palette.get(cap));
    // Refill only the original water column; never raise sea or river level, never introduce water in dry columns.
    for(int y=target+1;y<=top;y++){
     BlockData next=palette.get(y<=water?"minecraft:water[level=0]":"minecraft:air");
     if(!next.equals(r.getBlockData(x,y,z)))stage(info,r,before,finals,hives,new Pos(x,y,z),next);
    }
    cols++;
   }
   commit(r,cx,cz,before,finals,hives,List.of(),List.of(),p->transitionEligible(p.x(),p.z()),"Transition");
   transitionSuccess.add(new CityOperations.Chunk(cx,cz));
   if(cols>0)logger.info("Transition graded "+cols+" columns at "+cx+","+cz);
  }catch(IllegalArgumentException ex){logger.warning("Transition chunk skipped "+cx+","+cz+": "+ex.getMessage());}
 }
 private boolean transitionEligible(int x,int z){return apron==null?transitionMask.eligible(x,z):apron.get(x,z)!=null;}
 boolean frozenApron(){return apron!=null&&transitionEnabled();}
 int auditApron(org.bukkit.Chunk chunk){
  if(!frozenApron())return 0;int failures=0;var world=chunk.getWorld();int cx=chunk.getX(),cz=chunk.getZ();
  for(int x=0;x<16;x++)for(int z=0;z<16;z++){var c=apron.get(cx*16+x,cz*16+z);if(c==null)continue;int y=Math.min(world.getMaxHeight()-1,world.getHighestBlockYAt(cx*16+x,cz*16+z,HeightMap.WORLD_SURFACE));
   while(y>=world.getMinHeight()&&!geo(chunk.getBlock(x,y,z).getType()))y--;
   if(y!=c.targetY())failures++;
  }return failures;
 }
 boolean ownsColumn(int x,int z){return plan.ownsColumn(x,z);}
 BitSet cityBiomeQuarts(CityOperations.Chunk c){return biomeQuarts(plan.cityChunk(c.x(),c.z()));}
 boolean freshApply(){return fresh&&apply;}
 Set<CityOperations.Chunk> plannedChunks(){return plan.chunks();}
 CityOperations.ChunkPlan chunkPlan(CityOperations.Chunk c){return plan.chunk(c.x(),c.z());}
 WorldManifest worldManifest(){return manifest;}
 Biome selectedBiome(){return cityBiome;}
 Set<CityOperations.Chunk> successfulCities(){return Set.copyOf(citySuccess);}
 Set<CityOperations.Chunk> requiredTransitionChunks(){
  if(!transitionEnabled())return Set.of();
  if(apron!=null)return apron.chunks();
  var out=new HashSet<CityOperations.Chunk>();
  for(int cx=Math.floorDiv(manifest.minX()-manifest.transitionWidth(),16);cx<=Math.floorDiv(manifest.maxX()+manifest.transitionWidth(),16);cx++)
   for(int cz=Math.floorDiv(manifest.minZ()-manifest.transitionWidth(),16);cz<=Math.floorDiv(manifest.maxZ()+manifest.transitionWidth(),16);cz++)
    if(transitionMask.touchesChunk(cx,cz))out.add(new CityOperations.Chunk(cx,cz));
  return out;
 }
 Set<CityOperations.Chunk> successfulTransitions(){return Set.copyOf(transitionSuccess);}
 BlockData intended(String state){return palette.get(state);}
 private void stage(WorldInfo info,LimitedRegion r,Map<Pos,BlockData> before,Map<Pos,BlockData> finals,Map<Pos,Beehive> hives,Pos p,BlockData next){
  if(p.y()<info.getMinHeight()||p.y()>=info.getMaxHeight()||!r.isInRegion(p.x(),p.y(),p.z()))throw new IllegalArgumentException("coordinate unavailable");
  BlockData old=before.computeIfAbsent(p,pt->r.getBlockData(pt.x(),pt.y(),pt.z()).clone());
  if(fresh && old.getMaterial()==Material.BEE_NEST) {
   // Only the freshly generated disposable city can intentionally remove native nests.
   // This is a typed tile snapshot path, NEVER a generic block-entity allowlist.
   hives.computeIfAbsent(p,pt->nativeNest(r,pt));
  } else if(!(fresh?nativeFresh(old.getMaterial()):natural(old.getMaterial())))throw new IllegalArgumentException("native block not qualified: "+old.getMaterial());
  if(before.size()>(fresh?98304:32768))throw new IllegalArgumentException("city delta too large");
  finals.put(p,next);
 }
 private void initializeTypedTile(LimitedRegion r,CityOperations.BlockEntitySpec spec){
  if(!fresh)throw new IllegalArgumentException("typed tile write outside fresh session");
  var state=r.getBlockState(spec.x(),spec.y(),spec.z());
  if(state instanceof org.bukkit.block.Lectern l){
    if(!state.getBlockData().equals(palette.get(spec.blockState()))||!typedTileMatches(state,spec))throw new IllegalArgumentException("lectern not explicitly empty: page="+l.getPage()+", snapshot="+l.isSnapshot()+", state="+state.getBlockData().getAsString()+", inventory="+Arrays.toString(l.getSnapshotInventory().getContents()));
    return;
  }
  if(!(state instanceof Container c)||!c.isSnapshot()||!state.getBlockData().equals(palette.get(spec.blockState()))
       ||!c.getPersistentDataContainer().isEmpty())throw new IllegalArgumentException("new typed tile state unavailable or not exact");
  if(Arrays.stream(c.getSnapshotInventory().getContents()).anyMatch(item->item!=null&&item.getType()!=Material.AIR))
    throw new IllegalArgumentException("new container not empty");
  if(spec.lootTable()!=null){
   if(!(c instanceof Lootable loot)||loot.getLootTable()!=null)throw new IllegalArgumentException("new loot container already has metadata");
   loot.setLootTable(lootTables.get(spec.lootTable()));loot.setSeed(spec.lootSeed());
   r.setBlockState(spec.x(),spec.y(),spec.z(),c);
  }
  if(!typedTileMatches(r.getBlockState(spec.x(),spec.y(),spec.z()),spec))throw new IllegalArgumentException("typed generated tile verification failed");
 }
 static boolean typedTileMatches(BlockState state,CityOperations.BlockEntitySpec spec){
  if(!state.getType().getKey().toString().equals(spec.id()))return false;
  if(state instanceof org.bukkit.block.Lectern l){return "minecraft:lectern".equals(spec.id())&&l.isSnapshot()&&l.getPersistentDataContainer().isEmpty()&&(l.getPage()==0||l.getPage()==-1)&&Arrays.stream(l.getSnapshotInventory().getContents()).noneMatch(item->item!=null&&item.getType()!=Material.AIR);}
  if(!(state instanceof Container c)||!c.isSnapshot()||!c.getPersistentDataContainer().isEmpty())return false;
  if(state instanceof org.bukkit.block.Furnace furnace&&(furnace.getBurnTime()!=0||furnace.getCookTime()!=0))return false;
  if(spec.lootTable()!=null){
   return Arrays.stream(c.getSnapshotInventory().getContents()).noneMatch(item->item!=null&&item.getType()!=Material.AIR)&&c instanceof Lootable loot&&loot.getLootTable()!=null&&loot.getLootTable().getKey().toString().equals(spec.lootTable())&&loot.getSeed()==spec.lootSeed();
  }
  return Arrays.stream(c.getSnapshotInventory().getContents()).noneMatch(item->item!=null&&item.getType()!=Material.AIR);
 }
 private static Beehive nativeNest(LimitedRegion r,Pos p) {
  BlockState state=r.getBlockState(p.x(),p.y(),p.z());
  if(!(state instanceof Beehive hive)||state.getType()!=Material.BEE_NEST
       ||!hive.isSnapshot()||!hive.getPersistentDataContainer().isEmpty()
       ||hive.getEntityCount()<0||hive.getEntityCount()>3||hive.getMaxEntities()!=3)
   throw new IllegalArgumentException("native bee nest not an unmodified vanilla snapshot");
  return hive;
 }
 private static int surface(WorldInfo info,LimitedRegion r,int x,int z){
  if(!r.isInRegion(x,info.getMaxHeight()-1,z))throw new IllegalArgumentException("column unavailable");
  for(int y=info.getMaxHeight()-1;y>=info.getMinHeight();y--)if(r.getType(x,y,z)!=Material.AIR)return y;
  throw new IllegalArgumentException("empty column");
 }
}
