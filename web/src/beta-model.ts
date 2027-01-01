import * as T from 'three'
import {mergeGeometries} from 'three/examples/jsm/utils/BufferGeometryUtils.js'
import type {RigAppearance} from './world-rig'

type Point=[number,number,number]
type Knot=[number,number,number,number]
type Node=T.Object3D
const V=T.Vector3,pi=Math.PI
const clamp=(t:number)=>Math.max(0,Math.min(1,t))
function group(parent:Node,x=0,y=0,z=0){
 const node=new T.Group();node.position.set(x,y,z);parent.add(node);return node
}
function paint(color:string,shine=15,spec=0x18131e){
 return new T.MeshPhongMaterial({color,specular:spec,shininess:shine,side:T.DoubleSide})
}
type Mat=T.Material
function mesh(parent:Node,geometry:T.BufferGeometry,material:Mat,x=0,y=0,z=0){
 const node=new T.Mesh(geometry,material)
 node.position.set(x,y,z);parent.add(node);return node
}
function ball(parent:Node,m:Mat,x:number,y:number,z:number,a:number,b=a,c=a){
 const detail=a>70?48:a>18?24:14
 const obj=mesh(parent,new T.SphereGeometry(1,detail,detail*2/3|0),m,x,y,z)
 obj.scale.set(a,b,c);return obj
}
// Smooth variable-section sweep. Parallel transport prevents twists at elbows and hair tips.
function sweep(parent:Node,m:Mat,points:Knot[],depth=1,sides=12){
 const path=new T.CatmullRomCurve3(points.map(([x,y,z])=>new V(x,y,z)),false,'catmullrom',.45)
 const widths=new T.CatmullRomCurve3(points.map((p,i)=>new V(i,p[3],0)),false,'catmullrom',.45)
 const n=(points.length-1)*5, vertices:number[]=[], indices:number[]=[]
 let axis=new V(0,0,1)
 for(let i=0;i<=n;i++){
  const t=i/n,center=path.getPoint(t),tangent=path.getTangent(t)
  if(Math.abs(tangent.dot(axis))>.999)axis.set(0,1,0)
  const side=new V().crossVectors(tangent,axis).normalize()
  axis=new V().crossVectors(side,tangent).normalize()
  const r=Math.max(.02,widths.getPoint(t).y)
  for(let j=0;j<sides;j++){
   const a=j*2*pi/sides
   vertices.push(...center.clone().addScaledVector(side,r*Math.cos(a)).addScaledVector(axis,r*depth*Math.sin(a)).toArray())
   const k=i*sides+j,l=i*sides+(j+1)%sides
   if(i)indices.push(k-sides,k,l,l,l-sides,k-sides)
  }
 }
 const geo=new T.BufferGeometry()
 geo.setAttribute('position',new T.Float32BufferAttribute(vertices,3))
 geo.setIndex(indices);geo.computeVertexNormals()
 return mesh(parent,geo,m)
}
// Garment profiles run from hem to collar.
function form(p:Node,m:Mat,rows:number[][],depth:number,x=0,z=0){
 const curve=new T.SplineCurve(rows.map(([y,r])=>new T.Vector2(r,y)))
 const node=mesh(p,new T.LatheGeometry(curve.getPoints(rows.length*4),40),m,x,0,z)
 node.scale.z=depth
 return node
}
function band(p:Node,m:Mat,x:number,y:number,z:number,r:number,w:number,depth=1){
 const b=mesh(p,new T.TorusGeometry(r,w,8,44),m,x,y,z)
 b.rotation.x=pi/2;b.scale.y=depth;return b
}
// Bake rigid parts sharing a material in their joint's local frame.
function batch(node:Node){
 const buckets=new Map<Mat,T.Mesh[]>()
 for(const c of node.children){
  if(!(c instanceof T.Mesh)){batch(c);continue}
  if(c.material.transparent)continue
  if(!buckets.has(c.material))buckets.set(c.material,[])
  buckets.get(c.material)!.push(c)
 }
 for(const [mat,parts] of buckets){
  if(parts.length<2)continue
  const geos=parts.map(part=>{
   part.updateMatrix();const g=part.geometry;g.applyMatrix4(part.matrix);g.deleteAttribute('uv');return g
  })
  const joined=mergeGeometries(geos)
  if(joined){node.remove(...parts);mesh(node,joined,mat);geos.forEach(g=>g.dispose())}
 }
}
function blush(){
 const surface=document.createElement('canvas');surface.width=surface.height=64
 const c=surface.getContext('2d')!,g=c.createRadialGradient(32,32,1,32,32,32)
 g.addColorStop(0,'#ff496e61');g.addColorStop(1,'#fb487500');c.fillStyle=g;c.fillRect(0,0,64,64)
 const map=new T.CanvasTexture(surface);map.colorSpace=T.SRGBColorSpace
 return new T.MeshBasicMaterial({map,transparent:true,depthWrite:false})
}
export function player(v:RigAppearance,mirror:boolean,duel:boolean){
 const scene=new T.Scene(),root=group(scene),body=group(root,0,224),face=group(body,0,242,1)
 const style=v.hairstyle
 const skin=paint(v.skin,14,0x170b0a),hair=paint(v.hair,23,0x503c48),kit=paint(v.kit,19,0x1b1935)
 const navy=paint('#201d46'),ink=paint('#100a21',38,0x433745),lime=paint('#dfff07'),white=paint('#f5f4ff'),rubber=paint('#b5b4d2')
 const lip=paint('#71202d'),rose=blush(),shadow=paint(new T.Color(v.skin).multiplyScalar(.64).getStyle())
 const sheen=paint('#454162',18,0x434563)
 const sky=new T.HemisphereLight(0xffe6f4,0xffc7ea,1.22)
 scene.add(sky)
 function light(color:number,power:number,x:number,y:number,z:number){
  const light=new T.DirectionalLight(color,power);light.position.set(x,y,z);scene.add(light)
 }
 light(0xffe6ce,2.25,-3,6,7);light(0x91eaff,6.1,4,3,-5);light(0xf087ff,5.2,-4,2,-6)
 // Athletic stance, with bent knees, ribbed socks and layered court shoes.
 for(const d of [-1,1]){
  const x=d*100
  sweep(root,skin,[[d*47,206,0,26],[d*63,173,2,30],[d*82,126,7,23],[d*91,98,4,22],[d*94,84,1,16],[x,54,0,14]],1,20)
  const sock=group(root,d*98,61,1);sock.rotation.z=d*.23
  form(sock,white,[[-28,20],[0,21],[26,26],[34,27],[38,27],[39,20]],1)
  for(const height of [16,25])band(sock,kit,0,height,0,height===16?24:26,2)
  const shoe=group(root,x,0,1);shoe.rotation.y=d*.63
  ball(shoe,rubber,0,15,12,34,11,53);ball(shoe,white,0,22,12,34,12,53)
  ball(shoe,white,0,32,6,30,19,46);ball(shoe,white,0,29,39,31,14,28)
  ball(shoe,kit,0,40,9,29,9,27)
  ball(shoe,white,0,45,20,20,12,23)
  for(let i=0;i<3;i++)sweep(shoe,white,[[-15,47-3*i,32+i*6,2],[0,56-4*i,31+i*6,3],[15,47-3*i,32+i*6,2]])
  const leg=group(root,d*46,218);leg.rotation.z=d*.31
  form(leg,navy,[[-40,27],[-39,41],[-35,44],[5,40],[26,29]],1.03)
  band(leg,navy,0,-34,0,44,1)
 }
 ball(root,navy,0,222,0,72,30,42)
 // Shirt and contrasting piping follow the same surface profile.
 const shirt=[[-1,71],[2,77],[11,73],[44,56],[81,65],[110,74],[126,65],[138,38],[140,25]]
 form(body,kit,shirt,.64)
 band(body,kit,0,6,0,75,2,.64)
 sweep(body,lime,[[36,138,10,2],[53,122,29,2.8],[58,101,28,2.7],[45,78,30,2.6],[30,53,32,2.4],[32,28,35,2.6],[51,3,37,3]])
 form(body,skin,[[124,18],[139,21],[175,22]],1)
 band(body,lime,0,139,0,31,3.8,.89).rotation.x+=.12
 const badge=group(body,25,106,45);badge.rotation.y=.23;badge.rotation.x=-.07;badge.rotation.z=.04
 if(mirror)badge.scale.x=-1
 const mark=new T.Shape()
 mark.moveTo(-14,-14);mark.lineTo(-8,9);mark.quadraticCurveTo(-7,13,-2,13);mark.lineTo(9,13)
 mark.bezierCurveTo(20,12,12,-4,6,-4);mark.lineTo(-3,-4);mark.lineTo(-6,-14);mark.closePath()
 mesh(badge,new T.ExtrudeGeometry(mark,{depth:.8,bevelThickness:.3,bevelSize:.3,bevelSegments:2}),white)
 for(let i=0;i<9;i++)ball(badge,navy,-2+i%3*3.1-Math.floor(i/3)*.65,8-Math.floor(i/3)*3,1.3,1)
 ball(badge,navy,11,11,2,5.9,5.9,1.2);ball(badge,lime,11,11,3,4.7,4.7,1)
 sweep(badge,ink,[[8,7.6,4,.45],[11,11,4.1,.55],[14,14.4,4,.43]])
 // Shoulders. The grip, fingers, strap and bat share one wrist transform.
 for(const d of [-1,1]){
  const sleeve=group(body,d*64,114);sleeve.rotation.z=d*.89
  form(sleeve,kit,[[-34,22],[-32,26],[-27,26],[0,29],[17,22],[22,9],[23,0]],1.04)
  band(sleeve,kit,0,-29,0,26,1.7)
 }
 sweep(body,skin,[[72,113,0,20],[103,91,4,21],[127,68,16,19],[109,45,32,17],[75,20,47,14]],1,20)
 ball(body,skin,69,21,48,21,15,14)
 for(let i=0;i<3;i++)ball(body,skin,58+i*3,29-i*8,57,14,5.8,6).rotation.z=-.22
 const arm=group(body,-75,103,0)
 sweep(arm,skin,[[1,4,0,20],[-13,-30,3,19],[-23,-51,12,18],[-40,-52,25,17],[-73,-37,43,14]],1,20)
 const wrist=group(arm,-75,-37,43)
 ball(wrist,skin,0,0,0,19,21,15)
 const bat=group(wrist,-4,0,8)
 const blade=new T.Shape()
 blade.absellipse(0,114,52,60,0,pi*2,false,0)
 for(let y=-4;y<=4;y++)for(let x=-3;x<=3;x++)if(x*x/14+y*y/21<1){
  const hole=new T.Path();hole.absarc(x*11,114+y*11,3.7,0,pi*2,true);blade.holes.push(hole)
 }
 mesh(bat,new T.ExtrudeGeometry(blade,{depth:9,curveSegments:8,bevelSegments:2,bevelSize:1,bevelThickness:1}),navy,0,0,-5)
 const edge=mesh(bat,new T.TorusGeometry(53,3.5,10,56),sheen,0,114,0);edge.scale.y=1.14
 for(const d of [-1,1]){
  sweep(bat,ink,[[0,18,0,6],[d*8,33,0,7],[d*40,74,0,7]])
  sweep(bat,lime,[[d*2,24,7,1],[d*9,34,7,3],[d*33,65,7,2]])
 }
 form(bat,white,[[-30,10],[-27,12],[23,11],[26,10]],1)
 for(let i=0;i<6;i++)band(bat,rubber,0,i*9-24,0,11,.6)
 sweep(bat,ink,[[0,-26,0,2],[-12,-59,0,3],[-8,-75,1,3],[3,-65,0,3],[0,-26,0,2]])
 for(let j=0;j<4;j++)ball(wrist,skin,-9,12-j*8,18,12-j*.6,5.8,6)
 ball(wrist,skin,9,13,16,10,7,7).rotation.z=.22
 // Head, expressive eyes and brows, recessed cheeks.
 const head=ball(face,skin,0,0,0,101,97,91)
 const pos=head.geometry.getAttribute('position')
 for(let i=0;i<pos.count;i++){
  const y=pos.getY(i)
  pos.setX(i,pos.getX(i)*(1+.035*y))
 }
 head.geometry.computeVertexNormals()
 const eyes:T.Group[]=[]
 for(const d of [-1,1]){
  ball(face,skin,d*96,-27,-3,17,22,14)
  ball(face,shadow,d*101,-27,9,8,12,4)
  const eye=group(face,d*43,-8,81);eye.rotation.y=d*.39;eyes.push(eye)
  ball(eye,ink,0,0,0,9,15,5)
  ball(eye,white,-2,6,4,1.8)
  if(['Long','Bun','Bob','Ponytail'].includes(style))sweep(eye,ink,[[d*6,6,0,2],[d*12,6,1,1.8],[d*16,10,0,.1]])
  sweep(face,ink,[[d*24,15,86,2],[d*30,17,86,4.5],[d*51,27,76,4],[d*64,22,67,.3]])
  const cheek=mesh(face,new T.PlaneGeometry(61,46),rose,d*56,-30,73)
  cheek.rotation.order='YXZ';cheek.rotation.y=d*.56;cheek.rotation.x=.29
 }
 ball(face,skin,0,-23,85,6,5.2,5)
 sweep(face,lip,[[-16,-42,81,.8],[-6,-45,81,1.9],[10,-43,81,2.2],[23,-35,82,1.5],[24,-34,81,.2]])
 // Sculpted locks and loose side strands.
 const tails:T.Group[]=[]
 if(style!=='Bald'){
  ball(face,hair,0,23,-23,108,90,90)
  for(const d of [-1,1])ball(face,hair,d*90,14,-4,22,42,45)
 }
 if(style==='Bun'||style==='Ponytail'){
  const tie=group(face,51,83,-40);tails.push(tie)
  if(style==='Bun'){
   ball(tie,hair,7,22,-5,61,55,50)
   for(let j=-2;j<=2;j++){
    const x=j*20
    sweep(tie,hair,[[x-21,6,34,11],[x-11,49,46-j*j*5,20],[x+14,69-j*j*5,7,19],[x+28,44,-33,17],[x+24,9,-35,8]],1,16)
   }
  }else{
   for(let j=-1;j<=1;j++)sweep(tie,hair,[[0,0,0,12],[57+j*9,16,j*16,25],[84+j*12,-23,j*18,25],[96+j*11,-106,j*16,23],[124+j*9,-171,8,15],[158,-172,10,.2]],1,18)
  }
 }
 if(style==='Long'||style==='Bob'){
  const length=style==='Long'?165:79
  for(let j=-4;j<=4;j++){
   const x=j*24
   sweep(face,hair,[[x*.8,55,-32,23],[x,3,-65+Math.abs(j)*13,26],[x*1.1,-length*.77,-58+Math.abs(j)*10,29],[x*1.24,-length,-44,22],[x*1.37,-length+4,-28,.5]])
  }
 }
 if(['Bun','Ponytail','Long','Bob'].includes(style)){
  for(const d of [-1,1]){
   for(let j=0;j<3;j++){
    sweep(face,hair,[[0,72,65-j*19,8],[d*29,84+j*6,62-j*17,21],[d*69,60+j*6,58-j*14,22],[d*100,22+j*6,25-j*12,15],[d*93,-15,4-j*10,3]],1,18)
   }
   const strand=group(face,d*86,28,43);tails.push(strand)
   sweep(strand,hair,[[0,0,0,7],[d*5,-28,14,7],[d*18,-55,24,6],[d*12,-83,21,5],[d*1,-109,24,3],[d*10,-120,21,.2]],1,16)
  }
  sweep(face,hair,[[-2,68,67,2],[-25,89,71,14],[-58,75,72,20],[-89,36,64,22],[-119,5,49,15],[-115,-25,38,10],[-100,-38,30,.2]],.9,20)
 }else if(style==='Curly'){
  for(let i=0;i<28;i++){
   const a=i%14*pi/13
   ball(face,hair,Math.cos(a)*(i<14?99:77),17+Math.sin(a)*(i<14?84:57)+(i%3)*5,i<14?28:61,19+i%4*2)
  }
 }else if(style==='Short'){
  for(let i=0;i<4;i++)sweep(face,hair,[[-94,22,30,8],[-59,78+i*6,49-i*17,20],[3,69+i*11,72-i*19,24],[67,79+i*7,53-i*14,22],[97,109,27,1]],1,18)
 }else if(style==='Cap'){
  const cap=mesh(face,new T.SphereGeometry(1,48,22,0,2*pi,0,pi*.49),kit,0,37,0)
  cap.scale.set(117,92,112)
  ball(face,kit,0,130,0,10,5,10)
  ball(face,kit,0,37,89,106,8,63)
  band(face,kit,0,41,0,115,3,.97)
 }
 batch(root)
 return {scene,pose(time:number,emote:number,kind:number,turn:number){
  const t=time,phase=clamp(emote),power=Math.sin(phase*pi)**2
  const salute=kind%2?power:0,hop=kind%2?0:power
  root.rotation.y=-.12+turn
  root.position.y=hop*16
  body.rotation.z=.025+.016*Math.sin(t*2)+salute*.045
  body.position.y=224+1.6*Math.sin(t*2)
  face.rotation.set(.04+hop*.16+.024*Math.sin(t*1.8),-.13+.055*Math.sin(t*1.23)+salute*.23,duel?-.05:.15+.044*Math.sin(t*1.3)+salute*.14-hop*.22)
  arm.rotation.z=-.03+.04*Math.sin(t*1.7)-(duel?.26:0)-salute*.64-hop*.25
  wrist.rotation.z=.08+salute*.5+hop*.34+(duel?.23:0)
  bat.rotation.y=.31+Math.sin(t*1.5)*.11+salute*.5
  eyes.forEach((g,i)=>g.scale.y=Math.max(.08,1-Math.pow(Math.max(0,Math.cos(t*1.56)),170)-(i===0?salute*1.6:0)))
  tails.forEach((g,i)=>{g.rotation.z=Math.sin(t*2.6+i)*.059+.16*power;g.rotation.x=Math.sin(t*2+i)*.047})
 }}
}

