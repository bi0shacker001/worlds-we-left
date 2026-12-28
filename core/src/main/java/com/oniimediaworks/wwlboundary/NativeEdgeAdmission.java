package com.oniimediaworks.wwlboundary;

import java.util.Set;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.function.IntFunction;
import java.util.function.IntBinaryOperator;
import java.util.function.BiFunction;

/** Loader-independent admission of exact local terrain edges. Grades are
 * solid block Y coordinates, not air standing height. Native visible surface
 * is evidence only; it cannot authorize an authored cliff or flooding. */
public final class NativeEdgeAdmission {
    private NativeEdgeAdmission() {}

    public static final int NO_RETAINED_WET = Integer.MIN_VALUE;
    private static final Set<String> WET_SURFACE = Set.of(
        "water", "flowing_water", "lava", "flowing_lava", "kelp",
        "kelp_plant", "seagrass", "tall_seagrass", "ice", "frosted_ice");

    public record Column(int nativeSurface, int finalSurface,
                         boolean authoredDry, int retainedWetSurface) {}

    public static boolean surfaceWet(String state) {
        if (state == null || !state.startsWith("minecraft:"))
            throw new IllegalArgumentException("unqualified native surface state");
        int properties = state.indexOf('[');
        String base = state.substring("minecraft:".length(),
            properties < 0 ? state.length() : properties);
        return WET_SURFACE.contains(base) || state.contains("waterlogged=true");
    }

    public static Column nativeColumn(int nativeSurface, String surfaceState) {
        return new Column(nativeSurface, nativeSurface, false,
            surfaceWet(surfaceState) ? nativeSurface : NO_RETAINED_WET);
    }

    /** A native bluff can contain an exposed fluid pocket below its visible
     * top. A new cut opens the entire vertical boundary above its dry grade.
     * Scan a bounded stock column, retaining the highest actual vanilla wet
     * voxel even when the upper surface itself is dry. Frozen lakes at the
     * exterior surface are also conservatively treated as wet. */
    public static Column nativeColumn(int nativeSurface, int minY, IntFunction<String> stateAt) {
        if (minY < -64 || nativeSurface > 319 || nativeSurface < minY)
            throw new IllegalArgumentException("invalid native column bounds");
        var top = nativeColumn(nativeSurface, stateAt.apply(nativeSurface));
        if (top.retainedWetSurface() != NO_RETAINED_WET) return top;
        for (int y = nativeSurface - 1; y >= minY; y--) {
            String state = stateAt.apply(y);
            // Stable ice within a geological column is not a flowing pocket.
            // The stock native runtime already rejects foreign upper states.
            if ((state.startsWith("minecraft:") && surfaceWet(state)
                    && !state.startsWith("minecraft:ice") && !state.startsWith("minecraft:frosted_ice"))
                    || state.contains("waterlogged=true"))
                return new Column(nativeSurface, nativeSurface, false, y);
        }
        return top;
    }

    public static Column dryColumn(int nativeSurface, int grade) {
        return new Column(nativeSurface, grade, true, NO_RETAINED_WET);
    }

    /** Reflect the same no-op/submerged vs dry case selected by the exact
     * virtual terrain writer. A submerged fill may not masquerade as dry. */
    public static Column projectApron(int nativeGround, int target, Column retained) {
        int top = retained.nativeSurface();
        return target == nativeGround || top > nativeGround && target < top
            ? retained : dryColumn(top, target);
    }

