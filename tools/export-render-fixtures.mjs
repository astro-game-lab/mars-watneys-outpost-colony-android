import {readFileSync,writeFileSync} from 'node:fs';
import {gunzipSync} from 'node:zlib';
import {resolve} from 'node:path';
import {pathToFileURL} from 'node:url';
const root=resolve(process.argv[2]), input=resolve(process.argv[3]), output=resolve(process.argv[4]);
const {marauderRoute}=await import(pathToFileURL(resolve(root,'src/map.js')));
const {mission}=await import(pathToFileURL(resolve(root,'src/mission.js')));
const fixtures=Array.from({length:9},(_,i)=>JSON.parse(gunzipSync(readFileSync(resolve(input,`public-fixtures-${i+1}.json.gz`))))).flat();
const result=fixtures.map(f=>{
 const v=f.expected.view,g=v.geometry;
 const graph={...g,vertices:new Map(Object.entries(g.vertices)),edges:new Map(Object.entries(g.edges))};
 const route=v.raid?marauderRoute(graph,v.stations,[4,5].includes(v.version)):null;
 return {id:f.id,route,mission:mission(v)};
});
writeFileSync(output,JSON.stringify(result,null,2)+'\n');
