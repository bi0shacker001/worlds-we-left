package com.oniimediaworks.wwl.youerprobe.mixin;
import java.util.function.Function;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=ChunkGenerator.class,remap=false)
public interface GeneratorSettingsAccess {
 @Mutable @Accessor("generationSettingsGetter")
 void wwl$bindGenerationSettings(Function<Holder<Biome>,BiomeGenerationSettings> getter);
}
