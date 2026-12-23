package com.oniimediaworks.firstlightworld;
import java.nio.file.*;
import java.util.*;
public class CityOperationsTest {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  Path root=Path.of(args[0]);var manifest=WorldManifest.read(root.resolve("manifest.json"),root.resolve("city-layout.json"));
  var ops=CityOperations.read(root.resolve("city-operations.json"),manifest);
  if(args.length>=2)check(ops.chunks().size()==Integer.parseInt(args[1]));
  long count=ops.chunks().stream().mapToLong(c->ops.chunk(c.x(),c.z()).operations().size()).sum();
  check(count>0);System.out.println("Native ops digest, bounds, "+ops.chunks().size()+" chunks and "+count+" ordered operations validated");
  Path changed=Files.createTempFile("ops-corrupt",".json");
  Files.writeString(changed,Files.readString(root.resolve("city-operations.json"))+" ");
  try{CityOperations.read(changed,manifest);throw new AssertionError("tampered operations accepted");}catch(IllegalArgumentException e){}finally{Files.delete(changed);}
 }
}
