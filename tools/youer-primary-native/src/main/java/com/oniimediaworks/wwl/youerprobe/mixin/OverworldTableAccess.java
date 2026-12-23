package com.oniimediaworks.wwl.youerprobe.mixin;
import com.mojang.datafixers.util.Pair;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
@Mixin(value=OverworldBiomeBuilder.class,remap=false)
public interface OverworldTableAccess {
 @Invoker("addBiomes")
 void wwl$addBiomes(Consumer<Pair<Climate.ParameterPoint,ResourceKey<Biome>>> rows);
}
