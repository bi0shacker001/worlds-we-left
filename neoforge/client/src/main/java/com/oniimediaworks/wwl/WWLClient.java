package com.oniimediaworks.wwl.client;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
/** Optional presentation-only companion; never authorizes generation or writes world state. */
@Mod(value="wwl_client",dist=Dist.CLIENT)
public final class WWLClient {
 public WWLClient(IEventBus bus){bus.addListener(this::network);}
 private void network(RegisterPayloadHandlersEvent event){
    event.registrar("1").optional().playToClient(WorldInfoPayload.TYPE,WorldInfoPayload.CODEC,
       (payload,ctx)->ctx.player().displayClientMessage(Component.literal(payload.summary()),false));
 }
}
