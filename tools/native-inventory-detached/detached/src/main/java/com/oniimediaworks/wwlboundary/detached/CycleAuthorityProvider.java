package com.oniimediaworks.wwlboundary.detached;
import org.bukkit.World;
/** Trusted persistent Cycle implementation registers this Bukkit service.
 * Lease protects a current immutable snapshot against concurrent registry
 * extension while a physical protected slice is authored. No file/config
 * substitutes and no fake provider in production. */
public interface CycleAuthorityProvider {
 interface Lease extends AutoCloseable {
  String activeSnapshotJson();
  @Override void close();
 }
 Lease acquire(World actualWorld);
 /** Actual Cycle configured padding, for native survey coverage only. */
 default int paddingBlocks(World actualWorld){throw new UnsupportedOperationException("automatic Cycle envelope policy unavailable");}
 /** Planning-only proposed-runtime snapshot. No persistence on rejected plan. */
 default String propose(World actualWorld,int[] actualGeometryChunkBounds){throw new UnsupportedOperationException("Cycle proposal unavailable");}
 /** Durable adoption of own current proposal after same-run native preflight. */
 default String adopt(World actualWorld,String proposalDigest){throw new UnsupportedOperationException("Cycle adoption unavailable");}
}
