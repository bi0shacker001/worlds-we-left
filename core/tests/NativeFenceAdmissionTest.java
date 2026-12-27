package com.oniimediaworks.wwlboundary;

import java.util.AbstractList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.function.IntBinaryOperator;
import static com.oniimediaworks.wwlboundary.NativeFenceAdmission.*;

/** Synthetic exact terrain/output blocks, not a Minecraft world. The first
 * test demonstrates an unsafe fence that the previous actual shared edge
 * rule legitimately admitted as an ordinary one-block step. */
public final class NativeFenceAdmissionTest {
    private static final int CELLS=98_304;
    private static final String FENCE="minecraft:oak_fence[north=false,east=true,south=false,west=true,waterlogged=false]";
    private static final String GATE="minecraft:oak_fence_gate[facing=east,open=false,powered=false,in_wall=false]";
    private static int checks;
    private static void ok(Runnable test){test.run();checks++;}
    private static void no(boolean condition){if(!condition)throw new AssertionError();checks++;}
    private static void reject(String reason,Runnable task){
        try{task.run();}catch(IllegalArgumentException ex){
            if(!ex.getMessage().contains(reason))throw new AssertionError(ex);
            checks++;return;
        }
        throw new AssertionError("unsafe fence admitted: "+reason);
    }
    private static int index(int x,int y,int z){return (y+64)*256+z*16+x;}
    private static List<String> terrain(IntBinaryOperator top, Map<Integer,String> overlay) {
        return new AbstractList<>() {
            public int size(){return CELLS;}
            public String get(int i){
                String state=overlay.get(i);
                if(state!=null)return state;
                return i/256-64<=top.applyAsInt(i%16,(i/16)%16)
                    ?"minecraft:stone":"minecraft:air";
            }
        };
    }
    private static BitSet fence(int x,int y,int z,String state){
        BitSet b=new BitSet(CELLS);markFence(b,x,y,z,x,y,z,state);return b;
    }
    private static List<String> output(IntBinaryOperator top,int x,int y,int z,String state){
        return terrain(top,Map.of(index(x,y,z),state));
    }
    private static int noExterior(int x,int z){throw new AssertionError("unexpected sampling "+x+","+z);}

    public static void main(String[] args){
        ok(()->NativeEdgeAdmission.verifyFixed(64,65,"previous one-block grade rule"));
        var ordinary=NativeEdgeAdmission.dryColumn(64,64);
        var step=NativeEdgeAdmission.nativeColumn(65,"minecraft:stone");
        ok(()->NativeEdgeAdmission.verify(ordinary,step,"previous native step rule"));

        IntBinaryOperator raised=(x,z)->x==9&&z==8?65:64;
        var f=fence(8,65,8,FENCE);
        reject("terrain defeats",()->verifyFences(0,0,terrain(raised,Map.of()),
            output(raised,8,65,8,FENCE),f,NativeFenceAdmissionTest::noExterior));
        for(int[] side:new int[][]{{-1,0},{0,1},{0,-1}}){
            IntBinaryOperator raisedOther=(x,z)->x==8+side[0]&&z==8+side[1]?65:64;
            reject("terrain defeats",()->verifyFences(0,0,terrain(raisedOther,Map.of()),
                output(raisedOther,8,65,8,FENCE),f,NativeFenceAdmissionTest::noExterior));
        }
        IntBinaryOperator flat=(x,z)->64;
        ok(()->verifyFences(0,0,terrain(flat,Map.of()),output(flat,8,65,8,FENCE),f,
            NativeFenceAdmissionTest::noExterior));
        IntBinaryOperator buried=(x,z)->x==8&&z==8?65:64;
        reject("buried",()->verifyFences(0,0,terrain(buried,Map.of()),
            output(buried,8,65,8,FENCE),f,NativeFenceAdmissionTest::noExterior));
        // An exact retained native neighbor across a negative chunk boundary.
        BitSet boundary=fence(15,65,8,GATE);
        reject("terrain defeats",()->verifyFences(-1,-1,terrain(flat,Map.of()),
            output(flat,15,65,8,GATE),boundary,(x,z)->{
                no(x==0&&z==-8); return 65;
            }));
        ok(()->verifyFences(-1,-1,terrain(flat,Map.of()),output(flat,15,65,8,GATE),boundary,
            (x,z)->{no(x==0&&z==-8);return 64;}));
        BitSet north=fence(8,65,0,GATE);
        reject("terrain defeats",()->verifyFences(0,-1,terrain(flat,Map.of()),
            output(flat,8,65,0,GATE),north,(x,z)->{
                no(x==8&&z==-17); return 65;
            }));
        // Exterior snow/ice/water or a solid obstruction is not silently
        // ignored even when the underlying geological bed is lower.
        for(String state:List.of("minecraft:snow[layers=8]","minecraft:water[level=0]",
                                 "minecraft:ice","minecraft:dirt")){
            var blocks=terrain(flat,Map.of(index(9,65,8),state));
            no(terrainTop(blocks,9,8)==65);
            reject("terrain defeats",()->verifyFences(0,0,blocks,output(flat,8,65,8,FENCE),f,
                NativeFenceAdmissionTest::noExterior));
        }
        // Final authored output, not a transient earlier fence, is checked.
        ok(()->verifyFences(0,0,terrain(raised,Map.of()),output(raised,8,65,8,"minecraft:air"),
            f,NativeFenceAdmissionTest::noExterior));
        // Neighboring architectural fences/walls are not terrain obstacles.
        var architecture=terrain(flat,Map.of(index(8,65,8),FENCE,index(9,65,8),"minecraft:stone_bricks"));
        ok(()->verifyFences(0,0,terrain(flat,Map.of()),architecture,f,NativeFenceAdmissionTest::noExterior));
        // No fence candidate, no new sampling or terrain proof.
        ok(()->verifyFences(0,0,List.of(),List.of(),new BitSet(),NativeFenceAdmissionTest::noExterior));
        no(!isFence("minecraft:oak_fence_gate_item"));
        no(!isFence("minecraft:oak_trapdoor"));
        no(isFence("minecraft:nether_brick_fence"));
        reject("outside",()->markFence(new BitSet(),-1,64,0,0,64,0,FENCE));
        reject("invalid retained",()->verifyFences(-1,-1,terrain(flat,Map.of()),
            output(flat,15,65,8,GATE),boundary,(x,z)->Integer.MIN_VALUE));
        reject("incomplete",()->verifyFences(0,0,List.of(),List.of(),f,
            NativeFenceAdmissionTest::noExterior));
        System.out.println("WWL_NATIVE_FENCE_ADMISSION_PASS checks="+checks);
    }
}
