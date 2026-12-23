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
}
