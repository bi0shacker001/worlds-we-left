package com.oniimediaworks.firstlightworld;
import com.google.gson.JsonParser;
public final class ChestMetadataTest {
 static String DRY="minecraft:chest[facing=north,type=single,waterlogged=false]";
 static CityOperations.ChestLoot parse(String state,String json){return CityOperations.chestLoot(state,JsonParser.parseString(json).getAsJsonObject());}
 static void reject(String state,String json){try{parse(state,json);throw new AssertionError(json);}catch(IllegalArgumentException|ArithmeticException good){}}
 public static void main(String[] args){
  if(parse(DRY,"{\"Items\":[]}").table()!=null||parse(DRY,"{\"Items\":[]}").seed()!=null)throw new AssertionError();
  var loot=parse(DRY,"{\"LootTable\":\"minecraft:chests/village/village_plains_house\",\"LootTableSeed\":-42}");
  if(loot.seed()!=-42L||!loot.table().startsWith("minecraft:"))throw new AssertionError();
  reject(DRY,"{}");reject(DRY,"{\"Items\":[{}]}");reject(DRY,"{\"Items\":[],\"LootTable\":\"minecraft:test\",\"LootTableSeed\":0}");
  reject(DRY,"{\"LootTable\":\"minecraft:test\"}");reject(DRY,"{\"LootTable\":\"minecraft:test\",\"LootTableSeed\":\"1\"}");
  reject(DRY,"{\"LootTable\":\"minecraft:test\",\"LootTableSeed\":1.5}");reject(DRY,"{\"Items\":[],\"CustomName\":\"x\"}");
  reject(DRY.replace("single","left"),"{\"Items\":[]}");reject(DRY.replace("false","true"),"{\"Items\":[]}");
  try{DirectPalette.require("minecraft:command_block");throw new AssertionError();}catch(IllegalArgumentException good){}
  System.out.println("Typed empty/loot chest exact metadata and explicit palette negative tests PASS");
 }
}
