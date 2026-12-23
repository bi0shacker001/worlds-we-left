package com.oniimediaworks.wwlboundary;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import static java.nio.file.StandardOpenOption.*;
import static java.nio.file.StandardCopyOption.*;

/** Durable fail-closed per-chunk publication journal. No Minecraft world reads/writes.
 * Caller must verify actual absence/full digest without loading/generating old chunks.
 * A slice may be physically generated only by the unique PREPARED claim owner, and
 * only exposed to players after exact final semantic state verification and COMMITTED
 * durability. This is NOT a Minecraft atomic region-file transaction; interruption
 * leaves unresolved PREPARED evidence requiring explicit reconciliation, not rewrite.
 */
public final class ChunkPublicationLedger {
    public record Key(int x,int z){}
    /** Shared canonical plan identity and local exact evidence/output identity. */
    public record Slice(Key key,String worldPlanDigest,String evidenceDigest,String sliceDigest,String expectedFullDigest){
        public Slice{
            Objects.requireNonNull(key);
            for(String d:List.of(worldPlanDigest,evidenceDigest,sliceDigest,expectedFullDigest))
                if(!valid(d))throw new IllegalArgumentException("missing exact publication digest");
        }
    }
    public enum ActualStatus{CERTIFIED_ABSENT,FULL,PARTIAL,UNKNOWN}
    public record Observation(ActualStatus status,String fullDigest){
        public Observation{
            Objects.requireNonNull(status);
            if(status==ActualStatus.FULL?!valid(fullDigest):fullDigest!=null)
                throw new IllegalArgumentException("inconsistent actual observation");
        }
        public static Observation absent(){return new Observation(ActualStatus.CERTIFIED_ABSENT,null);}
        public static Observation full(String digest){return new Observation(ActualStatus.FULL,digest);}
    }
    public enum State{PREPARED,COMMITTED}
    public record Record(Slice slice,State state,UUID owner){}
    public enum Decision{WRITE_RESERVED,ALREADY_COMMITTED,FOREIGN_OR_UNKNOWN,UNRESOLVED_PREPARED}
    public record Admission(Decision decision,Record record){}
    private static final int MAGIC=0x57574c4a,VERSION=1;
    private static final java.util.concurrent.ConcurrentMap<Path,Object> LOCAL_LOCKS=new java.util.concurrent.ConcurrentHashMap<>();
    private final Path dir;
    private final String worldPlan;
    public ChunkPublicationLedger(Path dir,String worldPlanDigest)throws IOException{
        if(!valid(worldPlanDigest))throw new IllegalArgumentException("world plan digest");
        this.dir=dir.toAbsolutePath().normalize();this.worldPlan=worldPlanDigest;
        Files.createDirectories(this.dir);
        // The ledger path is dedicated to exactly one world plan revision, not a shared global
        // authority. Prevent accidental reuse with a conflicting plan even on an empty chunk.
        withLock(()->{
            Path id=this.dir.resolve("identity");
            byte[] wanted=(worldPlan+"\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            if(Files.exists(id)){
                if(!Arrays.equals(Files.readAllBytes(id),wanted))throw new IOException("ledger plan identity conflict");
            }else durableReplace(id,wanted,false);
            return null;
        });
    }
    private static boolean valid(String d){return d!=null&&d.matches("[0-9a-f]{64}");}
    private Path file(Key k){return dir.resolve("c."+k.x+"."+k.z+".wwlj");}
    private interface Io<T>{T call()throws IOException;}
    private <T>T withLock(Io<T> f)throws IOException{
        // Local monitor prevents OverlappingFileLockException for concurrent worker claims;
        // OS lock guards the same transaction across multiple processes.
        synchronized(LOCAL_LOCKS.computeIfAbsent(dir,k->new Object())){
            try(FileChannel channel=FileChannel.open(dir.resolve("journal.lock"),CREATE,WRITE);
                var lock=channel.lock()){return f.call();}
        }
    }
    private void durableReplace(Path target,byte[] bytes,boolean replace)throws IOException{
        Path temp=Files.createTempFile(dir,"pending-",".wwlj");
        boolean moved=false;
        try{
            try(FileChannel f=FileChannel.open(temp,WRITE,TRUNCATE_EXISTING)){
                ByteBuffer data=ByteBuffer.wrap(bytes);while(data.hasRemaining())f.write(data);f.force(true);
            }
            if(!replace&&Files.exists(target))throw new IOException("publication record unexpectedly exists");
            if(replace)Files.move(temp,target,ATOMIC_MOVE,REPLACE_EXISTING);
            else Files.move(temp,target,ATOMIC_MOVE);
            moved=true;
            try(FileChannel folder=FileChannel.open(dir,READ)){folder.force(true);}
        }finally{if(!moved)Files.deleteIfExists(temp);}
    }
    private static byte[] bytes(Record r)throws IOException{
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        try(DataOutputStream o=new DataOutputStream(b)){
            o.writeInt(MAGIC);o.writeInt(VERSION);o.writeInt(r.slice.key.x);o.writeInt(r.slice.key.z);
            o.writeUTF(r.slice.worldPlanDigest);o.writeUTF(r.slice.evidenceDigest);o.writeUTF(r.slice.sliceDigest);o.writeUTF(r.slice.expectedFullDigest);
            o.writeUTF(r.state.name());o.writeLong(r.owner.getMostSignificantBits());o.writeLong(r.owner.getLeastSignificantBits());
        }
        byte[] payload=b.toByteArray();
        b.write(checksum(payload));
        return b.toByteArray();
    }
    private static byte[] checksum(byte[] payload){
        try{return java.security.MessageDigest.getInstance("SHA-256").digest(payload);}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private Optional<Record> read(Key key)throws IOException{
        Path p=file(key);if(!Files.exists(p))return Optional.empty();
        if(Files.size(p)>2048)throw new IOException("invalid publication record size");
        byte[] encoded=Files.readAllBytes(p);
        if(encoded.length<32)throw new IOException("truncated publication checksum");
        byte[] payload=Arrays.copyOf(encoded,encoded.length-32);
        if(!java.security.MessageDigest.isEqual(checksum(payload),Arrays.copyOfRange(encoded,encoded.length-32,encoded.length)))
            throw new IOException("publication checksum mismatch");
        try(DataInputStream i=new DataInputStream(new ByteArrayInputStream(payload))){
            if(i.readInt()!=MAGIC||i.readInt()!=VERSION)throw new IOException("unsupported publication record");
            Slice slice=new Slice(new Key(i.readInt(),i.readInt()),i.readUTF(),i.readUTF(),i.readUTF(),i.readUTF());
            Record r=new Record(slice,State.valueOf(i.readUTF()),new UUID(i.readLong(),i.readLong()));
            if(i.read()!=-1||!slice.key.equals(key)||!slice.worldPlanDigest.equals(worldPlan))
                throw new IOException("publication record identity conflict");
            return Optional.of(r);
        }catch(IllegalArgumentException|EOFException e){throw new IOException("corrupt publication record",e);}
    }
    private void check(Slice s){if(!s.worldPlanDigest.equals(worldPlan))throw new IllegalArgumentException("world plan drift");}
    private void same(Slice s,Record r)throws IOException{
        if(!s.equals(r.slice))throw new IOException("existing chunk has different pinned slice/evidence/expected geometry; no write");
    }
    public Optional<Record> lookup(Key key)throws IOException{return withLock(()->read(key));}
    /** The only path that allows a physical fresh write: exact no-existing-record +
     * certified disk absence. A prior prepared reservation cannot be acquired twice,
     * even following a crash. Existing foreign/full/unknown/partial chunks never write.
     * A COMMITTED historical record can acknowledge publication despite later player edits,
     * but cannot authorize re-generation or modification of that chunk.
     */
    public Admission begin(Slice slice,Observation actual)throws IOException{
        check(slice);Objects.requireNonNull(actual);
        return withLock(()->{
            Optional<Record> found=read(slice.key);
            if(found.isPresent()){
                Record r=found.get();same(slice,r);
                return new Admission(r.state==State.COMMITTED?Decision.ALREADY_COMMITTED:Decision.UNRESOLVED_PREPARED,r);
            }
            if(actual.status!=ActualStatus.CERTIFIED_ABSENT)return new Admission(Decision.FOREIGN_OR_UNKNOWN,null);
            Record r=new Record(slice,State.PREPARED,UUID.randomUUID());durableReplace(file(slice.key),bytes(r),false);
            return new Admission(Decision.WRITE_RESERVED,r);
        });
    }
    /** Exact FULL digest required before publishing. No automatic rollback on mismatch.
     * The record isn't allowed to move from PREPARED to COMMITTED on partial evidence.
     */
    public Record commit(Record reservation,Observation actual)throws IOException{
        check(reservation.slice);
        return withLock(()->{
            Record current=read(reservation.slice.key).orElseThrow(()->new IOException("no prepared claim"));
            same(reservation.slice,current);
            if(!current.owner.equals(reservation.owner))throw new IOException("wrong write reservation owner");
            if(current.state==State.COMMITTED)return current;
            return finish(current,actual);
        });
    }
    /** Crash recovery: only exact already-complete saved result, with no fresh write.
     * Partial/unknown/absent pending chunk stays blocked for explicit operator resolution.
     */
    public Record reconcileCompleted(Slice slice,Observation actual)throws IOException{
        check(slice);
        return withLock(()->{
            Record current=read(slice.key).orElseThrow(()->new IOException("no historical prepared claim"));
            same(slice,current);
            if(current.state==State.COMMITTED)return current;
            return finish(current,actual);
        });
    }
    private Record finish(Record current,Observation actual)throws IOException{
        if(actual.status!=ActualStatus.FULL||!current.slice.expectedFullDigest.equals(actual.fullDigest))
            throw new IOException("unverified or different FULL semantic output; publication blocked");
        Record r=new Record(current.slice,State.COMMITTED,current.owner);
        durableReplace(file(r.slice.key),bytes(r),true);return r;
    }
}
