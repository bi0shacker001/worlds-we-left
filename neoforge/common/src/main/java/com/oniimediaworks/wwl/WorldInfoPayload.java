package com.oniimediaworks.wwl;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
/** Public status only: no world seed, private positions or server filesystem details. */
public record WorldInfoPayload(String summary) implements CustomPacketPayload {
 public WorldInfoPayload { if(summary==null||summary.length()>256) throw new IllegalArgumentException("WWL status too long"); }
 public static final Type<WorldInfoPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("wwl","world_info"));
 public static final StreamCodec<RegistryFriendlyByteBuf,WorldInfoPayload> CODEC=StreamCodec.composite(ByteBufCodecs.STRING_UTF8,WorldInfoPayload::summary,WorldInfoPayload::new);
 @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
