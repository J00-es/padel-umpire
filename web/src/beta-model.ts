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
 const m=new T.MeshPhongMaterial({color,specular:spec,shininess:shine,side:T.DoubleSide})
 m.onBeforeCompile=shader=>{
  shader.fragmentShader=shader.fragmentShader.replace('#include <opaque_fragment>',`
   float edge=pow(1.-clamp(dot(normal,normalize(vViewPosition)),0.,1.),3.);
   vec3 tint=mix(vec3(1.,.21,.91),vec3(.09,.79,1.),smoothstep(-.35,.68,normal.x));
   outgoingLight=outgoingLight*vec3(.98,.96,1.)+tint*edge*(.21+.32*max(0.,normal.y));
   #include <opaque_fragment>`)
 }
 return m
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
 const scene=new T.Scene(),root=group(scene),body=group(root,0,224),face=group(body,-16,235,1)
 face.scale.set(.90,.85,.89)
 const style=v.hairstyle
 const skin=paint(v.skin,17,0x352321),hair=paint(new T.Color(v.hair).multiplyScalar(.50).getStyle(),21,0x6a4956),kit=paint(v.kit.toLowerCase()==='#2f8bff'?'#254dd2':v.kit,20,0x302a55)
 const navy=paint('#201d46'),ink=paint('#100a21',38,0x433745),lime=paint('#dfff07'),white=paint('#f5f4ff'),rubber=paint('#b5b4d2')
 const lip=paint('#a33c46'),rose=blush(),shadow=paint(new T.Color(v.skin).multiplyScalar(.64).getStyle())
 const sheen=paint('#454162',18,0x434563)
 const sky=new T.HemisphereLight(0xfff0f8,0xffbbd8,1.13)
 scene.add(sky)
 function light(color:number,power:number,x:number,y:number,z:number){
  const light=new T.DirectionalLight(color,power);light.position.set(x,y,z);scene.add(light)
 }
 light(0xffe6ea,2.70,2,2,7);light(0x54ddff,7.6,4,2,-6);light(0xfb8dff,7.1,-4,2,-6)
 // Athletic stance, with bent knees, ribbed socks and layered court shoes.
 for(const d of [-1,1]){
  const x=d<0?-137:86
  sweep(root,skin,[[d*39-6,282,0,30],[d*47-6,244,1,35],[d*59-9,207,3,36],[d*76-16,159,9,27],[d*80-17,143,10,27],[d*85-18,124,7,28],[d*98-21,91,2,21],[x,50,0,17]],1,24)
  const sock=group(root,d*105-23,76,1);sock.rotation.z=d<0?-.38:.18
  form(sock,white,[[-38,23],[0,26],[26,29],[34,30],[38,30],[39,19]],1)
  for(const height of [16,28])band(sock,kit,0,height,0,height===16?28:29,3)
  const shoe=group(root,x,0,1);shoe.rotation.y=d<0?-.57:.39;shoe.scale.set(1.22,1.40,1.30)
  ball(shoe,rubber,0,14,12,35,11,54);ball(shoe,white,0,22,12,34,12,53)
  ball(shoe,white,0,32,6,30,19,46);ball(shoe,white,0,29,39,31,14,28)
  ball(shoe,kit,0,40,9,29,9,27)
  for(const side of [-1,1]){
   sweep(shoe,rubber,[[side*22,23,-19,3],[side*31,24,5,3],[side*26,36,24,2],[side*20,42,29,1]])
   sweep(shoe,white,[[side*23,26,-20,4],[side*30,33,1,4],[side*22,47,22,3]])
  }
  ball(shoe,lime,0,11,64,10,2,2)
  ball(shoe,white,0,45,20,20,12,23)
  for(let i=0;i<3;i++)sweep(shoe,white,[[-15,47-3*i,32+i*6,2],[0,56-4*i,31+i*6,3],[15,47-3*i,32+i*6,2]])
  const leg=group(root,d*37-6,282);leg.rotation.z=d<0?-.44:.21
  form(leg,navy,[[-42,30],[-41,46],[-37,48],[4,43],[22,33]],1.03)
  band(leg,navy,0,-37,0,48,1.5)
 }
 ball(root,navy,-6,288,0,73,28,44)
 // Shirt and contrasting piping follow the same surface profile.
 const shirt=[[-1,71],[2,77],[11,73],[44,56],[81,65],[110,74],[126,65],[138,38],[140,25]]
 const cloth=form(body,kit,shirt,.64)
 const fabric=cloth.geometry.getAttribute("position")
 for(let i=0;i<fabric.count;i++){
  const x=fabric.getX(i),y=fabric.getY(i),z=fabric.getZ(i)
  const fold=Math.sin(.16*y-.17*x)*Math.exp(-((y-39)**2)/720)*1.6
  fabric.setXYZ(i,x+fold*.38,y+x*.12,z+Math.sign(z)*fold)
 }
 cloth.geometry.computeVertexNormals()
 const hem=band(body,kit,0,6,0,75,2,.64);hem.rotation.order="ZXY"
 hem.rotation.z=.12
 sweep(body,lime,[[36,142,10,2],[53,128,29,2.8],[58,108,28,2.7],[45,83,33,2.6],[30,57,34,2.4],[32,32,38,2.6],[51,10,37,3]])
 form(body,skin,[[124,18],[139,21],[179,22]],1)
 band(body,lime,0,139,0,31,3.8,.89).rotation.x+=.12
 const badge=group(body,23,109,45);badge.rotation.y=.23;badge.rotation.x=-.07;badge.rotation.z=.04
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
  const sleeve=group(body,d*65,112+d*12);sleeve.rotation.z=d*.89
  form(sleeve,kit,[[-38,24],[-35,30],[-27,30],[0,32],[17,25],[24,9],[25,0]],1.04)
  band(sleeve,kit,0,-33,0,30,1.7)
 }
 sweep(body,skin,[[72,121,0,18],[106,112,4,20],[127,98,16,19],[109,67,32,18],[72,27,47,14]],1,20)
 ball(body,skin,67,25,48,21,15,14)
 for(let i=0;i<3;i++)ball(body,skin,56+i*3,34-i*8,57,14,5.8,6).rotation.z=-.22
 const arm=group(body,-75,96,0)
 sweep(arm,skin,[[1,4,0,20],[-12,-30,3,19],[-22,-57,12,18],[-46,-54,25,17],[-89,-35,43,14]],1,20)
 const wrist=group(arm,-89,-35,43)
 ball(wrist,skin,0,0,0,19,21,15)
 const bat=group(wrist,-4,0,8)
 const blade=new T.Shape()
 blade.absellipse(0,114,52,60,0,pi*2,false,0)
 for(let y=-4;y<=4;y++)for(let x=-3;x<=3;x++)if(x*x/14+y*y/21<1){
  const hole=new T.Path();hole.absarc(x*11,114+y*11,4.5,0,pi*2,true);blade.holes.push(hole)
 }
 mesh(bat,new T.ExtrudeGeometry(blade,{depth:9,curveSegments:8,bevelSegments:2,bevelSize:1,bevelThickness:1}),paint('#494158',13,0x484350),0,0,-5)
 ball(bat,new T.MeshBasicMaterial({color:0x110b24}),0,114,-7,51,59,1)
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
  pos.setX(i,pos.getX(i)*(1-.052*y))
 }
 head.geometry.computeVertexNormals()
 const eyes:T.Group[]=[]
 for(const d of [-1,1]){
  ball(face,skin,d*96,-27,-3,17,22,14)
  ball(face,shadow,d*101,-27,9,8,12,4)
  const eye=group(face,d*44,-5,81);eye.rotation.y=d*.39;eyes.push(eye)
  ball(eye,ink,0,0,0,9.5,17,5)
  ball(eye,white,-2,6,4,1.8)
  if(['Long','Bun','Bob','Ponytail'].includes(style))sweep(eye,ink,[[d*4,11,0,2],[d*12,10,1,2.3],[d*19,3,1,2],[d*23,8,1,.1]])
  sweep(face,paint('#341d2a'),d<0&&!duel?[[-20,18,88,2],[-25,18,88,4],[-50,27,77,4.3],[-66,20,66,.4]]:[[d*24,21,86,2],[d*30,24,86,4.5],[d*52,37,74,4],[d*67,26,65,.3]])
  const cheek=mesh(face,new T.PlaneGeometry(61,46),rose,d*56,-30,73)
  cheek.rotation.order='YXZ';cheek.rotation.y=d*.56;cheek.rotation.x=.29
 }
 ball(face,paint(new T.Color(v.skin).multiply(new T.Color(1,.74,.72)).getStyle()),0,-21,86,8,6,6)
 sweep(face,lip,[[-21,-42,81,.4],[-6,-45,81,1.7],[10,-44,81,2.1],[22,-37,82,1.6],[23,-35,81,.4]])
 // Sculpted locks and loose side strands.
 const tails:T.Group[]=[]
 if(style!=='Bald'){
  ball(face,hair,0,23,-23,108,90,90)
  for(const d of [-1,1])ball(face,hair,d*90,14,-4,22,42,45)
 }
 if(style==='Bun'||style==='Ponytail'){
  const tie=group(face,57,83,-40);tails.push(tie)
  if(style==='Bun'){
   tie.rotation.y=.55;tie.rotation.x=.25;tie.scale.set(1.10,1.04,1.1);ball(tie,hair,8,21,-4,77,63,61)
   for(let j=-2;j<=2;j++){
    const x=j*23
    sweep(tie,hair,[[x-26,-9,34,5],[x-19,28,55-j*j*5,17],[x,61-j*j*5,41,20],[x+26,61-j*j*5,8,20],[x+38,30-j*j*5,-17,18],[x+30,-14,-30,4]],1,24)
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
    sweep(face,hair,[[0,72,65-j*19,14],[d*29,90+j*5,62-j*17,18],[d*69,67+j*6,58-j*14,21],[d*107,23+j*6,38-j*12,16],[d*93,-15,4-j*10,3]],1,18)
   }
   const strand=group(face,d*94,28,63);tails.push(strand)
   sweep(strand,hair,[[0,0,0,7],[d*5,-28,14,7],[d*18,-55,27,6],[d*10,-83,33,6],[d*3,-108,34,4],[d*11,-123,32,.2]],1,16)
  }
  sweep(face,hair,[[4,72,68,4],[-25,94,71,16],[-58,88,72,22],[-92,42,64,24],[-126,11,52,19],[-125,-18,45,13],[-106,-38,43,.2]],.9,20)
 }else if(style==='Curly'){
  for(let i=0;i<28;i++){
   const a=i%14*pi/13
   ball(face,hair,Math.cos(a)*(i<14?99:77),17+Math.sin(a)*(i<14?84:57)+(i%3)*5,i<14?28:61,19+i%4*2)
  }
 }else if(style==='Short'){
  ball(face,hair,0,45,2,106,75,95)
  for(let i=0;i<4;i++)sweep(face,hair,[[-94,22,30,8],[-59,78+i*6,49-i*17,20],[3,69+i*11,72-i*19,24],[67,79+i*7,53-i*14,22],[97,109,27,1]],1,18)
 }else if(style==='Buzz cut'){
  const buzz=mesh(face,new T.SphereGeometry(1,48,20,0,2*pi,0,pi*.42),hair,0,3,0)
  buzz.scale.set(106,102,97)
 }else if(style==='Cap'){
  const cap=mesh(face,new T.SphereGeometry(1,48,22,0,2*pi,0,pi*.49),kit,0,37,0)
  cap.scale.set(117,92,112)
  ball(face,kit,0,130,0,10,5,10)
  ball(face,kit,-9,34,103,116,10,71).rotation.x=.045
  band(face,kit,0,41,0,115,3,.97)
 }
 batch(root)
 return {scene,pose(time:number,emote:number,kind:number,turn:number){
  const t=time,phase=clamp(emote),power=Math.sin(phase*pi)**2
  const salute=kind%2?power:0,hop=kind%2?0:power
  root.rotation.y=-.12+turn
  root.position.y=hop*16
  body.rotation.z=-.135+.016*Math.sin(t*2)+salute*.045
  body.position.x=-6;body.position.y=292+1.6*Math.sin(t*2)
  face.rotation.set(.04+hop*.16+.024*Math.sin(t*1.8),-.16+.055*Math.sin(t*1.23)+salute*.23,duel?-.05:.47+.044*Math.sin(t*1.3)+salute*.14-hop*.22)
  arm.rotation.z=-.03+.04*Math.sin(t*1.7)-(duel?.26:0)-salute*.64-hop*.25
  wrist.rotation.z=.27+salute*.5+hop*.34+(duel?.23:0)
  bat.scale.set(1.25,1.14,1.14);bat.rotation.y=.15+Math.sin(t*1.5)*.11+salute*.5
  eyes.forEach((g,i)=>g.scale.y=Math.max(.08,1-Math.pow(Math.max(0,Math.cos(t*1.56+2)),170)-(i===0?salute*1.6:0)))
  tails.forEach((g,i)=>{g.rotation.z=Math.sin(t*2.6+i)*.059+.16*power;g.rotation.x=(i===0&&style==="Bun"?.25:0)+Math.sin(t*2+i)*.047})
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
 cam.position.z=1200;cam.position.x=portrait?0:action?-31:-24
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
   const span=Math.max(portrait?269:action?532:739,(portrait?280:action?486:493)*h/w)
   const center=portrait?546:action?461:363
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
