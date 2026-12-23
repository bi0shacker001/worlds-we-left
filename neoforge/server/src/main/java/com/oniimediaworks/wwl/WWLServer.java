package com.oniimediaworks.wwl.server;
import com.oniimediaworks.firstlightworld.WorldManifest;
import com.oniimediaworks.firstlightworld.CityOperations;
import java.nio.file.*;
import java.util.UUID;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** NeoForge server foundation. No chunk or player-state mutation, no lifecycle activation. */
@Mod(value="wwl_server",dist=Dist.DEDICATED_SERVER)
public final class WWLServer {
 private static final Logger LOG=LogUtils.getLogger();
 private volatile WorldManifest manifest;
 private volatile CityOperations cityOperations;
 private volatile MinecraftServer server;
 public WWLServer(IEventBus bus) {
  bus.addListener(this::network);
  NeoForge.EVENT_BUS.addListener(this::start);
  NeoForge.EVENT_BUS.addListener(this::stop);
  NeoForge.EVENT_BUS.addListener(this::loaded);
  NeoForge.EVENT_BUS.addListener(this::login);
 }
 private void network(RegisterPayloadHandlersEvent event){
    event.registrar("1").optional().playToClient(WorldInfoPayload.TYPE,WorldInfoPayload.CODEC,(payload,ctx)->{});
 }
 private void start(ServerStartedEvent e){
   MinecraftServer s=e.getServer();
   Path path=s.getWorldPath(LevelResource.ROOT).resolve("wwl");
   if(!Files.isRegularFile(path.resolve("manifest.json"))){ LOG.info("WWL disabled: no per-world manifest");return; }
   try {
     var m=WorldManifest.read(path.resolve("manifest.json"),path.resolve("city-layout.json"));
     long seed=s.overworld().getSeed();m.verifySeed(seed);
     CityOperations ops=m.cityOperationsDigest().isEmpty()?null:CityOperations.read(path.resolve("city-operations.json"),m);
     if(!"preview".equals(m.cityGenerationPolicy()))throw new IllegalArgumentException("Native NeoForge city apply not yet qualified. Use preview.");
     if(m.lifecycle().enabled())throw new IllegalArgumentException("Cycles destructive runtime adapter not connected; refusing manifest activation");
     Path idFile=path.resolve("world-id");
     UUID id;
     if(Files.exists(idFile)) id=UUID.fromString(Files.readString(idFile).trim());
     else {id=UUID.randomUUID();Files.writeString(idFile,id.toString()+"\n",StandardOpenOption.CREATE_NEW,StandardOpenOption.SYNC);}
     m.bind(path.resolve("bindings"),id,seed);
     manifest=m;server=s;cityOperations=ops;
     LOG.info("WWL manifest {} bound to Overworld; read-only generation audit, lifecycle off",m.manifestDigest());
   } catch(Exception ex) {LOG.error("WWL manifest rejected; no world edits",ex);}
 }
 private void stop(ServerStoppedEvent e){if(server==e.getServer()){manifest=null;server=null;cityOperations=null;}}
 private void loaded(ChunkEvent.Load e){
    var m=manifest;var s=server;if(m==null||s==null||e.getLevel()!=s.overworld())return;
    // A load event cannot certify new generation; deliberately read-only.
    var pos=e.getChunk().getPos();
    LOG.debug("WWL Overworld chunk {} {} belongs to {}",pos.x,pos.z,m.chunkZone(pos.x,pos.z));
    var ops=cityOperations;if(ops!=null&&ops.chunk(pos.x,pos.z)!=null)
      LOG.debug("WWL read-only city plan: {} operations",ops.chunk(pos.x,pos.z).operations().size());
 }
 private void login(PlayerEvent.PlayerLoggedInEvent e){
    var m=manifest;
    if(m==null||!(e.getEntity() instanceof ServerPlayer player))return;
    if(player.connection.hasChannel(WorldInfoPayload.TYPE))
     PacketDistributor.sendToPlayer(player,new WorldInfoPayload("WWL Generation Engine "+m.generatorVersion()+" | lifecycle inactive | preview"));
 }
}
