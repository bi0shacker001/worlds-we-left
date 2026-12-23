const mc=require('minecraft-protocol');
const client=mc.createClient({host:'127.0.0.1',port:25591,username:'WWLCIProbe',auth:'offline',version:'1.21.1'});
client.on('login',()=>console.log('BOT_PLAY'));
client.on('packet',(data,meta)=>{
 if(meta.name==='map_chunk')console.log('BOT_CHUNK '+data.x+' '+data.z);
 if(meta.name==='position'&&data.teleportId!==undefined){console.log('BOT_POSITION '+data.x+' '+data.y+' '+data.z+' '+JSON.stringify(data.flags));client.write('teleport_confirm',{teleportId:data.teleportId});}
 if(meta.name==='chunk_batch_finished')client.write('chunk_batch_received',{chunksPerTick:20.0});
});
client.on('error',e=>{console.error('BOT_ERROR '+e.message);process.exit(1)});
client.on('end',r=>{console.log('BOT_END '+r);process.exit(0)});
setTimeout(()=>{client.end();process.exit(0)},1000*Number(process.env.WWL_BOT_SECONDS||150));
