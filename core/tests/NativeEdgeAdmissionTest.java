package com.oniimediaworks.wwlboundary;

import static com.oniimediaworks.wwlboundary.NativeEdgeAdmission.*;

/** Synthetic pre-feature columns; run without Minecraft or a world directory. */
public final class NativeEdgeAdmissionTest {
    private static int checks;
    private static void ok(Runnable proof) { proof.run(); checks++; }
    private static void reject(String reason, Runnable proof) {
        try { proof.run(); } catch (IllegalArgumentException bad) {
            if (!bad.getMessage().contains(reason)) throw new AssertionError(bad);
            checks++;
            return;
        }
        throw new AssertionError("unsafe edge admitted: " + reason);
    }
    private static void expect(boolean result) {
        if (!result) throw new AssertionError("unexpected surface classification");
        checks++;
    }

    public static void main(String[] args) {
        // Exact fixed grades: independent of native sampling or old cliffs.
        for (int x : new int[]{-17,-16,-1,0,15,16}) {
            String edge = x + ",0 -> " + (x+1) + ",0";
            ok(() -> verifyFixed(70, 70, edge));
            ok(() -> verifyFixed(70, 71, edge));
            reject("fixed authored", () -> verifyFixed(70, 72, edge));
            reject("fixed authored", () -> verifyFixed(90, 70, edge));
        }
        // Old 30-block native cliff must not authorize a new fixed/apron or
        // apron/apron cliff, even when the final grade gap shrank.
        var low = dryColumn(50, 65);
        var high = dryColumn(80, 70);
        reject("authored cliff", () -> verify(low, high, "apron edge"));
        reject("authored cliff", () -> verify(high, low, "reverse apron edge"));
        ok(() -> verify(low, dryColumn(80, 67), "two-block apron slope"));

        // Surface liquid must be classified from the actual retained voxel,
        // excluding subterranean fluids and dry geology.
        for (String state : new String[]{
             "minecraft:water[level=0]", "minecraft:water[level=5]",
             "minecraft:lava[level=0]", "minecraft:kelp[age=4]",
             "minecraft:seagrass", "minecraft:stone_stairs[waterlogged=true]",
             "minecraft:ice", "minecraft:frosted_ice[age=1]"}) {
            var wet = nativeColumn(62, state);
            expect(wet.retainedWetSurface() == 62);
            var cut = dryColumn(70, 61);
            reject("below retained", () -> verify(cut, wet, "retained wet edge"));
            reject("below retained", () -> verify(wet, cut, "reverse wet edge"));
            ok(() -> verify(dryColumn(70, 62), wet, "level bank"));
            ok(() -> verify(dryColumn(70, 63), wet, "higher dry bank"));
        }
        for (String state : new String[]{"minecraft:stone", "minecraft:grass_block[snowy=false]",
            "minecraft:stone_stairs[waterlogged=false]", "minecraft:water_cauldron[level=1]",
            "minecraft:packed_ice", "minecraft:blue_ice"}) {
            expect(nativeColumn(62, state).retainedWetSurface()==NO_RETAINED_WET);
        }
        reject("unqualified", () -> nativeColumn(62, "other:unknown"));
        // Projection uses the writer's actual submerged/no-op branches.
        var lake=nativeColumn(62,"minecraft:water[level=0]");
        expect(!projectApron(55,55,lake).authoredDry());
        expect(projectApron(55,60,lake).retainedWetSurface()==62);
        expect(projectApron(55,63,lake).authoredDry());
        reject("below retained", () -> verify(dryColumn(67,61),
            projectApron(55,60,lake), "submerged fill keeps water"));
        ok(() -> verify(dryColumn(65,63),projectApron(55,64,lake),
            "reclaimed bank"));
        var bluff=nativeColumn(90,-64,y->y==72?"minecraft:water[level=0]":"minecraft:stone");
        expect(bluff.retainedWetSurface()==72);
        reject("below retained", () -> verify(dryColumn(70,70),bluff,"hidden wet bluff"));
        ok(() -> verify(dryColumn(72,72),bluff,"dry land at pocket height"));
        var deep=nativeColumn(90,-64,y->y==30?"minecraft:lava[level=0]":"minecraft:stone");
        ok(() -> verify(dryColumn(70,70),deep,"deep fluid below dry grade"));
        reject("invalid", () -> nativeColumn(400,-64,y->"minecraft:stone"));
        reject("invalid", () -> nativeColumn(Integer.MIN_VALUE,Integer.MIN_VALUE,y->"minecraft:stone"));
        // Native-to-native edges remain intact; ordinary untouched exterior
        // escarpments must not cause arbitrary world regrading.
        ok(() -> verify(nativeColumn(60,"minecraft:stone"),
                        nativeColumn(90,"minecraft:stone"), "untouched cliff"));
        ok(() -> verify(dryColumn(70, 70), nativeColumn(90,"minecraft:stone"),
                        "unchanged dry/native cliff"));
        reject("add", () -> verify(dryColumn(70, 67), nativeColumn(90,"minecraft:stone"),
                                    "worsened dry/native cliff"));
        // The classical flood hole: a one-block authored cut looked fine
        // under the old absolute difference test; explicit fluid gate wins.
        reject("below retained", () -> verify(dryColumn(63,61),
            nativeColumn(62,"minecraft:water[level=0]"), "tiny cut"));
        // Actual Paper seed123 failure, native surface 69/63, proposed
        // dry apron 70/67. Repair through terrain preparation, never by
        // admitting the existing 3-block authored cliff.
        java.util.function.IntBinaryOperator absent=(x,z)->NO_RETAINED_WET;
        java.util.function.IntBinaryOperator witness=(x,z)->z!=-16?NO_RETAINED_WET:
                x==244?70:x==245?67:NO_RETAINED_WET;
        reject("cliff",()->verify(dryColumn(69,70),dryColumn(63,67),"seed123 prior"));
        int fixedHigh=raisedApronTarget(244,-16,70,319,witness,absent);
        int fixedLow=raisedApronTarget(245,-16,67,319,witness,absent);
        expect(fixedHigh==70&&fixedLow==68);
        ok(()->verify(dryColumn(69,fixedHigh),dryColumn(63,fixedLow),"seed123 prepared"));
        expect(raisedApronTarget(245,-16,67,67,witness,absent)==67);
        expect(raisedApronTarget(245,-16,67,319,witness,
                (x,z)->x==246&&z==-16?65:NO_RETAINED_WET)==67);
        expect(raisedApronTarget(245,-16,67,319,absent,absent)==67);
        // Exact failure witnesses from Paper whole-city seeds 123 and
        // -987654321. Native wet 62 against dry targets 66/65 must fail;
        // native coast ceiling 64 repairs only the optional authored column.
        var coast = nativeColumn(62, "minecraft:water[level=0]");
        reject("cliff",()->verify(coast,dryColumn(64,66),"Paper 251,-64"));
        int coastCap = retainedCoastCeiling(64,coast);
        expect(coastCap==64);
        int coastBase = coastalApronBase(64,64,66,62,coastCap);
        expect(coastBase==64);
        ok(()->verify(coast,projectApron(64,coastBase,nativeColumn(64,"minecraft:grass_block")),"Paper 251,-64 prepared"));
        reject("cliff",()->verify(coast,dryColumn(62,65),"Paper 238,-13"));
        int reclaimed=coastalApronBase(58,62,65,62,retainedCoastCeiling(62,coast));
        expect(reclaimed==64);
        ok(()->verify(coast,projectApron(58,reclaimed,coast),"Paper 238,-13 prepared"));
        expect(raisedApronTarget(238,-13,reclaimed,64,(x,z)->70,absent)==64);
        int inlandCap=coastalApronCeiling(239,-13,(x,z)->x==238&&z==-13?64:Integer.MAX_VALUE);
        expect(inlandCap==66);
        int inland=coastalApronBase(64,64,70,Integer.MIN_VALUE,inlandCap);
        expect(inland==66);
        ok(()->verify(dryColumn(62,reclaimed),dryColumn(64,inland),"coast halo"));
        expect(coastalApronCeiling(244,-13,(x,z)->x==238&&z==-13?64:Integer.MAX_VALUE)==Integer.MAX_VALUE);

        expect(retainedCoastCeiling(64,nativeColumn(62,"minecraft:stone"))==Integer.MAX_VALUE);
        expect(coastalApronBase(65,65,66,62,64)==66); // no deeper excavation
        expect(coastalApronBase(58,62,65,62,62)==65); // refuse submergence
        expect(coastalApronBase(58,62,65,65,64)==65); // refuse flooding
        reject("below retained",()->verify(dryColumn(65,63),nativeColumn(65,"minecraft:water[level=0]"),"guard still strict"));
        // Actual Paper seed123 fixed column native -6, grade67: do not
        // silently approve 73 blocks of fill. Only a shallow dry slab with
        // bounded lateral support may bridge the cavity without burial.
        expect(elevatedDrySpan(-6,67,true,true,true));
        expect(!elevatedDrySpan(-6,67,false,true,true));
        expect(!elevatedDrySpan(-6,67,true,false,true));
        expect(!elevatedDrySpan(-6,67,true,true,false));
        expect(!elevatedDrySpan(3,67,true,true,true));
        expect(elevatedWetSpan(-4,67,62,true,true));
        expect(!elevatedWetSpan(-4,67,65,true,true)); // water intersects slab
        expect(!elevatedWetSpan(-4,67,62,false,true)); // plot/load-bearing structure
        expect(!elevatedWetSpan(-4,67,62,true,false)); // unknown/flowing/obstructed
        expect(!elevatedWetSpan(3,67,62,true,true)); // normal fill gate still applies

        ok(()->verifyElevatedSpanDistance(0,"native bank"));
        ok(()->verifyElevatedSpanDistance(4,"four-step slab"));
        reject("bounded lateral anchor",()->verifyElevatedSpanDistance(5,"unsupported span"));
        reject("bounded lateral anchor",()->verifyElevatedSpanDistance(-1,"no anchor"));
        // Actual seed123 v4 witness: 67 vs optional reclaimed 64, native
        // surfaces 68/62. Preserve the native wet bay only when every
        // adjacent provisional edge passes; do not allow an authored cliff.
        var highBank=dryColumn(68,67);
        var reclaimedBank=dryColumn(62,64);
        var wetBay=nativeColumn(62,"minecraft:water[level=0]");
        reject("cliff",()->verify(highBank,reclaimedBank,"-109,234 -> -109,235"));
        expect(safeRetainedWetApron(reclaimedBank,wetBay,java.util.List.of(highBank)));
        ok(()->verify(highBank,wetBay,"retained wet bay"));
        expect(!safeRetainedWetApron(reclaimedBank,wetBay,java.util.List.of(highBank,dryColumn(62,66))));
        expect(!safeRetainedWetApron(reclaimedBank,wetBay,java.util.List.of(highBank,dryColumn(65,61))));
        expect(!safeRetainedWetApron(reclaimedBank,wetBay,java.util.List.of(dryColumn(62,64))));
        expect(!safeRetainedWetApron(reclaimedBank,nativeColumn(62,"minecraft:stone"),java.util.List.of(highBank)));
        // Negative seed v5: both native surfaces 58, authored 60 and 63.
        // A bounded optional fill ceiling produces 62 without changing
        // the lower native column, fixed grades or the strict verifier.
        reject("cliff",()->verify(dryColumn(58,60),dryColumn(58,63),"21,264 -> 22,264"));
        int optionalCap=optionalFillCeiling(22,264,63,(x,z)->x==21&&z==264?60:NO_RETAINED_WET);
        expect(optionalCap==62);
        int optional=coastalApronBase(58,58,63,NO_RETAINED_WET,optionalCap);
        expect(optional==62);
        ok(()->verify(dryColumn(58,60),dryColumn(58,optional),"optional prepared"));
        expect(coastalApronBase(64,64,66,NO_RETAINED_WET,62)==66); // no deepened cut
        expect(coastalApronBase(55,62,65,62,62)==65); // no submergence
        // Negative seed v6: raising an optional 55->56 worsened the
        // pre-existing two-block dry native edge against retained 53.
        var retainedDry=nativeColumn(53,"minecraft:stone");
        reject("cliff",()->verify(dryColumn(55,56),retainedDry,"11,270 -> 11,271"));
        int dryCap=retainedDryFillCeiling(55,retainedDry);
        expect(dryCap==55);
        expect(coastalApronBase(55,55,56,NO_RETAINED_WET,dryCap)==55);
        ok(()->verify(nativeColumn(55,"minecraft:stone"),retainedDry,"native edge retained"));
        expect(retainedDryFillCeiling(55,dryColumn(53,54))==Integer.MAX_VALUE);
        expect(retainedDryFillCeiling(55,nativeColumn(53,"minecraft:water[level=0]"))==Integer.MAX_VALUE);
        // v7 positive: optional cut 76->75 worsens retained 78/76.
        var cut=constrainRetained(new FitBounds(75,76,false),76,nativeColumn(78,"minecraft:stone"));
        expect(cut.lower()==76&&cut.upper()==76);
        expect(fitOptional(223,-214,75,(x,z)->x==223&&z==-214?cut:null)==76);
        // v7 negative: an upstream optional cap at 22,264 must reach the
        // subsequent columns; fitting one pair in isolation creates 64->67.
        reject("cliff",()->verify(dryColumn(58,64),dryColumn(58,67),"ripple prior"));
        java.util.function.BiFunction<Integer,Integer,FitBounds> chain=(x,z)->z!=264?null:
          x==21?new FitBounds(60,60,true):x>=22&&x<=25?new FitBounds(58,67,false):
          x==26?new FitBounds(67,67,true):null;
        int[] fitted=new int[6];
        for(int x=21;x<=26;x++)fitted[x-21]=fitOptional(x,264,x==21?60:67,chain);
        expect(fitted[0]==60&&fitted[5]==67);
        for(int i=0;i<5;i++){int a=fitted[i],b=fitted[i+1];ok(()->verify(dryColumn(58,a),dryColumn(58,b),"common interval ripple"));}
        for(int x=26;x>=21;x--)expect(fitted[x-21]==fitOptional(x,264,x==21?60:67,chain));
        expect(fitOptional(0,0,60,(x,z)->x==0&&z==0?new FitBounds(61,59,false):null)==60);
        var impossible=fitOptionalEvidence(0,0,60,(x,z)->z!=0?null:x==0?new FitBounds(58,62,false):
            x==1?new FitBounds(66,66,true):null);
        expect(impossible.conflict()&&impossible.target()==60&&impossible.lower()==64&&impossible.upper()==62);
        expect(impossible.lowerAt().equals("1,0")&&impossible.upperAt().equals("0,0"));
        // Exact v8 native conflict: the raw preference of 60 is not an
        // engineering limit. Within the reserved direction/displacement,
        // a 61/63 transition is physically possible.
        var lowSoft=optionalPhysicalBounds(58,58,60);var highSoft=optionalPhysicalBounds(58,58,63);
        java.util.function.BiFunction<Integer,Integer,FitBounds> softPair=(x,z)->z!=264?null:
          x==21?lowSoft:x==22?highSoft:x==23?new FitBounds(65,65,true,65):null;
        var aSoft=fitPreferredEvidence(21,264,60,softPair);var bSoft=fitPreferredEvidence(22,264,63,softPair);
        expect(!aSoft.conflict()&&!bSoft.conflict()&&aSoft.target()==61&&bSoft.target()==63);
        ok(()->verify(dryColumn(58,aSoft.target()),dryColumn(58,bSoft.target()),"soft negative native pair"));
        // Exact positive wet reclamation preference64, adjacent dry cut68;
        // retained border can cap the wet side to64 so the dry cut must
        // extend to66, inside the previously established physical limit.
        var wetSoft=constrainRetained(optionalPhysicalBounds(52,62,64),62,nativeColumn(62,"minecraft:water[level=0]"));
        var drySoft=optionalPhysicalBounds(69,69,68);
        java.util.function.BiFunction<Integer,Integer,FitBounds> softCoast=(x,z)->z!=235?null:
          x==-108?wetSoft:x==-107?drySoft:null;
        var wetFit=fitPreferredEvidence(-108,235,64,softCoast);var dryFit=fitPreferredEvidence(-107,235,68,softCoast);
        expect(!wetFit.conflict()&&!dryFit.conflict()&&wetFit.target()==64&&dryFit.target()==66);
        ok(()->verify(dryColumn(62,wetFit.target()),dryColumn(69,dryFit.target()),"soft coast native pair"));
        expect(wetSoft.lower()==63&&wetSoft.upper()==64&&drySoft.upper()==69);
        expect(optionalPhysicalBounds(58,58,60).upper()==122);
        expect(optionalPhysicalBounds(-60,-60,-61).lower()==-64);
        reject("invalid reserved",()->optionalPhysicalBounds(58,58,123));
        expect(fitPreferredEvidence(0,0,60,(x,z)->x==0&&z==0?new FitBounds(61,59,false,60):null).conflict());
        // The actual writer admits both native dry cut/fill directions.
        // Prior soft fill direction would artificially insist on >=70 even
        // when its raw plan was a cut. Protected native marks make the
        // minimum cut grade explicit and are never removed by that fit.
        var dryBoth=optionalDryPhysicalBounds(70,70,81,65);
        expect(dryBoth.lower()==66&&dryBoth.upper()==134&&dryBoth.preferred()==81);
        expect(optionalDryPhysicalBounds(70,70,81,70).lower()==70);
        expect(optionalDryPhysicalBounds(70,70,69,NO_RETAINED_WET).upper()==134);
        expect(optionalDryPhysicalBounds(52,62,64,51).equals(optionalPhysicalBounds(52,62,64)));
        var dryNeighbor=constrainRetained(dryBoth,70,nativeColumn(66,"minecraft:stone"));
        expect(dryNeighbor.upper()==70);
        // An upstream optional preferred-fill native ground may safely be
        // cut by one inside the existing dry physical limit to resolve a
        // chained edge, not by altering the retained endpoint.
        java.util.function.BiFunction<Integer,Integer,FitBounds> directionalGraph=(x,z)->z!=0?null:
          x==0?dryNeighbor:x>=1&&x<=6?optionalDryPhysicalBounds(78,78,80,65):
          x==7?optionalDryPhysicalBounds(85,85,86,65):null;
        var previousDirection=fitPreferredEvidence(0,0,81,(x,z)->z!=0?null:x==0?dryNeighbor:
          x>=1&&x<=6?optionalPhysicalBounds(78,78,80):x==7?optionalPhysicalBounds(85,85,86):null);
        expect(previousDirection.conflict());
        int last=fitPreferredEvidence(0,0,81,directionalGraph).target();
        expect(last<=70);
        for(int x=1;x<=7;x++){var next=fitPreferredEvidence(x,0,80,directionalGraph);expect(!next.conflict());int a=last,b=next.target();ok(()->verify(dryColumn(78,a),dryColumn(78,b),"direction soft chain"));last=b;}
        // v10 actual hard outer slope: native70 versus retained66; at
        // distance39 of width48 this genuinely optional natural grade can
        // remain unchanged. A retained edge still requires physical proof.
        var naturalSeventy=nativeColumn(70,"minecraft:stone");
        var naturalSixtySix=nativeColumn(66,"minecraft:stone");
        expect(retainNaturalOuterApron(39,48,naturalSeventy,java.util.List.of(naturalSixtySix)));
        expect(!retainNaturalOuterApron(24,48,naturalSeventy,java.util.List.of(naturalSixtySix)));
        expect(!retainNaturalOuterApron(49,48,naturalSeventy,java.util.List.of(naturalSixtySix)));
        expect(!retainNaturalOuterApron(39,48,naturalColumn(70,"minecraft:water[level=0]"),java.util.List.of(naturalSixtySix)));
        expect(!retainNaturalOuterApron(39,48,naturalSeventy,java.util.List.of(nativeColumn(68,"minecraft:stone"))));
        ok(()->verify(naturalSeventy,naturalSixtySix,"actual native steep ground unchanged"));
        reject("cliff",()->verify(dryColumn(70,81),naturalSixtySix,"unsafe authored imitation"));
        reject("cliff",()->verify(naturalSeventy,dryColumn(71,75),"retention still strict"));
        ok(()->verify(naturalSeventy,dryColumn(71,72),"retention compatible grade"));
        // Optional submerged bank with unsupported bed becomes native no-op,
        // not a fabricated anchor or a relaxed wet-boundary gate.
        expect(!optionalSubmergedBed(53,true,false));
        expect(!optionalSubmergedBed(-64,true,true));
        expect(optionalSubmergedBed(53,true,true));
        reject("below retained",()->verify(dryColumn(67,61),lake,"retained unsupported bank"));
        System.out.println("WWL_NATIVE_EDGE_ADMISSION_PASS checks=" + checks);
    }
}
