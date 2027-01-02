// Run against an immutable qualified Colony checkout; output contains only public projections.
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
const {create,createIsolatedV4,createIsolatedV5,createIsolatedV6,project,step}=await load('src/rules/engine.js');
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
const denied=new Set(["mySamples","pool","pools","spent","hands","prosperityFlow","hand","cards","resources","basic","commodities","development","held","layout","seed","initial","log","fog","deck","deckSize","available","owed","offer","lastTrade","progressChoice","choice","effect","privateIds","targets","rewardCards","stationBag","known","pendingPort","retreat","contract","token","proof","email","memory","clock"]);
function audit(view){
 function walk(value){
  if(value&&typeof value==='object')for(const [k,x] of Object.entries(value)){assert.ok(!denied.has(k),'Unexpected private key '+k);walk(x)}
 }
 walk(view);
 if(view.discovery){
  const private6=new Set(["privateFog","mintNumbers","serial","purchases","licenseUses","arrivals","pendingReveal","bonusRovers","setup","meteoriteSupply","prototypeSupply","lastSearch","lastChase","lastCaptures","lastReveal","lastDelivery","lastFound","oxygenUsed","tributePaid","chased","moved","revealStopped"]);
  function walk6(value){if(value&&typeof value==="object")for(const [k,x] of Object.entries(value)){assert.ok(!private6.has(k),"Unexpected private Discovery key "+k);walk6(x);}}
  walk6(view.discovery);walk6(view.discoveryGeometry);
 }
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
const legacyCount=manifest.length;
console.log("Legacy public fixtures regenerated:",legacyCount);
assert.equal(createHash("sha256").update(JSON.stringify(manifest)).digest("hex"),
 "48f4b9c3e09c332db25316c092c2ef2193cd5fd8f094bc23fb506a9b27924b03",
 "The 146 accepted stable fixture hashes or profile identities changed; review separately before qualification.");
if(createIsolatedV6){
 const {discoveryScenarios}=await load("src/discovery-profiles.js");
 const observed=new Set();
 const featureKinds=new Set();
 const requiredFeatures=["movement","revealed","mint","meteorite-field-cargo","meteorite-cargo","research-badge","prototype-cargo","progress-liberation","progress-recovery","progress-innovation","cargo-transfer"];
 function cargoLocations(snapshot){
   const d=snapshot.view.discovery;
   return new Map([...Object.entries(d.rovers).flatMap(([id,r])=>r.cargo.map(c=>[c.id,"rover:"+id])),
     ...Object.entries(d.depots).flatMap(([id,r])=>r.cargo.map(c=>[c.id,"depot:"+id]))]);
 }
 function features(snapshot,previous){
  const v=snapshot.view,d=v.discovery,kinds=[];
  const sites=Object.values(d.sites??{});
  const cargo=[...Object.values(d.rovers),...Object.values(d.depots)].flatMap(r=>r.cargo??[]);
  if(d.movement)kinds.push("movement");
  if(d.movement&&v.config.seats>4&&v.role==="secondary")kinds.push("paired-movement");
  if(Object.values(d.rovers).some(r=>r.inTransit))kinds.push("transit");
  if(v.tiles.some(t=>v.discoveryGeometry.regions[t.id] in {north:1,south:1}&&t.resource!=="unknown"))kinds.push("revealed");
  if(Object.values(d.rovers).some(r=>r.cargo?.length===2))kinds.push("two-cargo");
  if(Object.values(d.depots).some(r=>r.cargo?.length))kinds.push("depot-cargo");
  if(sites.some(s=>s.kind==="mint"||s.captured))kinds.push("mint");
  if(sites.some(s=>s.kind==="pirate-outpost"&&s.crews?.length))kinds.push("committed-crew");
  if(sites.some(s=>s.kind==="meteorite-field"&&s.meteorite))kinds.push("meteorite-field-cargo");
  if(cargo.some(c=>c.kind==="meteorite"))kinds.push("meteorite-cargo");
  if(sites.some(s=>s.kind==="research-station"))kinds.push("research-badge");
  if(sites.some(s=>s.kind==="research-station"&&s.crews?.length))kinds.push("assigned-crew");
  if(cargo.some(c=>c.kind==="prototype"))kinds.push("prototype-cargo");
  for(const [key,mission] of Object.entries(d.missions??{}))if(mission.positions.some(n=>n>0))kinds.push("progress-"+key);
  if(d.pirate?.owner!=null)kinds.push("active-pirate");
  const old=cargoLocations(previous),now=cargoLocations(snapshot);
  if([...now].some(([id,holder])=>old.has(id)&&old.get(id)!==holder))kinds.push("cargo-transfer");
  return kinds;
 }
 for(const spec of discoveryScenarios)for(const seats of spec.seats)for(const mode of spec.modes){
  const config={gameType:"discovery",seats,mode,fair:true,scenarioId:spec.id,mapRevision:spec.mapRevision,rulesetVersion:spec.rulesetVersion};
  // Use the same deterministic Medium stream as the web full-game matrix.
  const rng=seeded(200+seats),botRng=seeded(22+seats),id=["discovery",spec.id,seats,mode].join("-");
  let s=createIsolatedV6(config,rng),mem=emptyTurn(),steps=0,previousActor=s.active;
  const initial=snapshot(s),scenes=[];
  let prior=initial,previousMid=null,mid=null,midEvents=[],best=-1;
  // Collect real transitions from the immutable authoritative game engine,
  // using public committed events, not concept data or hidden holdings.
  const band=seats<=4?"small":"large";
  // Every configuration contributes a meaningful gameplay prefix. The
  // Grand Discovery representative in each band continues until all mission
  // render features are observed; the separate web suite tests full games.
  const extended=spec.id==="grand-discovery"&&[3,6].includes(seats);
  const maxSteps=extended?3200:320;
  while(s.phase!=="finished"&&steps<maxSteps){
    if(s.active!==previousActor){mem=emptyTurn();previousActor=s.active;}
    const actor=decision(s),action=chooseBot(project(s,actor),actor,"Medium",mem,()=>botRng(100000)/100000);
    assert.ok(action,"No legal bot action in "+id+" at "+s.phase);
    const next=step(s,{version:s.version,id:"c"+s.revision,actor,revision:s.revision,action},rng);
    const events=publicEvents(s,next);mem=advance(mem,action);s=next;steps++;
    const current=snapshot(s),kinds=features(current,prior);
    const novel=kinds.filter(k=>!observed.has(band+":"+k));
    for(const e of events)if(e.type.startsWith("discovery")&&!observed.has(band+":"+e.type))novel.push(e.type);
    if(novel.length){
      for(const k of novel){observed.add(band+":"+k);featureKinds.add(k);}
      const d=delta(prior,current);
      scenes.push({features:novel,before:frame(id,2,prior),delta:frame(id,3,{...current,view:d.view},events.length?[{seq:3,events}]:[],{baseSeq:2,removed:d.removed}),expected:current});
    }
    // Prefer an intermediate movement view with actual pieces, cargo and
    // mission progress for the per-configuration screenshots/geometry.
    const score=(current.view.discovery.movement?12:0)+kinds.length+Object.values(current.view.discovery.missions??{}).reduce((n,m)=>n+m.positions.reduce((a,b)=>a+b,0),0);
    if(steps>=15&&s.phase!=="finished"&&score>best){best=score;previousMid=prior;mid=current;midEvents=events;}
    prior=current;
    if(extended&&steps>=320&&requiredFeatures.every(k=>observed.has(band+":"+k))&&(band!=="large"||observed.has(band+":paired-movement")))break;
  }
  assert.ok(mid,"No gameplay-derived intermediate snapshot for "+id);
  const d=delta(previousMid,mid),payload={id,config:initial.view.config,initial:frame(id,1,initial),before:frame(id,2,previousMid),delta:frame(id,3,{...mid,view:d.view},midEvents.length?[{seq:3,events:midEvents}]:[],{baseSeq:2,removed:d.removed}),expected:mid,steps,scenes};
  const bytes=Buffer.from(JSON.stringify(payload));
  manifest.push({id,profileId:initial.view.config.profileId,version:initial.view.version,seats,mode,sha256:createHash("sha256").update(bytes).digest("hex"),steps});
  all.push(payload);
  console.log("Discovery public fixture",id,"steps",steps,"scenes",scenes.length);
 }
 assert.ok(manifest.length>=legacyCount+28,"Discovery matrix incomplete");
 console.log("Discovery representative features:",[...featureKinds].sort().join(", "));
 // Every exported scene is a real committed transition. Require observed
 // core and all mission-family public render states, not merely an opening.
 for(const band of ["small","large"])for(const k of requiredFeatures)
   assert.ok(observed.has(band+":"+k),"No gameplay-derived Discovery fixture for "+band+" "+k);
 assert.ok(observed.has("large:paired-movement"),"No paired movement public fixture");
}

const body=JSON.stringify({protocol:1,upstream:revision,fixtures:all});
writeFileSync(resolve(out,'public-fixtures.json.gz'),gzipSync(body,{level:9,mtime:0}));writeFileSync(resolve(out,'manifest.json'),JSON.stringify({upstream:revision,fixtures:manifest},null,2)+'\n');
for(let n=0;n<Math.ceil(all.length/18);n++)writeFileSync(resolve(out,'public-fixtures-'+(n+1)+'.json.gz'),gzipSync(JSON.stringify(all.slice(n*18,(n+1)*18)),{level:9,mtime:0}));
console.log('PASS',manifest.length,'synthetic configuration fixtures',Buffer.byteLength(body),'uncompressed bytes');
