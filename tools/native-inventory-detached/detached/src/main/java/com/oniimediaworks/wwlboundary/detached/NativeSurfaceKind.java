package com.oniimediaworks.wwlboundary.detached;
import java.util.Set;
/** One exact stock terrain material classification for both native survey
 * and native writer. Frozen stable terrain is real ground; normal ice is
 * a frozen-water surface, not a dry bed or authorized pier liquid. */
final class NativeSurfaceKind {
 private static final Set<String> WET=Set.of("water","kelp","kelp_plant","seagrass","tall_seagrass","ice","frosted_ice");
 private static final Set<String> AIR=Set.of("air","cave_air","void_air");
 static String base(String s){return NativeGround.base(s);}
 static boolean geology(String name){return NativeGround.geology(name);}
 static boolean wet(String state){return WET.contains(base(state))||state.contains("waterlogged=true");}
 static boolean skip(String state){String n=base(state);return AIR.contains(n)||wet(state)||n.equals("snow")||n.equals("powder_snow");}
}
