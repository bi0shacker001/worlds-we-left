package com.oniimediaworks.firstlightworld;
import java.util.*;
import java.lang.reflect.*;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.generator.WorldInfo;
import org.bukkit.generator.LimitedRegion;
import static com.oniimediaworks.firstlightworld.FirstlightWorldPlugin.*;

public final class AdapterTest {
    record Cell(int x,int y,int z){}
    static final UUID ID=UUID.randomUUID();
    static final long SEED=42;
    static WorldInfo info(long seed){
        return (WorldInfo)Proxy.newProxyInstance(WorldInfo.class.getClassLoader(),new Class[]{WorldInfo.class},(p,m,a)->switch(m.getName()){
            case "getUID"->ID; case "getSeed"->seed; case "getMinHeight"->-64; case "getMaxHeight"->128;
            default -> throw new UnsupportedOperationException(m.getName());
        });
    }
    static final class Region {
        final Map<Cell,Material> writes=new HashMap<>(), overrides=new HashMap<>();
        int calls;
        int throwAt=0;
        final LimitedRegion region=(LimitedRegion)Proxy.newProxyInstance(LimitedRegion.class.getClassLoader(),new Class[]{LimitedRegion.class},(p,m,a)->{
            switch(m.getName()) {
                case "isInRegion": return a.length==3;
                case "getType": {
                    Cell c=new Cell((int)a[0],(int)a[1],(int)a[2]);
                    return writes.getOrDefault(c, overrides.getOrDefault(c, initial(c)));
                }
                case "setType": {
                    Cell cell=new Cell((int)a[0],(int)a[1],(int)a[2]);
                    if(cell.x<0||cell.x>15||cell.z<0||cell.z>15)throw new AssertionError("neighbor write "+cell);
                    if(++calls==throwAt)throw new IllegalStateException("inject write failure");
                    writes.put(cell,(Material)a[3]);
                    return null;
                }
                default:throw new UnsupportedOperationException(m.getName());
            }
        });
        Material initial(Cell c) {
            int h=c.x<0?72:70;
            return c.y>h?Material.AIR:c.y==h?Material.GRASS_BLOCK:c.y>=64?Material.DIRT:Material.STONE;
        }
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static SeamPopulator pop(boolean apply,Map<Key,Existing> keys) {return new SeamPopulator(keys,ID,SEED,apply,6,3,Logger.getAnonymousLogger(),new WorldManifest(1,"test",SEED,1000,1100,1000,1100,72,48,true,6,3,"apply","","",new LifecyclePolicy(false,"protective",true,true,null,1),"","preview","minecraft:plains",null,"flat-grade-v1",new WorldManifest.Basements(false,-64)),null);}
    public static void main(String[] args){
        var keys=Map.of(new Key(-1,0),new Existing(SEED,ID));
        var r=new Region();
        pop(true,keys).populate(info(SEED),new Random(123),0,0,r.region);
        check(r.calls>0);
        check(r.writes.get(new Cell(0,72,8))==Material.GRASS_BLOCK);
        check(r.writes.keySet().stream().noneMatch(c->c.z()==0||c.z()==15||c.x()==15));
        check(r.writes.keySet().stream().noneMatch(c->c.x()>=6));
        var disabled=new Region();pop(false,keys).populate(info(SEED),new Random(),0,0,disabled.region);check(disabled.calls==0);
        var foreign=new Region();pop(true,keys).populate(info(SEED+1),new Random(),0,0,foreign.region);check(foreign.calls==0);
        var existingSource=new Region();pop(true,Map.of(new Key(0,0),new Existing(SEED,ID))).populate(info(SEED),new Random(),0,0,existingSource.region);check(existingSource.calls==0);
        for(Material hazard:List.of(Material.WATER,Material.OAK_LOG,Material.CAVE_AIR,Material.CHEST,Material.COAL_ORE)){
            var unsafe=new Region();
            unsafe.overrides.put(new Cell(0,hazard==Material.OAK_LOG||hazard==Material.WATER?71:68,8),hazard);
            pop(true,keys).populate(info(SEED),new Random(),0,0,unsafe.region);check(unsafe.calls==0);
        }
        var failed=new Region();failed.throwAt=5;
        try {pop(true,keys).populate(info(SEED),new Random(),0,0,failed.region);throw new AssertionError("no injected failure");}
        catch(IllegalStateException expected) {check(failed.writes.entrySet().stream().allMatch(e->failed.initial(e.getKey())==e.getValue()));}
        System.out.println("Adapter fixture: preview, real bounded writes, same seed, existing-only anchors, unknown edge taper, hazards, injected rollback passed");
    }
}
