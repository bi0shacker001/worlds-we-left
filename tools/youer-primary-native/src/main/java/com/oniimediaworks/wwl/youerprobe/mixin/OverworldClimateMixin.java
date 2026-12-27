package com.oniimediaworks.wwl.youerprobe.mixin;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.*;
import com.oniimediaworks.wwl.youerprobe.OverworldPolicy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=MultiNoiseBiomeSource.class,priority=1800,remap=false)
public abstract class OverworldClimateMixin {
 @Inject(method="getNoiseBiome(IIILnet/minecraft/world/level/biome/Climate$Sampler;)Lnet/minecraft/core/Holder;",at=@At("HEAD"),cancellable=true,require=1,remap=false)
 private void wwl$sampleStock(int x,int y,int z,Climate.Sampler sampler,CallbackInfoReturnable<Holder<Biome>> ci){
  if(OverworldPolicy.selectedBiomeSource(this))ci.setReturnValue(OverworldPolicy.lookup(x,y,z,sampler));
 }
}
