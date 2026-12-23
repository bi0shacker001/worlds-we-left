package com.oniimediaworks.wwlboundary;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import static com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.Pos;

/**
 * Whole-origin policy for fresh native donor replay. A known BE at one voxel is not
 * proof of a complete originating feature. Omission means do not instantiate a
 * certified, completely authorized new generator origin; NEVER delete an old world
 * block, clear an inventory, or copy player-origin NBT. This policy emits decisions,
 * not world writes. A native adapter must supply exact group/metadata evidence.
 */
public final class NativeOriginPolicy {
    private NativeOriginPolicy(){}
    public enum Source { CERTIFIED_PRISTINE_GENERATOR_GROUP, INFERRED_PRISTINE_RECORD, AUTHORITATIVE_OLD, UNKNOWN }
    public enum Ownership { FRESH_FEATURE_OWNED, FRESH_NATIVE_UNOWNED, COMMITTED_SAME_PLAN, OLD_FOREIGN, UNKNOWN }
    public enum MetadataIntent { NONE, PRESERVE_NATIVE, REPLACE_AUTHORED, UNKNOWN }
    public enum Action { PRESERVE_WHOLE, OMIT_WHOLE_FRESH_ORIGIN, PRESERVE_OLD_IN_PLACE, BLOCKED }
    public record Pin(long seed,String dimension,String registryDigest,String sourceManifestDigest,String worldPlanDigest){
        public Pin {
            if(!id(dimension)||!digest(registryDigest)||!digest(sourceManifestDigest)||!digest(worldPlanDigest))
                throw new IllegalArgumentException("invalid native origin identity");
        }
    }
    private static boolean digest(String s){return s!=null&&s.matches("[0-9a-f]{64}");}
    private static boolean id(String s){return s!=null&&s.matches("[a-z0-9_.-]+:[a-z0-9_./-]+");}
    private static boolean state(String s){return s!=null&&s.matches("[a-z0-9_.-]+:[a-z0-9_./-]+(\\[[a-z0-9_=,.-]+\\])?");}
    private static String sha(byte[] b){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private static final Comparator<Pos> POS=Comparator.comparingInt(Pos::x).thenComparingInt(Pos::z).thenComparingInt(Pos::y);
    /** Payload must have been normalized and validated by exact version/type adapter.
     * Unverified raw NBT may be retained as read-only evidence, but may not be emitted.
     * A digest alone is not permission to materialize its contents.
     */
    public record NativeMetadata(Pos pos,String registryId,byte[] payload,String payloadDigest,
                                 String adapterId,boolean typedReplayQualified){
        public NativeMetadata{
            Objects.requireNonNull(pos);
            if(!id(registryId)||payload==null||payload.length>1_048_576||!digest(payloadDigest)||!sha(payload).equals(payloadDigest)||
                adapterId==null||adapterId.isBlank())throw new IllegalArgumentException("invalid native metadata evidence");
            payload=payload.clone();
        }
        @Override public byte[] payload(){return payload.clone();}
    }
    /**
     * blocks = exhaustive complete originating mutation footprint (including all native
     * block states attributable to this origin); supports = separate read-only required
     * exact support/attachment conditions. expectedMetadataLocations obtained from source
     * block registry evidence, not merely from an optionally missing NBT list.
     * sideEffectsQualified means all other entity/tick/direct mutations explicitly
     * accounted for by the source certificate. Unknown cannot be silently omitted.
     */
    public record Origin(Pin pin,String identity,String registryId,Source source,boolean complete,
                         boolean sideEffectsQualified,Map<Pos,String> blocks,Map<Pos,String> supports,
                         Set<Pos> expectedMetadataLocations,List<NativeMetadata> metadata,
                         String sourceGroupCertificateDigest){
        public Origin{
            Objects.requireNonNull(pin);Objects.requireNonNull(source);
            if(identity==null||identity.isBlank()||!id(registryId)||!digest(sourceGroupCertificateDigest)||
                blocks.isEmpty()||blocks.size()>65536||supports.size()>65536||metadata.size()>4096)
                throw new IllegalArgumentException("invalid bounded native origin");
            blocks=Map.copyOf(blocks);supports=Map.copyOf(supports);
            expectedMetadataLocations=Set.copyOf(expectedMetadataLocations);metadata=List.copyOf(metadata);
            for(String b:blocks.values())if(!state(b))throw new IllegalArgumentException("unknown exact block state");
            for(String b:supports.values())if(!state(b))throw new IllegalArgumentException("unknown exact support state");
            Set<Pos> seen=new HashSet<>();
            for(NativeMetadata m:metadata)
                if(!blocks.containsKey(m.pos)||!seen.add(m.pos))throw new IllegalArgumentException("duplicate/outside metadata evidence");
            if(!seen.equals(expectedMetadataLocations))throw new IllegalArgumentException("incomplete source BE evidence");
        }
    }
    /** A final-state query against the immutable frozen plan, not the live mutable
     * world. For COMMITTED_SAME_PLAN require exact publication evidence for the
     * entire native state and (if present) metadata, never emit it again.
     */
    public record Cell(Ownership owner,String finalState,MetadataIntent metadataIntent,boolean samePlanExact){
        public Cell{
            Objects.requireNonNull(owner);Objects.requireNonNull(metadataIntent);
            if(owner!=Ownership.UNKNOWN&&!state(finalState))throw new IllegalArgumentException("missing final state");
            if(samePlanExact&&owner!=Ownership.COMMITTED_SAME_PLAN)throw new IllegalArgumentException("unexpected published proof");
        }
    }
    public interface Context {
        Pin pin();
        Cell finalCell(Pos p);
    }
    /** Explicit permission to *not instantiate* this exact certified entire origin in
     * approved fresh feature-owned cells only. Cannot authorize old or unowned writes.
     * May be generated automatically from pinned policy, but never by inferring from
     * one touched BE or a grade overlap. Full group geometry/identity is bound.
     */
    public record OmissionGrant(String worldPlanDigest,String originDigest,Set<Pos> authorizedOriginCells){
        public OmissionGrant{
            if(!digest(worldPlanDigest)||!digest(originDigest)||authorizedOriginCells.isEmpty())
                throw new IllegalArgumentException("missing exact omission grant");
            authorizedOriginCells=Set.copyOf(authorizedOriginCells);
        }
    }
    public record Decision(Action action,String reason,Map<Pos,String> freshNativeBlocks,
                           List<NativeMetadata> freshNativeMetadata,Set<Pos> nonInstantiation){
        public Decision{
            freshNativeBlocks=Map.copyOf(freshNativeBlocks);freshNativeMetadata=List.copyOf(freshNativeMetadata);
            nonInstantiation=Set.copyOf(nonInstantiation);
            if(action==Action.BLOCKED||action==Action.PRESERVE_OLD_IN_PLACE){
                if(!freshNativeBlocks.isEmpty()||!freshNativeMetadata.isEmpty()||!nonInstantiation.isEmpty())
                    throw new IllegalArgumentException("blocked/old decision may not emit writes");
            }
            if(action==Action.OMIT_WHOLE_FRESH_ORIGIN&&(!freshNativeBlocks.isEmpty()||!freshNativeMetadata.isEmpty()))
                throw new IllegalArgumentException("partial omit is not legal");
        }
    }
    private static Decision blocked(String reason){return new Decision(Action.BLOCKED,reason,Map.of(),List.of(),Set.of());}
    private static void str(DataOutputStream out,String s)throws IOException{
        byte[] b=s.getBytes(StandardCharsets.UTF_8);out.writeInt(b.length);out.write(b);
    }
    private static void pos(DataOutputStream out,Pos p)throws IOException{out.writeInt(p.x());out.writeInt(p.y());out.writeInt(p.z());}
    private static void stateMap(DataOutputStream out,Map<Pos,String> map)throws IOException{
        var sorted=map.keySet().stream().sorted(POS).toList();out.writeInt(sorted.size());
        for(Pos p:sorted){pos(out,p);str(out,map.get(p));}
    }
    public static String originDigest(Origin o){
        try{
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            DataOutputStream out=new DataOutputStream(new java.security.DigestOutputStream(OutputStream.nullOutputStream(),md));
            str(out,"wwl-native-origin/v1");out.writeLong(o.pin.seed);
            for(String s:List.of(o.pin.dimension,o.pin.registryDigest,o.pin.sourceManifestDigest,o.pin.worldPlanDigest,
                    o.identity,o.registryId,o.source.name(),o.sourceGroupCertificateDigest))str(out,s);
            out.writeBoolean(o.complete);out.writeBoolean(o.sideEffectsQualified);
            stateMap(out,o.blocks);stateMap(out,o.supports);
            var metadata=o.metadata.stream().sorted(Comparator.comparing(NativeMetadata::pos,POS)).toList();
            out.writeInt(metadata.size());
            for(NativeMetadata m:metadata){pos(out,m.pos);str(out,m.registryId);str(out,m.payloadDigest);str(out,m.adapterId);out.writeBoolean(m.typedReplayQualified);}
            out.flush();return HexFormat.of().formatHex(md.digest());
        }catch(IOException|NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    public static Decision decide(Origin origin,Context context,Optional<OmissionGrant> grant){
        Objects.requireNonNull(origin);Objects.requireNonNull(context);Objects.requireNonNull(grant);
        if(!origin.pin.equals(context.pin()))return blocked("source/plan provenance drift");
        var metadata=new HashMap<Pos,NativeMetadata>();
        for(NativeMetadata m:origin.metadata)metadata.put(m.pos,m);
        Map<Pos,Cell> state=new HashMap<>();
        for(Pos p:origin.blocks.keySet()){
            Cell c=context.finalCell(p);if(c==null||c.owner==Ownership.UNKNOWN)return blocked("unknown origin footprint ownership");
            if(c.metadataIntent==MetadataIntent.UNKNOWN)return blocked("unknown metadata intent");
            state.put(p,c);
        }
        if(origin.source==Source.AUTHORITATIVE_OLD){
            if(state.values().stream().allMatch(c->c.owner==Ownership.OLD_FOREIGN))
                return new Decision(Action.PRESERVE_OLD_IN_PLACE,"authoritative old origin, no copy or writes",Map.of(),List.of(),Set.of());
            return blocked("old/native record is not a fresh source");
        }
        if(origin.source!=Source.CERTIFIED_PRISTINE_GENERATOR_GROUP||!origin.complete||!origin.sideEffectsQualified)
            return blocked("whole generator origin or side effects not certified");
        boolean unchanged=true,allFreshOwned=true,foreign=false;
        for(var entry:origin.blocks.entrySet()){
            Pos p=entry.getKey();Cell c=state.get(p);boolean tile=metadata.containsKey(p);
            if(c.owner==Ownership.OLD_FOREIGN)foreign=true;
            if(c.owner!=Ownership.FRESH_FEATURE_OWNED)allFreshOwned=false;
            if(!entry.getValue().equals(c.finalState)||(tile&&c.metadataIntent!=MetadataIntent.PRESERVE_NATIVE)||
                (!tile&&c.metadataIntent!=MetadataIntent.NONE)||(c.owner==Ownership.COMMITTED_SAME_PLAN&&!c.samePlanExact))
                unchanged=false;
        }
        if(foreign)return blocked("fresh donor origin intersects immutable foreign old world");
        // Supports can remain outside the fresh footprint; read only exact final states.
        for(var support:origin.supports.entrySet()){
            Cell c=context.finalCell(support.getKey());
            if(c==null||c.owner==Ownership.UNKNOWN)return blocked("unknown origin support");
            if(!support.getValue().equals(c.finalState))unchanged=false;
        }
        if(!origin.pin.equals(context.pin()))return blocked("source/plan provenance changed during evaluation");
        if(unchanged){
            Map<Pos,String> blocks=new HashMap<>();List<NativeMetadata> tiles=new ArrayList<>();
            for(var e:origin.blocks.entrySet()){
                Pos p=e.getKey();Cell c=state.get(p);
                if(c.owner==Ownership.COMMITTED_SAME_PLAN)continue; // read-only exact prior evidence
                if(c.owner!=Ownership.FRESH_FEATURE_OWNED&&c.owner!=Ownership.FRESH_NATIVE_UNOWNED)
                    return blocked("unsupported preserve owner");
                NativeMetadata m=metadata.get(p);
                if(m!=null&&!m.typedReplayQualified)return blocked("native metadata adapter not qualified for replay");
                blocks.put(p,e.getValue());if(m!=null)tiles.add(m);
            }
            return new Decision(Action.PRESERVE_WHOLE,"complete native origin and support compatible; only fresh cells emitted",blocks,tiles,Set.of());
        }
        if(!allFreshOwned)return blocked("conflicting origin spans unowned or already-published cells; never clip it");
        OmissionGrant authorization=grant.orElse(null);
        if(authorization==null||!authorization.worldPlanDigest.equals(origin.pin.worldPlanDigest)||
            !authorization.originDigest.equals(originDigest(origin))||!authorization.authorizedOriginCells.equals(origin.blocks.keySet()))
            return blocked("complete explicit fresh non-instantiation authorization required");
        // No replay of any payload for omission. No world deletion semantics.
        return new Decision(Action.OMIT_WHOLE_FRESH_ORIGIN,"certified generator-origin deliberately not instantiated; all cells fresh-owned",Map.of(),List.of(),origin.blocks.keySet());
    }
    public record LocalSlice(Map<Pos,String> blocks,List<NativeMetadata> metadata,Set<Pos> nonInstantiation){
        public LocalSlice{blocks=Map.copyOf(blocks);metadata=List.copyOf(metadata);nonInstantiation=Set.copyOf(nonInstantiation);}
    }
    public static LocalSlice chunkSlice(Decision d,int cx,int cz){
        java.util.function.Predicate<Pos> in=p->Math.floorDiv(p.x(),16)==cx&&Math.floorDiv(p.z(),16)==cz;
        Map<Pos,String> blocks=new HashMap<>();d.freshNativeBlocks.forEach((p,b)->{if(in.test(p))blocks.put(p,b);});
        return new LocalSlice(blocks,d.freshNativeMetadata.stream().filter(m->in.test(m.pos)).toList(),
            d.nonInstantiation.stream().filter(in).collect(java.util.stream.Collectors.toSet()));
    }
}
