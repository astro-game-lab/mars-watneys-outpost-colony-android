// Run against exact Colony 1.5.2 RC1 checkout; output contains only public projections.
// The generator imports the upstream engine for fixture generation, never APK runtime.
import {resolve} from 'node:path';
import {pathToFileURL} from 'node:url';
import {createHash} from 'node:crypto';
import {writeFileSync,mkdirSync} from 'node:fs';
import {gzipSync} from 'node:zlib';
import assert from 'node:assert/strict';
const upstream=resolve(process.argv[2]),out=resolve(process.argv[3]);
const revision=process.argv[4]??'3cc0c99b605c81b196d05c68b517273bbb756b36';
const load=p=>import(pathToFileURL(resolve(upstream,p)));
const {create,createIsolatedV4,createIsolatedV5,project,step}=await load('src/rules/engine.js');
const {installSpatial}=await load('src/rules/frontier.js');
const {spatial}=await load('src/spatial.js');
const {scenarios,v4Scenarios,options,installV5}=await load('src/profiles.js');
const {projectSpectator,publicEvents}=await load('server/spectator-projection.js');
const {chooseBot}=await load('src/bot.js');
const {decision,advance,emptyTurn}=await load('src/schedule.js');
const {seeded}=await load('test/scenario.js');
installSpatial(spatial);
installV5();
const {prosperityScenarios}=await load("src/prosperity-profiles.js");
const denied=new Set(["mySamples","pool","pools","spent","hands","prosperityFlow","hand","cards","resources","basic","commodities","development","held","layout","seed","initial","log","fog","deck","deckSize","available","owed","offer","lastTrade","progressChoice","choice","effect","privateIds","targets","rewardCards","stationBag","known","pendingPort","retreat","contract","token","proof","email","memory"]);
function audit(view){
 function walk(value){
  if(value&&typeof value==='object')for(const [k,x] of Object.entries(value)){assert.ok(!denied.has(k),'Unexpected private key '+k);walk(x)}
 }
 walk(view);
 assert.deepEqual(view.actions,[]);
 assert.ok(view.tiles.every(t=>t.resource!=='unknown'||t.number===null));
 assert.ok(!view.encounters?.locations.some(x=>'rank' in x));
}
function snapshot(state){const view=projectSpectator(state);audit(view);return {view,names:state.players.map((p,i)=>['Atlas472','Rover163','Nova806','Ion291','Dust516','Vega381'][i]),bots:[],closed:state.phase==='finished'?'finished':null}}
function frame(id,seq,snap,events=[],extra={}){return {protocol:1,type:'snapshot',matchId:id,seq,snapshot:snap,events,resyncRequired:false,...extra}}
function delta(old,next){return {view:Object.fromEntries(Object.entries(next.view).filter(([k,v])=>JSON.stringify(v)!==JSON.stringify(old.view[k]))),removed:Object.keys(old.view).filter(k=>!(k in next.view))}}
mkdirSync(out,{recursive:true});const manifest=[];const all=[];
for(const gameType of ['base','ascendancy','frontier','dominion','prosperity']){
 const specs=gameType==='base'||gameType==='ascendancy'?[null]:gameType==='frontier'?[...scenarios.map(x=>({...x,mapRevision:2025,legacy:true})),...v4Scenarios.filter(x=>x.gameType==='frontier')]:gameType==='prosperity'?prosperityScenarios:v4Scenarios.filter(x=>x.gameType==='dominion');
 for(const spec of specs)for(const seats of [3,4,5,6].filter(n=>!spec?.maxSeats||n<=spec.maxSeats))for(const mode of options(gameType,seats,spec?.id)){
   const config={gameType,seats,mode,fair:true,...(gameType==='ascendancy'?{rulesetVersion:1}:{}),...(spec?{scenarioId:spec.id,mapRevision:spec.mapRevision,rulesetVersion:1}:{})};
   const rng=seeded(88+seats),botRng=seeded(72),id=[gameType,spec?.id,seats,mode].filter(x=>x!=null).join('-');
   let s=gameType==="prosperity"?createIsolatedV5(config,rng):spec&&!spec.legacy?createIsolatedV4(config,rng):create(config,rng),mem=emptyTurn();
   const initial=snapshot(s);
   let prior=initial, previousMid=null, mid=null, midEvents=[];
   let steps=0;
   // Keep representative opening and midgame across every legal configuration.
   while(s.phase!=='finished'&&steps<220){
     const actor=decision(s),action=chooseBot(project(s,actor),actor,'Medium',mem,()=>botRng(100000)/100000);
     const n=step(s,{version:s.version,id:'fixture'+steps,actor,revision:s.revision,action},rng);
     const e=publicEvents(s,n);mem=advance(mem,action);steps++;s=n;
     const current=snapshot(s);
     if(steps>=25&&s.lastRoll&&!s.lastRoll.opening&&s.phase==='action'){
       previousMid=prior;mid=current;midEvents=e;
       if(s.turn>=12)break;
     }
     prior=current;
   }
   if(!mid){previousMid=initial;mid=snapshot(s)}
   const d=delta(previousMid,mid);const payload={id,config:initial.view.config,initial:frame(id,1,initial),before:frame(id,2,previousMid),delta:frame(id,3,{...mid,view:d.view},midEvents.length?[{seq:3,events:midEvents}]:[],{baseSeq:2,removed:d.removed}),expected:mid,steps};
   const bytes=Buffer.from(JSON.stringify(payload));
   manifest.push({id,profileId:initial.view.config.profileId,version:initial.view.version,seats,mode,sha256:createHash('sha256').update(bytes).digest('hex'),steps});
   all.push(payload);
 }
}
assert.equal(manifest.length,146);
const body=JSON.stringify({protocol:1,upstream:revision,fixtures:all});
writeFileSync(resolve(out,'public-fixtures.json.gz'),gzipSync(body,{level:9,mtime:0}));writeFileSync(resolve(out,'manifest.json'),JSON.stringify({upstream:revision,fixtures:manifest},null,2)+'\n');
for(let n=0;n<9;n++)writeFileSync(resolve(out,'public-fixtures-'+(n+1)+'.json.gz'),gzipSync(JSON.stringify(all.slice(n*18,(n+1)*18)),{level:9,mtime:0}));
console.log('PASS',manifest.length,'synthetic configuration fixtures',Buffer.byteLength(body),'uncompressed bytes');