    /** Optional dry-apron fill: raise a low authored target towards the
     * adjacent authored terrain before preparing blocks. This bounded upper
     * envelope is calculated solely from immutable raw targets, not from
     * already generated chunks. It cannot change fixed ground. The exact
     * edge verifier still rejects an unresolved step or any wet hazard.
     * Unknown, retained, or submerged candidates use NO_RETAINED_WET. */
    public static int raisedApronTarget(int x, int z, int raw, int upper,
                                       IntBinaryOperator authoredRaw,
                                       IntBinaryOperator fixedGrade) {
        int raised = raw, cap = upper;
        final int radius = 4;
        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                int distance = Math.abs(dx) + Math.abs(dz);
                if (distance == 0 || distance > radius) continue;
                int a = authoredRaw.applyAsInt(x + dx, z + dz);
                if (a != NO_RETAINED_WET)
                    raised = Math.max(raised, a - 2 * distance);
                int fixed = fixedGrade.applyAsInt(x + dx, z + dz);
                if (fixed != NO_RETAINED_WET)
                    cap = Math.min(cap, fixed + 2 * distance);
            }
        }
        // Do not lower the original reservation merely to satisfy the
        // optional repair. Admission will decline if its cap is insufficient.
        return Math.max(raw, Math.min(raised, cap));
    }

    /** Upper bound from an adjacent actually retained wet column, using the
     * same exact native-edge allowance as admission. No bound for dry native
     * terrain; this is a repair of optional coast fill, not a relaxed guard. */
    public static int retainedCoastCeiling(int nativeSurface, Column adjacent) {
        if (adjacent.retainedWetSurface() == NO_RETAINED_WET)
            return Integer.MAX_VALUE;
        return Math.toIntExact(adjacent.finalSurface() +
                Math.max(2L, delta(nativeSurface, adjacent.nativeSurface())));
    }

    /** Propagate the retained-coast upper constraint into optional dry
     * apron targets within the same bounded immutable four-column halo as
     * the existing rise correction. Unowned/fixed columns are never written. */
    public static int coastalApronCeiling(int x, int z, IntBinaryOperator directCap) {
        int ceiling = Integer.MAX_VALUE;
        for (int dz = -4; dz <= 4; dz++) {
            for (int dx = -4; dx <= 4; dx++) {
                int distance = Math.abs(dx) + Math.abs(dz);
                if (distance > 4) continue;
                int cap = directCap.applyAsInt(x + dx, z + dz);
                if (cap != Integer.MAX_VALUE)
                    ceiling = Math.min(ceiling, cap + 2 * distance);
            }
        }
        return ceiling;
    }

    /** Only lower optional fill, never deepen an authored cut, touch fixed
     * ownership or turn a reclaimed dry bank back into a submerged one.
     * If the bounds are incompatible, preserve the original target; the
     * strict final admission must reject any unresolved edge. */
    public static int coastalApronBase(int ground, int nativeSurface, int raw,
                                      int wetFloor, int ceiling) {
        int floor = Math.max(Math.min(ground, raw), wetFloor);
        if (nativeSurface > ground) floor = Math.max(floor, nativeSurface + 1);
        if (floor > ceiling || floor > raw) return raw;
        return Math.max(floor, Math.min(raw, ceiling));
    }

    /** A deep, dry local cavity under an already fixed grade cannot be
     * filled through the 64-block cut/fill gate. A separate shallow spanning
     * slab is permitted only with exact native clearance and a bounded
     * lateral support proof. The underlying native column is retained. */
    public static boolean elevatedDrySpan(int ground, int grade, boolean fixedOwned,
                                         boolean dry, boolean exactClearance) {
        return fixedOwned && dry && exactClearance && ground >= -64 && grade <= 319 &&
                (long) grade - ground > 64 && grade - 2 > ground;
    }

    /** Separate raised bridge deck over ordinary retained source water. A
     * three-block slab must fit entirely above the exact wet surface. */
    public static boolean elevatedWetSpan(int ground, int grade, int wetSurface,
                                         boolean eligibleFixed, boolean exactWaterAndClearance) {
        return eligibleFixed && exactWaterAndClearance && ground >= -64 && grade <= 319 &&
                (long) grade - ground > 64 && wetSurface > ground && grade - 2 > wetSurface;
    }

    public static void verifyElevatedSpanDistance(int distance, String column) {
        require(distance >= 0 && distance <= 4, "elevated dry span lacks bounded lateral anchor", column);
    }

    /** A final optional fill may be capped by the immutable provisional
     * authored-grade envelope within two columns. No fixed grade or native
     * column is written by this function. The final edge verifier remains
     * authoritative if the local constraints cannot be satisfied. */
    public static int optionalFillCeiling(int x, int z, int proposed, IntBinaryOperator provisional) {
        int ceiling = proposed;
        for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
            int distance = Math.abs(dx) + Math.abs(dz);
            if (distance == 0 || distance > 2) continue;
            int adjacent = provisional.applyAsInt(x + dx, z + dz);
            if (adjacent != NO_RETAINED_WET)
                ceiling = Math.min(ceiling, adjacent + 2 * distance);
        }
        return ceiling;
    }

    /** Preserve the existing strict one-sided native dry edge allowance when
     * fitting an optional raise. Native and fixed columns are never changed. */
    public static int retainedDryFillCeiling(int nativeSurface, Column adjacent) {
        if (adjacent.authoredDry() || adjacent.retainedWetSurface() != NO_RETAINED_WET)
            return Integer.MAX_VALUE;
        return Math.toIntExact(adjacent.finalSurface() + Math.max(2L, delta(nativeSurface, adjacent.nativeSurface())));
    }

    /** An immutable interval for an authored candidate. Fixed candidates
     * terminate traversal because their grade is already exact. Null means
     * a retained/non-authored column and is not traversed. */
    public record FitBounds(int lower, int upper, boolean fixed, int preferred) {
        public FitBounds(int lower,int upper,boolean fixed){this(lower,upper,fixed,lower+(upper-lower)/2);}
    }
    /** The coarse blend is a preference, not a physical safety bound. For
     * an already-reserved authored optional column keep the native edit
     * direction, existing displacement cap and every independent proof. */
    public static FitBounds optionalPhysicalBounds(int ground,int top,int preferred) {
        if(ground< -64||top<ground||top>319||preferred==ground||Math.abs((long)preferred-ground)>64)
            throw new IllegalArgumentException("invalid reserved optional grade");
        int lower=preferred<ground?Math.max(-64,ground-64):ground;
        int upper=preferred<ground?ground:Math.min(319,ground+64);
        if(top>ground)lower=Math.max(lower,top+1);
        return new FitBounds(lower,upper,false,preferred);
    }
    /** Dry optional columns were already allowed exact cuts and fills within
     * 64 blocks. Keep direction soft, but a cut cannot overwrite any actual
     * retained native fluid/mark at or below the original ground. A target
     * equal to native ground is a no-op. Wet reclamation stays directional. */
    public static FitBounds optionalDryPhysicalBounds(int ground,int top,int preferred,int highestProtected) {
        var original=optionalPhysicalBounds(ground,top,preferred);
        if(top>ground)return original;
        int protectedFloor=highestProtected==NO_RETAINED_WET?-64:Math.min(ground,highestProtected+1);
        return new FitBounds(Math.max(Math.max(-64,ground-64),protectedFloor),
            Math.min(319,ground+64),false,preferred);
    }
    /** Preserve an actual natural steep edge in the genuinely optional
     * outer apron. The caller separately denies fixed/structural occupancy;
     * the unchanged retained-facing verifier still admits every final edge. */
    public static boolean retainNaturalOuterApron(int distance,int width,Column nativeDry,Iterable<Column> nativeNeighbors) {
        if(width<16||width>64||distance<=width/2||distance>width||nativeDry.authoredDry()||
                nativeDry.retainedWetSurface()>=nativeDry.nativeSurface())return false;
        for(var neighbor:nativeNeighbors)if(!neighbor.authoredDry()&&
                delta(nativeDry.nativeSurface(),neighbor.nativeSurface())>2)return true;
        return false;
    }
    private record FitNode(int x, int z, int distance) {}

    /** Exact retained-neighbor interval from the unchanged strict edge rule.
     * Edits remain inside their old native-to-proposed displacement interval. */
    public static FitBounds constrainRetained(FitBounds b, int nativeSurface, Column adjacent) {
        if (adjacent.authoredDry()) throw new IllegalArgumentException("expected retained neighbor");
        int limit = Math.toIntExact(Math.max(2L, delta(nativeSurface, adjacent.nativeSurface())));
        return new FitBounds(Math.max(Math.max(b.lower(), adjacent.finalSurface()-limit), adjacent.retainedWetSurface()),
            Math.min(b.upper(), adjacent.finalSurface()+limit), b.fixed(),b.preferred());
    }

    /** Two-sided simultaneous interval fit on a bounded cardinal graph.
     * Every candidate contributes its immutable lower/upper constraints,
     * propagated by the unchanged two-block authored step. No provisional
     * fitted value feeds back into the graph. Choose the midpoint of the
     * common envelopes; both envelopes and their integer midpoint are
     * two-Lipschitz wherever all influencing constraints overlap. The actual
     * final edge verifier still refuses any unresolved horizon/conflict. */
    public record FitResult(int target, int lower, int upper, String lowerAt, String upperAt, boolean conflict) {}
    public static int fitOptional(int x, int z, int proposed, BiFunction<Integer,Integer,FitBounds> bounds) {
        return fitOptionalEvidence(x,z,proposed,bounds).target();
    }
    public static FitResult fitOptionalEvidence(int x, int z, int proposed, BiFunction<Integer,Integer,FitBounds> bounds) {
        return fitEvidence(x,z,proposed,bounds,false);
    }
    public static FitResult fitPreferredEvidence(int x, int z, int proposed, BiFunction<Integer,Integer,FitBounds> bounds) {
        return fitEvidence(x,z,proposed,bounds,true);
    }
    private static FitResult fitEvidence(int x, int z, int proposed, BiFunction<Integer,Integer,FitBounds> bounds, boolean soft) {
        final int radius=12;
        var first=bounds.apply(x,z);
        String lowerAt=x+","+z,upperAt=lowerAt;
        if(first==null || first.fixed())return new FitResult(proposed,proposed,proposed,lowerAt,upperAt,false);
        int lower=first.lower(),upper=first.upper(),preferredLow=first.preferred(),preferredHigh=first.preferred();
        if(lower>upper)return new FitResult(proposed,lower,upper,lowerAt,upperAt,true);
        var seen=new HashSet<Long>();var queue=new ArrayDeque<FitNode>();
        seen.add(((long)x<<32)|(z&0xffffffffL));queue.add(new FitNode(x,z,0));
        final int[][] dirs={{1,0},{-1,0},{0,1},{0,-1}};
        while(!queue.isEmpty()){
            var n=queue.removeFirst();
            var b=bounds.apply(n.x(),n.z());
            int lo=b.lower()-2*n.distance(),hi=b.upper()+2*n.distance();
            if(soft){
                preferredLow=Math.max(preferredLow,b.preferred()-2*n.distance());
                preferredHigh=Math.min(preferredHigh,b.preferred()+2*n.distance());
            }
            if(lo>lower){lower=lo;lowerAt=n.x()+","+n.z();}
            if(hi<upper){upper=hi;upperAt=n.x()+","+n.z();}
            if(lower>upper)return new FitResult(proposed,lower,upper,lowerAt,upperAt,true);
            if(n.distance()==radius||b.fixed())continue;
            for(var d:dirs){
                int nx=n.x()+d[0],nz=n.z()+d[1];
                long key=((long)nx<<32)|(nz&0xffffffffL);
                if(seen.add(key)&&bounds.apply(nx,nz)!=null)queue.addLast(new FitNode(nx,nz,n.distance()+1));
            }
        }
        // The two preferred envelopes are independently two-Lipschitz. Their
        // floor midpoint distributes the slope deviation symmetrically,
        // even if the preferred interval is inverted. Clamping to the hard
        // feasible envelopes preserves the physical constraints.
        int fitted=soft?Math.max(lower,Math.min(upper,Math.floorDiv(preferredLow+preferredHigh,2))):lower+(upper-lower)/2;
        return new FitResult(fitted,lower,upper,lowerAt,upperAt,false);
    }

    /** An optional reclaimed wet apron may be retained unchanged instead
     * of authoring an illegal cliff. Require an actual authored-cliff witness
     * and prove the exact retained column against every provisional neighbor.
     * The final edge verifier still runs on the final per-column projections. */
    public static boolean safeRetainedWetApron(Column proposed, Column retained, Iterable<Column> neighbors) {
        if (!proposed.authoredDry() || retained.authoredDry() ||
                retained.retainedWetSurface() == NO_RETAINED_WET ||
                proposed.finalSurface() <= retained.nativeSurface()) return false;
        boolean cliff = false;
        for (Column neighbor : neighbors) {
            if (neighbor.authoredDry() && delta(proposed.finalSurface(), neighbor.finalSurface()) > 2)
                cliff = true;
            try { verify(retained, neighbor, "optional retained wet apron"); }
            catch (IllegalArgumentException unsafe) { return false; }
        }
        return cliff;
    }

    /** Optional submerged apron soil must not be built over a hollow bed.
     * In this case the caller retains native terrain, not an invented anchor. */
    public static boolean optionalSubmergedBed(int ground, boolean bedSolid, boolean belowSolid) {
        return ground > -64 && bedSolid && belowSolid;
    }

    // The frozen planner permits one-block steps between fixed grades.
    // This check deliberately takes no native terrain argument.
    public static void verifyFixed(int a, int b, String edge) {
        require(delta(a, b) <= 1, "fixed authored grade discontinuity", edge);
    }

    // An exact apron may introduce a two-block grade step where it joins
    // untouched land. Never inherit an old cliff between two authored dry
    // columns. A retained wet surface higher than adjacent authored dry
    // ground would allow lateral flooding even if the old edge was steeper.
    public static void verify(Column a, Column b, String edge) {
        if (a.authoredDry() && b.retainedWetSurface() != NO_RETAINED_WET)
            require(a.finalSurface() >= b.retainedWetSurface(),
                    "authored dry terrain below retained native wet surface", edge);
        if (b.authoredDry() && a.retainedWetSurface() != NO_RETAINED_WET)
            require(b.finalSurface() >= a.retainedWetSurface(),
                    "authored dry terrain below retained native wet surface", edge);
        long limit = a.authoredDry() && b.authoredDry() ? 2
            : Math.max(2, delta(a.nativeSurface(), b.nativeSurface()));
        require(delta(a.finalSurface(), b.finalSurface()) <= limit,
                "coarse local boundary would add or preserve an authored cliff", edge);
    }

    private static long delta(int a, int b) {
        return Math.abs((long) a - b);
    }

    private static void require(boolean admitted, String reason, String edge) {
        if (!admitted) throw new IllegalArgumentException(reason + " at " + edge);
    }
}
