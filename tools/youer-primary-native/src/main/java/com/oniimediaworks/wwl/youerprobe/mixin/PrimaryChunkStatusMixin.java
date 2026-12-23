package com.oniimediaworks.wwl.youerprobe.mixin;
import com.oniimediaworks.wwl.youerprobe.PrimaryProbe;
import java.util.concurrent.CompletableFuture;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=ChunkStatusTasks.class,remap=false)
public abstract class PrimaryChunkStatusMixin {
 @Inject(method="generateFeatures(Lnet/minecraft/world/level/chunk/status/WorldGenContext;Lnet/minecraft/world/level/chunk/status/ChunkStep;Lnet/minecraft/util/StaticCache2D;Lnet/minecraft/world/level/chunk/ChunkAccess;)Ljava/util/concurrent/CompletableFuture;",at=@At("HEAD"),require=1,remap=false)
 private static void wwlBeforeFeatures(WorldGenContext ctx,ChunkStep step,StaticCache2D<?> cache,ChunkAccess chunk,CallbackInfoReturnable<CompletableFuture<ChunkAccess>> ci){
  PrimaryProbe.before(ctx,chunk);
 }
 @Inject(method="generateFeatures(Lnet/minecraft/world/level/chunk/status/WorldGenContext;Lnet/minecraft/world/level/chunk/status/ChunkStep;Lnet/minecraft/util/StaticCache2D;Lnet/minecraft/world/level/chunk/ChunkAccess;)Ljava/util/concurrent/CompletableFuture;",at=@At("RETURN"),cancellable=true,require=1,remap=false)
 private static void wwlAfterFeatures(WorldGenContext ctx,ChunkStep step,StaticCache2D<?> cache,ChunkAccess chunk,CallbackInfoReturnable<CompletableFuture<ChunkAccess>> ci){
  if(!PrimaryProbe.pending(chunk))return;
  ci.setReturnValue(ci.getReturnValue().thenApply(result->PrimaryProbe.after(ctx,result)));
 }
}
