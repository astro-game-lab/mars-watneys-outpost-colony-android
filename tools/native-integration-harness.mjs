// Isolated local test harness. Never used in Android or production.
import {createServer} from 'node:http';
import {readFileSync,writeFileSync} from 'node:fs';
import {resolve} from 'node:path';
import {pathToFileURL} from 'node:url';
import {createRequire} from 'node:module';
import assert from 'node:assert/strict';
const upstream=resolve(process.argv[2]),portfile=resolve(process.argv[3]);process.chdir(upstream);
const require=createRequire(resolve(upstream,'package.json'));
const {WebSocketServer}=require('ws');
const {runtime}=await import(pathToFileURL(resolve(upstream,'scripts/runtime.js')));
const {privateKey,publicKey}=await crypto.subtle.generateKey({name:"RSASSA-PKCS1-v1_5",modulusLength:2048,publicExponent:new Uint8Array([1,0,1]),hash:"SHA-256"},true,["sign","verify"]);
const jwk={...await crypto.subtle.exportKey("jwk",publicKey),kid:"test"};
const auth=readFileSync(resolve(upstream,"server/spectator-auth.js"),"utf8")+
  '\nconst fetch=async url=>{if(url!=="https://test.cloudflareaccess.com/cdn-cgi/access/certs")throw Error("Unexpected URL");return Response.json({keys:'+JSON.stringify([jwk])+'});};';
