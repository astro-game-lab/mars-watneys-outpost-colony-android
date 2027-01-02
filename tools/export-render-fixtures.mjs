import {readFileSync,writeFileSync} from 'node:fs';
import {gunzipSync} from 'node:zlib';
import {resolve} from 'node:path';
import {pathToFileURL} from 'node:url';
const root=resolve(process.argv[2]), input=resolve(process.argv[3]), output=resolve(process.argv[4]);
const {marauderRoute}=await import(pathToFileURL(resolve(root,'src/map.js')));
const {mission}=await import(pathToFileURL(resolve(root,'src/mission.js')));
const manifest=JSON.parse(readFileSync(resolve(input,"manifest.json"),"utf8"));
const fixtures=Array.from({length:Math.ceil(manifest.fixtures.length/18)},(_,i)=>JSON.parse(gunzipSync(readFileSync(resolve(input,`public-fixtures-${i+1}.json.gz`))))).flat();
const discovery=fixtures.some(f=>f.expected.view.version===6)?await import(pathToFileURL(resolve(root,"src/discovery-render.js"))):null;
const result=fixtures.map(f=>{
 const v=f.expected.view,g=v.geometry;
 const graph={...g,vertices:new Map(Object.entries(g.vertices)),edges:new Map(Object.entries(g.edges))};
 const route=v.raid?marauderRoute(graph,v.stations,[4,5,6].includes(v.version)):null;
 function discoveryReference(view){
  if(view.version!==6||!discovery)return null;
  const g=view.geometry,graph={...g,vertices:new Map(Object.entries(g.vertices)),edges:new Map(Object.entries(g.edges))};
  const coords=p=>[(p.x-(g.bounds.x[0]+g.bounds.x[1])/2)*45*Math.sqrt(3),(p.y-(g.bounds.y[0]+g.bounds.y[1])/2)*45];
  // Match the live SVG renderer's fixed guide anchors (not movable art).
  const x=[...graph.vertices.values()].map(p=>coords(p)[0]);
  for(const site of view.discoveryGeometry?.surveySites??[]){
   const [sx,sy]=site.center;x.push(coords({x:sx-1,y:sy})[0],coords({x:sx+1,y:sy})[0]);
  }
  const route=view.raid?marauderRoute(graph,view.stations,true):null;
  for(const [rx,ry] of route?.stops??[]){const p=coords({x:rx,y:ry})[0];x.push(p-28,p+28);}
  const guideEnvelope={left:Math.min(...x)-42,right:Math.max(...x)+42};
  return {...discovery.discoveryPieceLayout(view,graph,coords,guideEnvelope),guideEnvelope};
 }
 const discoveryRef=discoveryReference(v);
 return {id:f.id,route,mission:mission(v),...(discoveryRef?{discovery:discoveryRef,scenes:(f.scenes??[]).map(scene=>({features:scene.features,layout:discoveryReference(scene.expected.view)}))}:{})};
});
writeFileSync(output,JSON.stringify(result,null,2)+'\n');
