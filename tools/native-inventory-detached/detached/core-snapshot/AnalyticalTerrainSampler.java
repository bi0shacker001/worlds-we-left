package com.oniimediaworks.wwlboundary;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import static com.oniimediaworks.wwlboundary.RegionalFeaturePlanner.*;

/** Loader-independent contract for read-only terrain planning, never chunk loading.
 * Exact vanilla native noise sampling by itself is not final terrain evidence: carvers,
 * surface rules, fluids, structures and authored grading must be resolved first.
 * Frozen donor/authoritative old inputs are allowed only with explicit provenance.
 */
public final class AnalyticalTerrainSampler {
    private AnalyticalTerrainSampler() {}
    public enum Evidence { ANALYTICAL_NATIVE, FROZEN_DONOR, AUTHORITATIVE_EXISTING, AUTHORED_FINAL }
    public enum Stage { NOISE_ONLY, SURFACE_AND_CARVERS, FINAL_TERRAIN }
    public record Identity(long seed,String dimension,String engine,String samplerVersion,
                           String settingsDigest,String registryDigest,String boundaryRevisionDigest) {
        public Identity{
            Objects.requireNonNull(dimension);Objects.requireNonNull(engine);Objects.requireNonNull(samplerVersion);
            if(!dimension.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||engine.isBlank()||samplerVersion.isBlank())
                throw new IllegalArgumentException("sampler identity");
            for(String d:List.of(settingsDigest,registryDigest,boundaryRevisionDigest))
                if(!d.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("missing pinned identity digest");
        }
    }
    public record Run(int minY,int maxY,String state){
        public Run{
            if(minY>maxY||state==null||!state.matches("[a-z0-9_.-]+:[a-z0-9_./-]+(\\[[a-z0-9_=,.-]+\\])?"))
                throw new IllegalArgumentException("invalid block-state run");
        }
    }
    /** Quarts use floorDiv(y,4), including negative heights. Exact surface ground is
     * the nominated load-bearing ground block, not automatically top fluid or vegetation.
     */
    public record Column(int x,int z,int minY,int maxY,int groundY,
                         Evidence evidence,Stage stage,String provenanceDigest,List<Run> runs,
                         Map<Integer,String> biomeQuarts,int densityPermille){
        public Column{
            Objects.requireNonNull(evidence);Objects.requireNonNull(stage);
            if(!provenanceDigest.matches("[0-9a-f]{64}")||minY>maxY||maxY-minY>2048||
                groundY<minY||groundY>maxY||densityPermille<0||densityPermille>1000)
                throw new IllegalArgumentException("invalid exact terrain column");
            runs=List.copyOf(runs);biomeQuarts=Map.copyOf(biomeQuarts);
            long next=minY;
            for(Run r:runs){if(r.minY!=next||r.maxY>maxY)throw new IllegalArgumentException("column gap/overlap");next=(long)r.maxY+1;}
            if(next!=(long)maxY+1)throw new IllegalArgumentException("incomplete exact vertical profile");
            int lo=Math.floorDiv(minY,4),hi=Math.floorDiv(maxY,4);
            if(biomeQuarts.size()!=hi-lo+1)throw new IllegalArgumentException("incomplete biome quarts");
            for(int q=lo;q<=hi;q++){
                String b=biomeQuarts.get(q);if(b==null||!b.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
                    throw new IllegalArgumentException("unqualified biome quart");
            }
        }
        public String state(int y){
            if(y<minY||y>maxY)throw new IllegalArgumentException("out-of-column read");
            int lo=0,hi=runs.size()-1;
            while(lo<=hi){int m=(lo+hi)>>>1;Run r=runs.get(m);
                if(y<r.minY)hi=m-1;else if(y>r.maxY)lo=m+1;else return r.state;}
            throw new IllegalStateException("missing validated state");
        }
        public String biome(int y){if(y<minY||y>maxY)throw new IllegalArgumentException("out-of-column biome");return biomeQuarts.get(Math.floorDiv(y,4));}
    }
    /** Implementations may use an actual seed-based noise sampler, immutable native donor,
     * or already-approved authoritative context; they must not load or generate real chunks.
     * Return empty when context is unavailable, never substitute another seed/biome/default.
     * Identity must stay fixed throughout window sampling.
     */
    public interface Source{
        Identity identity();
        Optional<Column> sample(int x,int z);
    }
    public static final class Window implements SeededVanillaFeatureCandidates.Terrain{
        private final Identity identity;
        private final Rect bounds;
        private final Map<Long,Column> columns;
        private final int minY,maxY;
        private final Pin pin;
        private Window(Identity i,Rect bounds,Map<Long,Column> c,int minY,int maxY,String digest){
            this.identity=i;this.bounds=bounds;this.columns=Map.copyOf(c);this.minY=minY;this.maxY=maxY;
            this.pin=new Pin(i.seed,i.engine,digest,i.registryDigest,i.settingsDigest);
        }
        public Identity identity(){return identity;}
        public Rect bounds(){return bounds;}
        public Pin pin(){return pin;}
        public boolean complete(Rect area){
            return area.minX()>=bounds.minX()&&area.maxX()<=bounds.maxX()&&area.minZ()>=bounds.minZ()&&area.maxZ()<=bounds.maxZ();
        }
        public Column column(int x,int z){
            Column c=columns.get(key(x,z));if(c==null)throw new IllegalArgumentException("out-of-evidence terrain sample");return c;
        }
        public SeededVanillaFeatureCandidates.Surface surface(int x,int z){
            Column c=column(x,z);
            return new SeededVanillaFeatureCandidates.Surface(c.groundY,c.biome(c.groundY),c.state(c.groundY),c.densityPermille);
        }
        public String state(Pos p){return column(p.x(),p.z()).state(p.y());}
        public int minY(){return minY;}public int maxY(){return maxY;}
    }
    private static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
    private static void str(DataOutputStream out,String s)throws IOException{
        byte[] b=s.getBytes(StandardCharsets.UTF_8);out.writeInt(b.length);out.write(b);
    }
    /** Freeze a complete final terrain evidence window with canonical SHA-256 and bounded
     * memory. Partial/noise-only samples fail closed. Shared biome quart consistency is
     * checked across all included columns, not inferred from arrival order.
     */
    public static Window freeze(Source source,Rect bounds,int maxColumns){
        Identity identity=Objects.requireNonNull(source.identity());
        long w=(long)bounds.maxX()-bounds.minX()+1,h=(long)bounds.maxZ()-bounds.minZ()+1;
        if(maxColumns<1||maxColumns>65536||w>maxColumns||h>maxColumns||w*h>maxColumns)
            throw new IllegalArgumentException("terrain evidence exceeds bound");
        try{
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            DataOutputStream out=new DataOutputStream(new java.security.DigestOutputStream(OutputStream.nullOutputStream(),digest));
            out.writeLong(identity.seed);
            for(String s:List.of(identity.dimension,identity.engine,identity.samplerVersion,identity.settingsDigest,identity.registryDigest,identity.boundaryRevisionDigest))str(out,s);
            out.writeInt(bounds.minX());out.writeInt(bounds.minZ());out.writeInt(bounds.maxX());out.writeInt(bounds.maxZ());
            Map<Long,Column> c=new HashMap<>();
            Map<Long,Map<Integer,String>> biomeCells=new HashMap<>();
            Integer min=null,max=null;
            for(long zz=bounds.minZ();zz<=bounds.maxZ();zz++)for(long xx=bounds.minX();xx<=bounds.maxX();xx++){
                int x=(int)xx,z=(int)zz;
                Column col=source.sample(x,z).orElseThrow(()->new IllegalArgumentException("unavailable authoritative terrain evidence "+x+","+z));
                if(col.x!=x||col.z!=z||col.stage!=Stage.FINAL_TERRAIN)
                    throw new IllegalArgumentException("wrong coordinate or incomplete terrain stage");
                if(min==null){min=col.minY;max=col.maxY;}
                if(min!=col.minY||max!=col.maxY)throw new IllegalArgumentException("mixed height limits");
                long quart=key(Math.floorDiv(x,4),Math.floorDiv(z,4));
                Map<Integer,String> old=biomeCells.putIfAbsent(quart,col.biomeQuarts);
                if(old!=null&&!old.equals(col.biomeQuarts))throw new IllegalArgumentException("contradictory shared biome quart");
                c.put(key(x,z),col);
                out.writeInt(x);out.writeInt(z);out.writeInt(col.minY);out.writeInt(col.maxY);out.writeInt(col.groundY);
                str(out,col.evidence.name());str(out,col.stage.name());str(out,col.provenanceDigest);out.writeInt(col.densityPermille);
                out.writeInt(col.runs.size());for(Run r:col.runs){out.writeInt(r.minY);out.writeInt(r.maxY);str(out,r.state);}
                out.writeInt(col.biomeQuarts.size());for(var e:new TreeMap<>(col.biomeQuarts).entrySet()){out.writeInt(e.getKey());str(out,e.getValue());}
            }
            out.flush();
            if(!identity.equals(source.identity()))throw new IllegalArgumentException("terrain source identity drifted");
            return new Window(identity,bounds,c,min,max,HexFormat.of().formatHex(digest.digest()));
        }catch(IOException|java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
}