const mf=await runtime(false,0,undefined,undefined,true,auth);
const origin=(await mf.ready).origin;
const native=await mf.getWorker("native");
const enc=o=>Buffer.from(JSON.stringify(o)).toString("base64url");
const prefix=enc({alg:"RS256",kid:"test"})+"."+enc({iss:"https://test.cloudflareaccess.com",aud:["test-app"],exp:Math.floor(Date.now()/1000)+30*24*3600,email:"tester@example.invalid",sub:"test"});
const assertion=prefix+"."+Buffer.from(await crypto.subtle.sign("RSASSA-PKCS1-v1_5",privateKey,new TextEncoder().encode(prefix))).toString("base64url");
function makePlayer(){
 let cookie="";const page=crypto.randomUUID(),seatProof=crypto.randomUUID();
 return async function player(op,body={}){
  const r=await fetch(origin+"/api/v1/"+op,{method:"POST",headers:{Origin:origin,Cookie:cookie,"Content-Type":"application/json","X-Colony":"1","X-Colony-Page":page,"X-Colony-Seat":seatProof},body:JSON.stringify(body)});
  if(r.headers.has("set-cookie"))cookie=r.headers.get("set-cookie").split(";")[0];const out=await r.json();assert.equal(r.status,200,op+" "+JSON.stringify({error:out.error,status:out.status}));return out;
 };
}
const discoveryConfig={gameType:"discovery",scenarioId:"grand-discovery",seats:3,mode:"variable",rulesetVersion:1,mapRevision:2027,fair:true};
async function game(privateGame,name,config={}){
 const player=makePlayer();await player("home");
 const {room:{id}}=await player("create",{seats:3,bots:["Easy","Easy"],private:privateGame,mode:"fixed",fair:true,...config});
 await player("start",{id});
 if(name)await player("invite-spectator",{id,name});
 const initial=await player("poll",{id});
 return {player,id,initial};
}
const soak=process.env.COLONY_SOAK==="1";
async function soakRoom(){
 const players=[makePlayer(),makePlayer(),makePlayer()];
 await Promise.all(players.map(p=>p("home")));
 const {room:{id}}=await players[0]("create",{seats:3,bots:[],private:false,mode:"fixed",fair:true});
 for(const p of players.slice(1)){await p("join",{id});await p("ready",{id,ready:true})}
 await players[0]("start",{id});const initial=await players[0]("poll",{id});
 const {decision,advance,emptyTurn}=await import(pathToFileURL(resolve(upstream,"src/schedule.js")));
 const {chooseBot}=await import(pathToFileURL(resolve(upstream,"src/bot.js")));
 let memory=emptyTurn();
 let state=initial.view,seat=initial.seat,count=0,busy=false;
 const timer=setInterval(async()=>{if(busy)return;busy=true;try{
   // All connected human clients must maintain their player presence lease.
   const views=await Promise.all(players.map(p=>p("poll",{id})));
   const actor=decision(views[0].view);
   state=views[actor].view;seat=actor;
   const action=state.phase==="action"?(state.actions.find(a=>a.type==="end")??chooseBot(state,actor,"Easy",memory)):chooseBot(state,actor,"Easy",memory);
   if(!action)throw Error("No action");
   const out=await players[actor]("command",{id,command:{version:state.version,id:"soak-"+count++,actor,revision:state.revision,action}});
   state=out.view;seat=actor;memory=advance(memory,action);if(count%60===0)console.log("Synthetic soak commands:",count);
 }catch(e){console.error("Soak command failed",count,seat,state?.phase,e.message);process.exitCode=1;clearInterval(timer)}finally{busy=false}},Number(process.env.SOAK_STEP_MS??5000));
 return {player:players[0],id,initial,timer};
}
const publicGame=soak?await soakRoom():await game(false);
const discoveryGame=soak?null:await game(false,null,discoveryConfig);
const publicGames=[publicGame,...(discoveryGame?[discoveryGame]:[])];
let invited=false;
const advanced=new Set(soak?[publicGame.id]:[]);
const server=createServer(async(req,res)=>{
 try{
  const chunks=[];for await(const data of req)chunks.push(data);
  const body=Buffer.concat(chunks),url="https://tv.example.invalid"+req.url;
  const headers={"Content-Type":"application/json","Content-Length":String(body.length),...(req.headers.authorization?{Authorization:req.headers.authorization}:{})};
  const r=await native.fetch(url,{method:req.method,headers,body});
  const j=await r.json();
  // Automatically approve only the synthetic challenge in isolated Miniflare.
  if(req.url.endsWith("/auth/device/start")&&r.ok){
    const proof=new URL(j.verificationUrlComplete).searchParams.get("proof");
    const payload=JSON.stringify({code:j.code,proof});
    const a=await fetch(origin+"/api/spectator/v1/device/approve",{method:"POST",headers:{Origin:origin,"X-Colony":"1","Content-Type":"application/json","Cf-Access-Jwt-Assertion":assertion},body:payload});
    assert.equal(a.status,200);
  }
  if(!soak&&req.url.endsWith("/auth/device/status")&&r.ok&&j.name&&!invited){
    invited=true;await game(true,j.name);await game(true,j.name,discoveryConfig);
  }
  res.writeHead(r.status,{"Content-Type":"application/json"});res.end(JSON.stringify(j));
 }catch{res.writeHead(503);res.end("{}")}
});
const wss=new WebSocketServer({noServer:true,handleProtocols:()=> "colony.v1"});
server.on("upgrade",async(req,socket,head)=>{
 try{
  const response=await native.fetch("https://tv.example.invalid"+req.url,{headers:{Authorization:req.headers.authorization||"",Upgrade:"websocket","Sec-WebSocket-Protocol":req.headers["sec-websocket-protocol"]||""}});
  if(response.status!==101){socket.end("HTTP/1.1 "+response.status+" Error\r\n\r\n");return}
  const upstreamSocket=response.webSocket;
  wss.handleUpgrade(req,socket,head,client=>{
   upstreamSocket.addEventListener("message",e=>{if(client.readyState===1)client.send(e.data)});
   upstreamSocket.addEventListener("close",()=>client.close());
   client.on("close",()=>upstreamSocket.close());
   upstreamSocket.accept();
   const id=new URL("https://tv.example.invalid"+req.url).searchParams.get("id"),activeGame=publicGames.find(g=>g.id===id);
   if(activeGame&&!advanced.has(id)){
     advanced.add(id);setTimeout(async()=>{try{
        const {player,id,initial}=activeGame;
        const action=initial.view.actions.find(a=>a.type==="roll")??initial.view.actions[0];
        await player("command",{id,command:{version:initial.view.version,id:"native-test-command",actor:initial.seat,revision:initial.revision,action}});
     }catch(e){console.error("Synthetic player command failed");}},750);
   }

  });
 }catch{socket.destroy()}
});
server.listen(0,"127.0.0.1",()=>writeFileSync(portfile,String(server.address().port)));
const stop=async()=>{if(publicGame.timer)clearInterval(publicGame.timer);for(const ws of wss.clients)ws.terminate();server.close();await mf.dispose();process.exit(0)};
process.on("SIGTERM",stop);process.on("SIGINT",stop);
