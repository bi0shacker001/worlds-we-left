package com.oniimediaworks.wwl.youerprobe.mixin;
import com.oniimediaworks.wwl.youerprobe.YouerCityEngine;
import java.util.concurrent.CompletableFuture;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.StructureManager;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=ChunkStatusTasks.class,remap=false)
public abstract class PrimaryChunkStatusMixin {
 @Inject(method="generateStructureStarts(Lnet/minecraft/world/level/chunk/status/WorldGenContext;Lnet/minecraft/world/level/chunk/status/ChunkStep;Lnet/minecraft/util/StaticCache2D;Lnet/minecraft/world/level/chunk/ChunkAccess;)Ljava/util/concurrent/CompletableFuture;",at=@At("HEAD"),cancellable=true,require=1,remap=false)
 private static void wwl$primaryStructures(WorldGenContext ctx,ChunkStep step,StaticCache2D<?> cache,ChunkAccess chunk,CallbackInfoReturnable<CompletableFuture<ChunkAccess>> ci){
  if(ctx.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)){
   YouerCityEngine.identity(ctx.level());
   ci.setReturnValue(CompletableFuture.completedFuture(chunk));
  }
 }
 @Redirect(method="generateFeatures(Lnet/minecraft/world/level/chunk/status/WorldGenContext;Lnet/minecraft/world/level/chunk/status/ChunkStep;Lnet/minecraft/util/StaticCache2D;Lnet/minecraft/world/level/chunk/ChunkAccess;)Ljava/util/concurrent/CompletableFuture;",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/chunk/ChunkGenerator;applyBiomeDecoration(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/StructureManager;)V"),require=1,remap=false)
 private static void wwlCityDecoration(ChunkGenerator generator,WorldGenLevel level,ChunkAccess chunk,StructureManager structures){
  if(!YouerCityEngine.skipDecoration(level,chunk))generator.applyBiomeDecoration(level,chunk,structures);
 }
 @Inject(method="generateNoise(Lnet/minecraft/world/level/chunk/status/WorldGenContext;Lnet/minecraft/world/level/chunk/status/ChunkStep;Lnet/minecraft/util/StaticCache2D;Lnet/minecraft/world/level/chunk/ChunkAccess;)Ljava/util/concurrent/CompletableFuture;",at=@At("RETURN"),cancellable=true,require=1,remap=false)
 private static void wwlNoiseDiagnostic(WorldGenContext ctx,ChunkStep step,StaticCache2D<?> cache,ChunkAccess chunk,CallbackInfoReturnable<CompletableFuture<ChunkAccess>> ci){
  ci.setReturnValue(ci.getReturnValue().thenApply(result->{YouerCityEngine.diagnosticStage("NOISE",ctx,result);return result;}));
 }
 @Inject(method="generateSurface(Lnet/minecraft/world/level/chunk/status/WorldGenContext;Lnet/minecraft/world/level/chunk/status/ChunkStep;Lnet/minecraft/util/StaticCache2D;Lnet/minecraft/world/level/chunk/ChunkAccess;)Ljava/util/concurrent/CompletableFuture;",at=@At("RETURN"),cancellable=true,require=1,remap=false)
 private static void wwlSurfaceDiagnostic(WorldGenContext ctx,ChunkStep step,StaticCache2D<?> cache,ChunkAccess chunk,CallbackInfoReturnable<CompletableFuture<ChunkAccess>> ci){
  ci.setReturnValue(ci.getReturnValue().thenApply(result->{YouerCityEngine.diagnosticStage("SURFACE",ctx,result);return result;}));
 }
 @Inject(method="generateFeatures(Lnet/minecraft/world/level/chunk/status/WorldGenContext;Lnet/minecraft/world/level/chunk/status/ChunkStep;Lnet/minecraft/util/StaticCache2D;Lnet/minecraft/world/level/chunk/ChunkAccess;)Ljava/util/concurrent/CompletableFuture;",at=@At("HEAD"),require=1,remap=false)
 private static void wwlBeforeFeatures(WorldGenContext ctx,ChunkStep step,StaticCache2D<?> cache,ChunkAccess chunk,CallbackInfoReturnable<CompletableFuture<ChunkAccess>> ci){
  YouerCityEngine.before(ctx,chunk);
 }
 @Inject(method="generateFeatures(Lnet/minecraft/world/level/chunk/status/WorldGenContext;Lnet/minecraft/world/level/chunk/status/ChunkStep;Lnet/minecraft/util/StaticCache2D;Lnet/minecraft/world/level/chunk/ChunkAccess;)Ljava/util/concurrent/CompletableFuture;",at=@At("RETURN"),cancellable=true,require=1,remap=false)
 private static void wwlAfterFeatures(WorldGenContext ctx,ChunkStep step,StaticCache2D<?> cache,ChunkAccess chunk,CallbackInfoReturnable<CompletableFuture<ChunkAccess>> ci){
  if(!YouerCityEngine.pending(chunk))return;
  ci.setReturnValue(ci.getReturnValue().thenApply(result->YouerCityEngine.after(ctx,result)));
 }
}
