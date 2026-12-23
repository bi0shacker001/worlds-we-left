package com.oniimediaworks.firstlightworld;
import java.nio.file.*;
import java.util.*;
public final class WorldManifestTest {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static void reject(Runnable r){try{r.run();throw new AssertionError("accepted");}catch(IllegalArgumentException e){}}
 public static void main(String[] args)throws Exception{
  Path temp=Files.createTempDirectory("manifest-fixture");
  Path layout=temp.resolve("city_layout.json");Files.writeString(layout,"{}");
  Path manifest=temp.resolve("manifest.json");
  String json="""
  {"schema_version":1,"generator_version":"test","world_seed":42,"city_bounds":[-16,15,-16,15],"city_grade_y":72,"city_layout_sha256":"%s","rules":{"base_generator":"vanilla-seeded","transition_width":48,"seam":{"enabled":true,"band_blocks":6,"max_delta":3,"policy":"preview"},"lifecycle":{"enabled":false,"mode":"protective","protected_city":true,"preserve_player_inventory":true,"rollover_seconds":null,"rules_version":1}}}
  """.formatted(WorldManifest.sha(Files.readAllBytes(layout)));
  Files.writeString(manifest,json);var w=WorldManifest.read(manifest,layout);
  check(w.zone(-16,-16)==WorldManifest.Zone.CITY);
  check(w.zone(15,15)==WorldManifest.Zone.CITY);
  check(w.zone(-17,15)==WorldManifest.Zone.TRANSITION);
  check(w.zone(-64,15)==WorldManifest.Zone.TRANSITION);
  check(w.zone(-65,15)==WorldManifest.Zone.EXTERIOR);
  check(w.chunkZone(-1,-1)==WorldManifest.Zone.CITY);
  check(w.chunkZone(-5,0)==WorldManifest.Zone.EXTERIOR);
  var id=UUID.randomUUID();w.bind(temp.resolve("bindings"),id,42);w.bind(temp.resolve("bindings"),id,42);
  reject(()->w.verifySeed(43));w.lifecycle().requirePaperSafe();
  for(String mode:new String[]{"protective","progressive","random","amnesiac"})new LifecyclePolicy(false,mode,true,true,null,1).requirePaperSafe();
  reject(()->new LifecyclePolicy(true,"protective",true,true,null,1).requirePaperSafe());
  var random=new LifecyclePolicy(false,"random",true,true,null,1);
  check(random.randomIncludes(42,11,1,100)&&!random.randomIncludes(42,11,1,0));
  Files.writeString(manifest,json.replace("test","updated"));var changed=WorldManifest.read(manifest,layout);
  try{changed.bind(temp.resolve("bindings"),id,42);throw new AssertionError("silent mutation accepted");}catch(IllegalArgumentException e){}
  Files.writeString(layout,"{\"edited\":true}");
  try{WorldManifest.read(manifest,layout);throw new AssertionError("bad digest accepted");}catch(IllegalArgumentException e){}
  System.out.println("Manifest schema, signed seed, immutable pin, layout digest and all-world zone tests passed");
 }
}