let renderer:T.WebGLRenderer|undefined
let frame=0,cleanup=0
const jobs=new Set<(now:number)=>void>()
function loop(now:number){
 if(!document.hidden)for(const job of jobs)job(now)
 frame=jobs.size?requestAnimationFrame(loop):0
}
export function attach(el:HTMLCanvasElement,v:RigAppearance,portrait:boolean,action:boolean,live:boolean,ready:()=>void){
 clearTimeout(cleanup)
 if(!renderer){
  renderer=new T.WebGLRenderer({alpha:true,antialias:true,powerPreference:'low-power'})
  renderer.setClearColor(0,0)
 }
 const r=renderer,ctx=el.getContext('2d')!
 const mirror=!!el.closest('.cinematic-side.red,.cs-f.l,.pp-court>div:first-child')
 const model=player(v,mirror,action)
 const cam=new T.OrthographicCamera(-220,220,650,0,1,2300)
 cam.position.z=1200;cam.position.x=portrait?0:action?-35:-24
 const still=matchMedia('(prefers-reduced-motion: reduce)')
 
 let visible=true,dirty=true,last=-100,turn=0,target=0,beat=0,start=-9999,first=true
 const observer=new ResizeObserver(()=>dirty=true)
 observer.observe(el)
 const io=new IntersectionObserver(([entry])=>{visible=entry.isIntersecting;if(visible)dirty=true})
 io.observe(el)
 const emote=()=>{const now=performance.now();if(now-start>700){start=now;beat++;dirty=true}}
 const move=(e:PointerEvent)=>{
  const box=el.getBoundingClientRect()
  target=clamp((e.clientX-box.left)/box.width)*1.25-.625
 }
 const leave=()=>target=0
 if(live){
  el.parentElement?.addEventListener('click',emote)
  el.addEventListener('pointermove',move)
  el.addEventListener('pointerleave',leave)
  el.addEventListener('pointerup',leave)
 }
 const button=el.parentElement
 function draw(now:number){
  const reduced=still.matches||!!el.closest('.beta-still')
  if(!dirty&&(!visible||!live||reduced||now-last<32))return
  const w=el.clientWidth,h=el.clientHeight
  if(!w||!h)return
  const dpr=Math.min(Math.max(1.35,devicePixelRatio||1),2.25,(live?1250:860)/Math.max(w,h))
  const width=Math.round(w*dpr),height=Math.round(h*dpr)
  if(dirty||width!==el.width||height!==el.height){
   el.width=width;el.height=height
   const span=Math.max(portrait?285:action?478:694,(portrait?280:action?438:442)*h/w)
   const center=portrait?485:action?418:342
   cam.top=center+span/2;cam.bottom=center-span/2
   cam.left=-span*w/h/2;cam.right=-cam.left;cam.updateProjectionMatrix()
  }
  turn+=(target-turn)*.17
  model.pose(reduced||!live?1.1:now/1000,reduced?0:(now-start)/1050,beat,reduced?0:turn)
  const sw=r.domElement.width,sh=r.domElement.height
  if(sw<width||sh<height)r.setSize(Math.max(width,sw),Math.max(height,sh),false)
  r.setViewport(0,0,width,height)
  r.setScissor(0,0,width,height);r.setScissorTest(true)
  r.render(model.scene,cam)
  ctx.clearRect(0,0,width,height)
  ctx.drawImage(r.domElement,0,r.domElement.height-height,width,height,0,0,width,height)
  dirty=false;last=now
  if(first){first=false;el.dataset.rendered='true';ready()}
 }
 jobs.add(draw)
 if(!frame)frame=requestAnimationFrame(loop)
 return ()=>{
  jobs.delete(draw);observer.disconnect();io.disconnect()
  button?.removeEventListener('click',emote)
  el.removeEventListener('pointermove',move);el.removeEventListener('pointerleave',leave);el.removeEventListener('pointerup',leave)
  const mats=new Set<T.Material>()
  model.scene.traverse(n=>{if(n instanceof T.Mesh){n.geometry.dispose();mats.add(n.material)}})
  for(const mat of mats){if(mat instanceof T.MeshBasicMaterial)mat.map?.dispose();mat.dispose()}
  if(!jobs.size)cleanup=window.setTimeout(()=>{if(!jobs.size&&renderer){renderer.dispose();renderer.forceContextLoss();renderer=undefined}},16000)
 }
}
