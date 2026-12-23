const mc=require('minecraft-protocol');
const client=mc.createClient({host:'127.0.0.1',port:25593,username:'WWLCIProbe',auth:'offline',version:'1.21.1'});
client.on('state',(state,old)=>console.log('BOT_STATE '+old+' -> '+state));
client.on('login',()=>console.log('BOT_PLAY'));
client.on('packet',(data,meta)=>{
 // Exact Youer 1055 NeoForge starts vanilla configuration only after
 // ClientboundPingPacket(0) is acknowledged. Standard vanilla client
 // sends this pong; minecraft-protocol's bare client does not.
 if(client.state==='configuration'){
  console.log('BOT_CONFIG_PACKET '+meta.name+(meta.name==='custom_payload'?' '+data.channel:''));
  if(meta.name==='ping'&&typeof data.id==='number'){
   client.write('pong',{id:data.id});console.log('BOT_CONFIG_PONG '+data.id);
  }
 }
 if(meta.name==='map_chunk')console.log('BOT_CHUNK '+data.x+' '+data.z);
 if(meta.name==='position'&&data.teleportId!==undefined){console.log('BOT_POSITION '+data.x+' '+data.y+' '+data.z);client.write('teleport_confirm',{teleportId:data.teleportId});}
 if(meta.name==='chunk_batch_finished')client.write('chunk_batch_received',{chunksPerTick:20.0});
});
client.on('error',e=>{console.error('BOT_ERROR '+e.message);process.exit(1)});
client.on('end',r=>{console.log('BOT_END '+r);process.exit(0)});
setTimeout(()=>{client.end();process.exit(0)},1000*Number(process.env.WWL_BOT_SECONDS||150));
