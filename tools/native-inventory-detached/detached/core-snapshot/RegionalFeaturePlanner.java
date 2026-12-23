package com.oniimediaworks.wwlboundary;

import java.util.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Loader-neutral bounded halo conflict resolution. This is a pure planner, never a world writer.
 * Candidate geometry must already have been evaluated against immutable final terrain and
 * qualified registry rules. All origins in a 3R halo must be enumerated, and all their
 * footprint context in a 4R halo must be resolved. Unknown context throws, not defaults.
 *
 * A locally dominated candidate is rejected even if its dominator loses elsewhere.
 * This conservative local rule avoids arbitrarily long greedy conflict chains and makes
 * each slice independent of request order. Adjacent requests use the same pinned inputs.
 */
public final class RegionalFeaturePlanner {
    public record Pos(int x,int y,int z) {}
    public record Rect(int minX,int minZ,int maxX,int maxZ) {
        public Rect {
            if(minX>maxX || minZ>maxZ) throw new IllegalArgumentException("invalid bounds");
        }
        boolean contains(Pos p){return p.x>=minX&&p.x<=maxX&&p.z>=minZ&&p.z<=maxZ;}
        Rect expand(int n){return new Rect(Math.subtractExact(minX,n),Math.subtractExact(minZ,n),
                Math.addExact(maxX,n),Math.addExact(maxZ,n));}
    }
    public record Pin(long worldSeed,String engineVersion,String terrainDigest,String registryDigest,String rulesDigest) {
        public Pin { Objects.requireNonNull(engineVersion); for(String d:List.of(terrainDigest,registryDigest,rulesDigest))
            if(!d.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("missing exact input digest"); }
    }
    public record Candidate(String key,Pos origin,Map<Pos,String> footprint) {
        public Candidate{
            if(key==null||key.isBlank()||origin==null||footprint.isEmpty())throw new IllegalArgumentException("feature identity/geometry required");
            footprint=Map.copyOf(footprint);
            for(String s:footprint.values())if(!s.matches("[a-z0-9_.-]+:[a-z0-9_./-]+(\\[[a-z0-9_=,.-]+\\])?"))
                throw new IllegalArgumentException("noncanonical registry block state: "+s);
        }
    }
    /** AVAILABLE is explicit virgin generation ownership and compatible with the finished terrain.
     * OLD, RESERVED, and UNSAFE reject this feature. UNKNOWN makes the plan incomplete.
     * Admission must be frozen across a feature's entire footprint before publishing any slice. */
    public enum Ownership { AVAILABLE, OLD, RESERVED, UNSAFE, UNKNOWN }
    public enum Emission { UNPUBLISHED, SAME_PLAN_COMMITTED, INCONSISTENT }
    public interface Context {
        Pin pin();
        boolean complete(Rect area);
        /** Immutable admission context, frozen before any publication. Never infer eligibility
         * from actual output after another slice generated. */
        Ownership ownership(Pos pos,String expectedNewState);
        /** Authoritative same-plan published-state ledger, not mutable live block state.
         * A chunk already published never reports UNPUBLISHED. */
        Emission emission(Pos pos,String expectedNewState);
        /** All canonical origins in bounds, independent of request order. */
        Collection<Candidate> enumerate(Rect origins);
    }
    public record Slice(Pin pin,Rect target,Map<Pos,String> writes,Set<String> acceptedIds,Set<String> rejectedIds) {
        public Slice{writes=Map.copyOf(writes);acceptedIds=Set.copyOf(acceptedIds);rejectedIds=Set.copyOf(rejectedIds);}
    }
    private static long rank(Pin pin,String key) {
        try {
            MessageDigest m=MessageDigest.getInstance("SHA-256");
            m.update(ByteBuffer.allocate(8).putLong(pin.worldSeed).array());
            // Terrain evidence digests may describe distinct complete regional windows. Ranking
            // must agree in overlapping windows: stable world/config/registry identity only.
            for(String s:List.of(pin.engineVersion,pin.registryDigest,pin.rulesDigest,key)){
                byte[] b=s.getBytes(StandardCharsets.UTF_8);
                m.update(ByteBuffer.allocate(4).putInt(b.length).array());m.update(b);
            }
            return ByteBuffer.wrap(m.digest()).getLong();
        } catch(Exception e){throw new IllegalStateException(e);}
    }
    public static Slice plan(Context context,Rect target,int radius,int maxCandidates,int maxCells){
        if(radius<1||radius>128||maxCandidates<1||maxCells<1)throw new IllegalArgumentException("bounded planner settings");
        Pin pin=Objects.requireNonNull(context.pin());
        Rect origins=target.expand(3*radius), evidence=target.expand(4*radius);
        if(!context.complete(evidence))throw new IllegalArgumentException("incomplete planned terrain/ownership halo");
        ArrayList<Candidate> eligible=new ArrayList<>();
        HashSet<String> seen=new HashSet<>(), rejected=new HashSet<>();
        Map<String,Long> ranks=new HashMap<>();
        long cellCount=0;
        for(Candidate c:context.enumerate(origins)){
            if(!origins.contains(c.origin)||!seen.add(c.key)||seen.size()>maxCandidates)
                throw new IllegalArgumentException("invalid/duplicate/excess feature candidate");
            boolean allowed=true, touches=false;
            for(var e:c.footprint.entrySet()){
                Pos p=e.getKey();
                if(Math.abs((long)p.x-c.origin.x)>radius||Math.abs((long)p.z-c.origin.z)>radius||!evidence.contains(p)||++cellCount>maxCells)
                    throw new IllegalArgumentException("feature exceeds pinned footprint bound");
                touches|=target.contains(p);
                Ownership o=Objects.requireNonNull(context.ownership(p,e.getValue()));
                if(o==Ownership.UNKNOWN)throw new IllegalArgumentException("unknown feature footprint ownership");
                if(o!=Ownership.AVAILABLE)allowed=false;
            }
            if(allowed){eligible.add(c);ranks.put(c.key,rank(pin,c.key));}else if(touches)rejected.add(c.key);
        }
        // Every contender overlapping a candidate touching target is within origins. No global
        // greedy cascade; choose local maxima using a stable total ordering for each cell.
        Comparator<Candidate> priority=(a,b)->{
            int c=Long.compareUnsigned(ranks.get(a.key),ranks.get(b.key));return c==0?a.key.compareTo(b.key):c;
        };
        Map<Pos,Candidate> best=new HashMap<>();
        for(Candidate c:eligible)for(Pos p:c.footprint.keySet())
            best.merge(p,c,(a,b)->priority.compare(a,b)>=0?a:b);
        Map<Pos,String> out=new HashMap<>();Set<String> accepted=new HashSet<>();
        for(Candidate c:eligible)if(c.footprint.keySet().stream().anyMatch(target::contains)){
            boolean wins=c.footprint.keySet().stream().allMatch(p->best.get(p)==c);
            if(!wins){rejected.add(c.key);continue;}
            accepted.add(c.key);
            c.footprint.forEach((p,s)->{
                Emission state=Objects.requireNonNull(context.emission(p,s));
                if(state==Emission.INCONSISTENT)throw new IllegalArgumentException("prior slice publication mismatch");
                if(target.contains(p)&&state==Emission.UNPUBLISHED&&out.put(p,s)!=null)throw new IllegalStateException("overlap");
            });
        }
        if(!pin.equals(context.pin()))throw new IllegalArgumentException("world input changed during planning");
        return new Slice(pin,target,out,accepted,rejected);
    }
}
