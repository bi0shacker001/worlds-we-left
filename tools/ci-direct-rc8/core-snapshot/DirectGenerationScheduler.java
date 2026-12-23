package com.oniimediaworks.wwlboundary;

import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import static com.oniimediaworks.wwlboundary.ChunkPublicationLedger.*;

/**
 * Generation-plan admission and publication coordinator. It integrates the real durable
 * ChunkPublicationLedger but does not implement loader-specific actual disk observation,
 * generator hooks or packet gating. Those are intentionally explicit interfaces.
 *
 * Planning/claiming a bounded dependency halo performs NO chunk generation. Native
 * callbacks may emit only a fresh reserved chunk, in ordered terrain/features then typed
 * metadata stages. All writes are chunk local. Full exact semantic verification and
 * durable commit must occur while the native adapter has exclusive publication authority.
 */
public final class DirectGenerationScheduler {
    public interface WorldPlan {
        /** Includes target and all managed chunks potentially written by the native
         * generation dependency schedule, or refuses if complete bounded planning fails.
         * Returns immutable expected digests; no chunk access or generation. */
        Collection<Slice> potentialWrites(Key requested);
    }
    public interface ExistingProbe {
        /** Actual absence must be authoritative: unloaded != absent. No generation,
         * no loading old chunks, no synthetic digest. Caller must hold native generation
         * ownership or exact equivalent to prevent disk-observation/claim races. */
        Observation observe(Key key)throws IOException;
    }
    @FunctionalInterface public interface StageWriter{void write(Slice slice)throws Exception;}
    private enum Phase{RESERVED,TERRAIN_WRITING,TERRAIN_READY,METADATA_WRITING,METADATA_READY,COMMITTED,FAILED}
    private static final class Lease {
        final ChunkPublicationLedger.Record record;
        final AtomicReference<Phase> phase=new AtomicReference<>(Phase.RESERVED);
        Lease(ChunkPublicationLedger.Record r){record=r;}
    }
    public record Admission(Set<Key> reserved,Set<Key> alreadyPublished){
        public Admission{reserved=Set.copyOf(reserved);alreadyPublished=Set.copyOf(alreadyPublished);}
    }
    private final ChunkPublicationLedger ledger;
    private final WorldPlan planner;
    private final ExistingProbe existing;
    private final int maxHaloChunks;
    private final Map<Key,Lease> leases=new ConcurrentHashMap<>();
    public DirectGenerationScheduler(ChunkPublicationLedger ledger,WorldPlan planner,ExistingProbe existing,int maxHaloChunks){
        this.ledger=Objects.requireNonNull(ledger);this.planner=Objects.requireNonNull(planner);this.existing=Objects.requireNonNull(existing);
        if(maxHaloChunks<1||maxHaloChunks>1024)throw new IllegalArgumentException("invalid bounded dependency size");
        this.maxHaloChunks=maxHaloChunks;
    }
    /** Preplan and reserve only. Existing foreign/unknown/partial or unresolved prior
     * reservation blocks the requested generation. A partial batch of durable reservations
     * is not automatically erased after failure; they remain exclusively owned in this
     * process or fail-closed for explicit crash reconciliation. Nothing is written here.
     */
    public synchronized Admission prepare(Key requested)throws IOException{
        Collection<Slice> potential=Objects.requireNonNull(planner.potentialWrites(requested));
        if(potential.isEmpty()||potential.size()>maxHaloChunks)throw new IOException("unbounded/incomplete generation dependency plan");
        Map<Key,Slice> slices=new TreeMap<>(Comparator.comparingInt(Key::x).thenComparingInt(Key::z));
        for(Slice s:potential)if(slices.put(s.key(),s)!=null)throw new IOException("duplicate chunk plan");
        if(!slices.containsKey(requested))throw new IOException("missing requested plan");
        Map<Key,Observation> observations=new HashMap<>();
        // Entire preflight before reserving any new chunk. A live native owner must
        // keep the observed eligibility stable through actual claim and callback.
        Set<Key> published=new HashSet<>(),reserved=new HashSet<>();
        for(Slice s:slices.values()){
            Lease own=leases.get(s.key());
            if(own!=null){
                if(!own.record.slice().equals(s)||own.phase.get()==Phase.FAILED)throw new IOException("conflicting/failed local generation lease");
                if(own.phase.get()==Phase.COMMITTED){
                    if(existing.observe(s.key()).status()!=ActualStatus.FULL)throw new IOException("committed chunk missing or partial");
                    published.add(s.key());
                }else reserved.add(s.key());
                continue;
            }
            Observation observed=existing.observe(s.key());observations.put(s.key(),observed);
            Optional<ChunkPublicationLedger.Record> prior=ledger.lookup(s.key());
            if(prior.isPresent()){
                ChunkPublicationLedger.Record r=prior.get();
                if(!r.slice().equals(s)||r.state()!=State.COMMITTED||observed.status()!=ActualStatus.FULL)
                    throw new IOException("prior chunk publication conflict/unresolved");
                published.add(s.key());
            }else if(observed.status()!=ActualStatus.CERTIFIED_ABSENT)
                throw new IOException("foreign or unqualified chunk; refuse generation");
        }
        for(Slice s:slices.values()){
            if(published.contains(s.key())||reserved.contains(s.key()))continue;
            var a=ledger.begin(s,observations.get(s.key()));
            if(a.decision()!=Decision.WRITE_RESERVED)throw new IOException("lost exclusive write admission");
            leases.put(s.key(),new Lease(a.record()));reserved.add(s.key());
        }
        return new Admission(reserved,published);
    }
    private Lease lease(Key k)throws IOException{
        Lease l=leases.get(k);if(l==null)throw new IOException("no exclusive fresh chunk lease");
        return l;
    }
    private void stage(Key k,Phase before,Phase writing,Phase after,StageWriter writer)throws Exception{
        Lease l=lease(k);
        if(!l.phase.compareAndSet(before,writing))throw new IOException("invalid or repeated stage");
        try{writer.write(l.record.slice());l.phase.set(after);}
        catch(Exception|Error problem){l.phase.set(Phase.FAILED);throw problem;}
    }
    public void writeTerrainAndFeatures(Key k,StageWriter writer)throws Exception{
        stage(k,Phase.RESERVED,Phase.TERRAIN_WRITING,Phase.TERRAIN_READY,writer);
    }
    public void writeTypedMetadata(Key k,StageWriter metadata)throws Exception{
        stage(k,Phase.TERRAIN_READY,Phase.METADATA_WRITING,Phase.METADATA_READY,metadata);
    }
    /** Caller supplies actual complete stable FULL snapshot while holding native publication
     * gate. Commit before packet/access release. The scheduler does not itself send packets. */
    public synchronized ChunkPublicationLedger.Record verifyBeforePublish(Key k,ChunkSemanticDigest.Snapshot snapshot)throws IOException{
        Lease l=lease(k);
        if(l.phase.get()!=Phase.METADATA_READY)throw new IOException("output not complete; publication blocked");
        if(snapshot.chunkX()!=k.x()||snapshot.chunkZ()!=k.z())throw new IOException("wrong snapshot coordinate");
        try{
            String actual=ChunkSemanticDigest.hash(snapshot);
            var r=ledger.commit(l.record,Observation.full(actual));l.phase.set(Phase.COMMITTED);return r;
        }catch(IOException|RuntimeException problem){l.phase.set(Phase.FAILED);throw problem;}
    }
    /** True only for an already committed exact plan and actual FULL existing chunk.
     * Never authorizes any write, including player-edited previously published chunks. */
    public boolean mayReadPublished(Slice expected)throws IOException{
        var previous=ledger.lookup(expected.key());
        return previous.isPresent()&&previous.get().state()==State.COMMITTED&&previous.get().slice().equals(expected)&&
            existing.observe(expected.key()).status()==ActualStatus.FULL;
    }
}
