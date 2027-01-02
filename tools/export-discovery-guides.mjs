// Generate native public instructions and reference costs from the exact
// upstream game rules, never duplicate a client-side legality engine.
import {readFileSync,writeFileSync,mkdirSync,existsSync} from "node:fs";
import {gunzipSync} from "node:zlib";
import {resolve} from "node:path";
import {pathToFileURL} from "node:url";
import assert from "node:assert/strict";
const upstream=resolve(process.argv[2]),input=resolve(process.argv[3]),out=resolve(process.argv[4]);
const manifest=JSON.parse(readFileSync(resolve(input,"manifest.json"),"utf8"));
const fixtures=Array.from({length:Math.ceil(manifest.fixtures.length/18)},(_,i)=>JSON.parse(gunzipSync(readFileSync(resolve(input,`public-fixtures-${i+1}.json.gz`))))).flat();
assert.equal(fixtures.length,manifest.fixtures.length);
if(!fixtures.some(f=>f.expected.view.version===6))process.exit(0);
const {mission}=await import(pathToFileURL(resolve(upstream,"src/mission.js")));
const {RULES6}=await import(pathToFileURL(resolve(upstream,"src/discovery-profiles.js")));
const {costs}=await import(pathToFileURL(resolve(upstream,"src/rules/world.js")));
mkdirSync(out,{recursive:true});
function reference(selected){
 const content=[],index={};
 for(const f of selected){
  const m=mission(f.expected.view);
  assert.ok(m.title&&m.objective&&m.rows?.length,"Missing mission guide "+f.id);
  const signature=JSON.stringify(m);
  let i=content.findIndex(x=>JSON.stringify(x)===signature);
  if(i<0){i=content.length;content.push(m);}
  index[f.id]=i;
 }
 return {index,content};
}
const discoveryReference=reference(fixtures.filter(f=>f.expected.view.version===6));
if(process.argv[5]){
 const legacyReference=reference(fixtures.filter(f=>f.expected.view.version!==6));
 writeFileSync(resolve(process.argv[5]),JSON.stringify(legacyReference)+"\n");
}
writeFileSync(resolve(out,"costs.json"),JSON.stringify({build:{road:costs.road,habitat:costs.habitat,base:costs.base,...RULES6.cost,boost:{O:1}},movement: RULES6.movement,credits: RULES6.credits},null,2)+"\n");
writeFileSync(resolve(out,"instructions.json"),JSON.stringify(discoveryReference,null,2)+"\n");
