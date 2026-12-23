package com.oniimediaworks.wwlboundary.detached;

import java.util.Set;

/** Shared explicit vanilla 1.21.1 geology for native pre-feature terrain.
 * Classification only: no cut/fill, fluid, hazard or ownership permission.
 */
public final class NativeGround {
 private NativeGround(){}
 public static final String POLICY="native-ground-explicit-v1";
 private static final Set<String> GEOLOGY=Set.of(
  "bedrock","stone","deepslate","granite","diorite","andesite",
  "tuff","calcite","dripstone_block","gravel","sand","red_sand","sandstone","red_sandstone",
  "dirt","coarse_dirt","grass_block","podzol","mycelium","mud","clay","rooted_dirt",
  "terracotta","white_terracotta","orange_terracotta","magenta_terracotta","light_blue_terracotta",
  "yellow_terracotta","lime_terracotta","pink_terracotta","gray_terracotta","light_gray_terracotta",
  "cyan_terracotta","purple_terracotta","blue_terracotta","brown_terracotta","green_terracotta","red_terracotta","black_terracotta",
  "packed_mud","moss_block","snow_block","packed_ice","blue_ice","basalt","smooth_basalt",
  "blackstone","obsidian","netherrack","magma_block","mossy_cobblestone",
  "coal_ore","iron_ore","copper_ore","gold_ore","redstone_ore","lapis_ore","diamond_ore","emerald_ore",
  "deepslate_coal_ore","deepslate_iron_ore","deepslate_copper_ore","deepslate_gold_ore",
  "deepslate_redstone_ore","deepslate_lapis_ore","deepslate_diamond_ore","deepslate_emerald_ore",
  "nether_gold_ore","nether_quartz_ore","raw_iron_block","raw_copper_block","ancient_debris");
 // Explicit known non-ground only. Do not skip arbitrary plants, leaves,
 // blocks with suffixes, unknown registry IDs or foreign namespace.
 private static final Set<String> NON_GROUND=Set.of("air","cave_air","void_air","water","lava","snow","powder_snow","ice");
 public static String base(String state){
  if(state==null||!state.startsWith("minecraft:"))throw new IllegalArgumentException("unqualified native block state");
  int i=state.indexOf('[');return state.substring(10,i<0?state.length():i);
 }
 public static boolean geology(String base){return GEOLOGY.contains(base);}
 public static boolean nonGround(String base){return NON_GROUND.contains(base);}
}
