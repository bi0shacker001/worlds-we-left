package com.oniimediaworks.firstlightworld;
import java.nio.file.*;
public final class CrossManifestTest {
 public static void main(String[] args)throws Exception {
    Path root=Path.of(args[0]);
    var m=WorldManifest.read(root.resolve("manifest.json"),root.resolve("city-layout.json"));
    if(m.worldSeed()!=42||m.cityGradeY()!=80||m.minX()!=-180||m.maxZ()!=180||
      m.zone(181,0)!=WorldManifest.Zone.TRANSITION||m.zone(229,0)!=WorldManifest.Zone.EXTERIOR||
      m.lifecycle().enabled()||!"preview".equals(m.seamPolicy()))throw new AssertionError("unexpected cross-language manifest");
    System.out.println("Consumed matching Python WWL city plan and manifest "+m.manifestDigest());
 }
}
