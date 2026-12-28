// Original complete HD art, with material masks in the coordinates of each
// authored illustration. Nothing is assembled from limbs, hair or accessories.
export type ArtId = 'bun'|'bob'|'long'|'curly'|'short'|'pony'|'buzz'|'bald'|'cap-dark'|'cap-fair'|'kim'|'lily'|'pere'|'irina'|'paula'|'vicente'
type RGB = [number,number,number]
type HairKind = 'brown'|'ginger'|'purple'|'black'|'none'
type Point = [number,number]
type Art = {file:string;col:number;cols:number;skin:string;hair:string;skinRef:RGB;hairRef:RGB;hairKind:HairKind;zone:Point[];dark?:boolean;cap?:boolean}
const P=(s:string):Point[]=>s.split(' ').map(p=>p.split(',').map(Number) as Point)
const fair='#F6C39D',tan='#DA9A73',deep='#B77750',brown='#5A3A2A',ginger='#E78F36',purple='#2F2445',black='#2B2525'
export const ART:Record<ArtId,Art>={
 bun:{file:'hd-bun.webp',col:0,cols:1,skin:fair,hair:brown,skinRef:[252,173,118],hairRef:[134,87,74],hairKind:'brown',zone:P('0,0 72,0 72,36 64,26 60,22 48,17 42,22 34,25 25,28 18,29 17,37 12,36 11,33 6,36 19,45 0,45')},
 bob:{file:'hd-bob-long.webp',col:0,cols:2,skin:fair,hair:ginger,skinRef:[253,173,116],hairRef:[252,135,6],hairKind:'ginger',zone:P('0,0 77,0 77,51 52,51 59,44 66,40 70,34 69,25 62,17 48,11 44,16 37,19 24,23 21,29 21,34 28,41 40,46 31,49 0,53')},
 long:{file:'hd-bob-long.webp',col:1,cols:2,skin:deep,hair:purple,skinRef:[223,140,85],hairRef:[82,44,100],hairKind:'purple',dark:true,zone:P('0,0 78,0 78,59 0,59')},
 curly:{file:'hd-curly-short.webp',col:0,cols:2,skin:deep,hair:brown,skinRef:[203,119,62],hairRef:[84,47,43],hairKind:'brown',dark:true,zone:P('0,0 76,0 76,36 69,27 62,20 57,17 49,18 42,16 34,17 29,22 25,27 24,30 18,32 14,30 9,36 29,44 0,44')},
 short:{file:'hd-curly-short.webp',col:1,cols:2,skin:fair,hair:brown,skinRef:[251,176,115],hairRef:[118,69,48],hairKind:'brown',zone:P('0,0 78,0 78,40 69,30 64,20 62,16 53,18 43,18 32,16 26,14 27,19 24,23 20,26 20,31 17,31 12,27 6,31 22,40 0,40')},
 pony:{file:'hd-pony-buzz.webp',col:0,cols:2,skin:fair,hair:brown,skinRef:[252,183,127],hairRef:[129,78,56],hairKind:'brown',zone:P('0,0 73,0 73,35 66,24 54,16 48,22 42,25 33,28 30,30 30,35 26,36 22,32 18,33 28,40 39,46 0,48')},
 buzz:{file:'hd-pony-buzz.webp',col:1,cols:2,skin:fair,hair:black,skinRef:[247,163,103],hairRef:[55,49,53],hairKind:'black',zone:P('0,0 67,0 67,30 62,20 57,12 48,15 35,15 23,14 21,20 17,25 17,30 13,29 9,27 0,30')},
 bald:{file:'hd-bald.webp',col:0,cols:1,skin:fair,hair:brown,skinRef:[252,181,138],hairRef:[0,0,0],hairKind:'none',zone:[]},
 'cap-dark':{file:'hd-caps.webp',col:0,cols:2,skin:deep,hair:brown,skinRef:[214,132,74],hairRef:[93,52,36],hairKind:'brown',dark:true,cap:true,zone:P('0,13 68,13 68,34 61,34 59,24 57,21 33,20 23,25 20,30 13,30 10,34 0,35')},
 'cap-fair':{file:'hd-caps.webp',col:1,cols:2,skin:fair,hair:brown,skinRef:[243,178,126],hairRef:[97,52,42],hairKind:'brown',cap:true,zone:P('0,13 68,13 68,34 61,34 59,24 57,21 33,20 23,25 20,32 13,32 10,34 0,35')},
 kim:{file:'hd-kim-lily.webp',col:0,cols:2,skin:deep,hair:brown,skinRef:[190,106,54],hairRef:[84,38,35],hairKind:'brown',dark:true,cap:true,zone:P('15,13 70,13 70,35 66,35 65,20 60,17 39,19 35,23 35,29 30,29 25,34 16,33')},
 lily:{file:'hd-kim-lily.webp',col:1,cols:2,skin:fair,hair:ginger,skinRef:[251,168,117],hairRef:[253,130,11],hairKind:'ginger',zone:P('13,0 75,0 75,46 57,46 64,40 67,31 66,22 58,12 52,17 48,20 38,21 36,29 37,35 42,40 48,43 34,44 12,43')},
 pere:{file:'hd-pere-irina.webp',col:0,cols:2,skin:fair,hair:brown,skinRef:[246,169,116],hairRef:[113,56,54],hairKind:'brown',cap:true,zone:P('15,13 78,13 78,39 69,30 66,20 63,17 58,22 49,23 44,21 39,26 37,32 34,34 31,31 26,35 30,40 14,40')},
 irina:{file:'hd-pere-irina.webp',col:1,cols:2,skin:deep,hair:purple,skinRef:[232,145,91],hairRef:[87,56,103],hairKind:'purple',zone:P('0,0 81,0 81,61 0,61')},
 paula:{file:'hd-paula-vicente.webp',col:0,cols:2,skin:fair,hair:ginger,skinRef:[251,179,130],hairRef:[252,137,19],hairKind:'ginger',zone:P('13,0 77,0 77,48 59,48 66,41 70,34 69,25 61,15 56,12 52,15 45,20 33,21 31,27 31,33 34,39 40,42 48,44 30,46 13,45')},
 vicente:{file:'hd-paula-vicente.webp',col:1,cols:2,skin:fair,hair:brown,skinRef:[251,178,132],hairRef:[138,76,58],hairKind:'brown',zone:P('10,0 81,0 81,39 73,34 71,22 68,15 60,17 50,18 43,16 39,14 40,20 35,24 30,27 30,32 27,34 22,29 14,32 27,41 10,40')}
}
const clamp=(x:number,l=0,h=1)=>Math.max(l,Math.min(h,x))
const mix=(a:number,b:number,t:number)=>a+(b-a)*t
const ease=(a:number,b:number,x:number)=>{const t=clamp((x-a)/(b-a));return t*t*(3-2*t)}
export function rgb(s:string):RGB {const n=parseInt(String(s).replace('#','').slice(0,6),16);return Number.isFinite(n)?[(n>>16)&255,(n>>8)&255,n&255]:[246,195,157]}
function hsv(r:number,g:number,b:number):RGB {const max=Math.max(r,g,b),min=Math.min(r,g,b),d=max-min;return [d===0?0:(max===r?((g-b)/d+6)%6:max===g?(b-r)/d+2:(r-g)/d+4)*60,max?d/max:0,max/255]}
function h2rgb(h:number,s:number,v:number):RGB {const k=(n:number)=>(n+h/60)%6;const f=(n:number)=>Math.round(255*(v-v*s*Math.max(0,Math.min(k(n),4-k(n),1))));return [f(5),f(3),f(1)]}
const lum=(r:number,g:number,b:number)=>.2126*r+.7152*g+.0722*b
export type MaterialMasks = {hair:Uint8Array;skin:Uint8Array;kit:Uint8Array}
const HAIR_CROWN:Partial<Record<ArtId,number>>={bun:.165,bob:.116,long:.13,curly:.125,short:.13,pony:.155,buzz:.115,lily:.105,irina:.12,paula:.10,vicente:.11}
export function makeMasks(pixels:Uint8ClampedArray,zone:Uint8ClampedArray,w:number,h:number,id:ArtId):MaterialMasks{
 const a=ART[id],hair=new Uint8Array(w*h),skin=new Uint8Array(w*h),kit=new Uint8Array(w*h)
 for(let j=0;j<w*h;j++){
  const i=j*4,r=pixels[i],g=pixels[i+1],b=pixels[i+2];if(pixels[i+3]<8)continue
  const [hh,s,v]=hsv(r,g,b),y=Math.floor(j/w)/h,x=(j%w)/w
  // Blue-material threshold excludes navy outlines and neutral white socks.
  const blue=ease(178,195,hh)*(1-ease(231,250,hh))*ease(.23,.44,s)*ease(a.cap&&y<.31?.22:.34,a.cap&&y<.31?.40:.53,v)
  kit[j]=Math.round(255*blue)
  const warm=Math.max(1-ease(43,62,hh),ease(343,358,hh))*ease(1.015,1.065,r/Math.max(1,g))*ease(1.04,1.15,r/Math.max(1,b))
  const z=zone[i+3]/255
  let hm=0
  if((z>.01||(a.hairKind==='ginger'&&x<.77&&y<.52))&&blue<.80&&a.hairKind!=='none'){
    if(a.hairKind==='purple') {
      hm=z*ease(243,262,hh)*(1-ease(329,351,hh))*ease(.07,.20,s)*ease(.065,.14,v)
    } else if(a.hairKind==='ginger'){
      const colored=ease(.46,.61,s)*ease(8,18,hh)*(1-ease(42,57,hh))
      const highlight=y<.21?ease(10,22,hh)*(1-ease(45,65,hh))*.96:0
      const orangeEdge=x<.77&&y<.52?ease(.64,.79,s)*ease(15,23,hh)*(1-ease(43,56,hh)):0
      hm=Math.max(z*Math.max(colored,highlight),orangeEdge)
    } else if(a.hairKind==='black'){
      hm=z*(1-ease(.32,.54,s))*(1-ease(.49,.78,v))*ease(.07,.13,v)
    } else {
      const darkness=a.cap?(1-ease(a.dark?.41:.52,a.dark?.53:.66,v)):(1-ease(a.dark?.62:.65,a.dark?.81:.91,v))
      const brownTone=(1-ease(55,80,hh))*ease(.09,.24,s)
      const neutralHighlight=(1-ease(.19,.42,s))*(1-ease(.68,.92,v))
      hm=z*Math.max(brownTone*darkness,neutralHighlight*.9)*ease(.035,.10,v)
    }
  }
  // The crown contains hair only, including its light specular streaks.
  if(HAIR_CROWN[id]&&y<HAIR_CROWN[id]!)hm=Math.max(hm,z)
  hm=clamp(hm*(1-blue))
  hair[j]=Math.round(hm*255)
  // Faces, ears, arms, neck and legs share one paint mask. Eyes and dark
  // outlines are never tinted. A warm hair pixel cannot also be skin.
  const skinConfidence=ease(.03,.24,warm)*ease(.105,.235,v)
  const excludeHair=ease(.21,.76,hm)
  skin[j]=Math.round(255*clamp(skinConfidence*(1-excludeHair)*(1-blue)))
 }
 return {hair,skin,kit}
}
function tone(r:number,g:number,b:number,ref:RGB,target:RGB,blush:boolean):RGB{
 const original=[r,g,b],baseL=Math.max(1,lum(...ref)),l=lum(r,g,b),targetL=lum(...target)
 const rel=l/baseL
 const out=target.map((c,k)=>{
   const shade=rel<=1?c*rel:c+(255-c)*clamp((l-baseL)/Math.max(1,255-baseL))*.88
   // Preserve the source's local warm/cool variation, rather than flattening
   // the entire material to a single color. Keep cheeks recognisably rosy.
   const residual=original[k]-ref[k]*rel
   const detail=residual*(blush?.58:.34)*clamp(targetL/baseL,.4,1.45)
   return clamp(shade+detail,0,255)
 })
 return out as RGB
}
// Skin needs a different tone curve from a flat dye such as hair: dark
// complexions have warm reflected light, pronounced specular highlights,
// and chromatic (not grey/brown) shadows. Map the source illumination relative
// to the original material, without stretching it toward white or black.
function skinTone(r:number,g:number,b:number,ref:RGB,target:RGB):RGB{
 const baseL=Math.max(1,lum(...ref)),l=lum(r,g,b),rel=l/baseL,targetL=lum(...target)
 const dark=1-ease(80,155,targetL)
 if(dark<.001)return tone(r,g,b,ref,target,true)
 const mid=target.map((c,k)=>c+[13,7,5][k]*dark)
 const base=mid.map((c,k)=>{
   const delta=l-baseL
   // Preserve the actual light/shadow gradient. A deep colour does not
   // imply lower contrast: warm shadows and warmer reflected highlights.
   return clamp(c+delta*[.91,.73,.58][k],c*.46,255)
 })
 // Preserve source chromatic shading, particularly the pink/red blush.
 const pink=ease(.025,.20,b/Math.max(1,g)-ref[2]/Math.max(1,ref[1]))*ease(.035,.18,r/Math.max(1,g)-ref[0]/Math.max(1,ref[1]))
 const warmDetail=[r,g,b].map((c,k)=>(c-ref[k]*rel)*.46)
 const darkColor=base.map((c,k)=>clamp(c+warmDetail[k]+pink*[19,0,9][k],0,255)) as RGB
 const regular=tone(r,g,b,ref,target,true)
 return regular.map((c,k)=>mix(c,darkColor[k],dark)) as RGB
}
export function tintMaterials(original:Uint8ClampedArray,masks:MaterialMasks,id:ArtId,skin:string,hair:string,team:string):Uint8ClampedArray{
 const a=ART[id],out=new Uint8ClampedArray(original),targetSkin=rgb(skin),targetHair=rgb(hair),targetKit=rgb(team),[kh,ks,kv]=hsv(...targetKit)
 const changeSkin=skin.toUpperCase()!==a.skin,changeHair=hair.toUpperCase()!==a.hair&&a.hairKind!=='none',changeKit=team.toUpperCase()!=='#2F8BFF'
 for(let j=0;j<masks.skin.length;j++){
  const i=j*4;if(out[i+3]<8)continue
  const r=original[i],g=original[i+1],b=original[i+2]
  // Each material has its own confidence mask. We never transform the geometry.
  let t=masks.hair[j]/255
  if(changeHair&&t>.006){const c=tone(r,g,b,a.hairRef,targetHair,false);for(let k=0;k<3;k++)out[i+k]=mix(out[i+k],c[k],t)}
  t=masks.skin[j]/255
  if(changeSkin&&t>.006){const c=skinTone(r,g,b,a.skinRef,targetSkin);for(let k=0;k<3;k++)out[i+k]=mix(out[i+k],c[k],t)}
  t=masks.kit[j]/255
  if(changeKit&&t>.006){
   const [h,s,v]=hsv(r,g,b)
   const low=ks<.18
   // Keep the shadows and highlights already rendered into the fabric, racket
   // and shoes. In particular the white kit remains white, not pale blue.
   const light=low?clamp(v*(.80+.19*kv)):clamp(v*(.88+.20*kv))
   const c=h2rgb((kh+(h-215)*.20+360)%360,low?ks*.6:clamp(s*.72+ks*.28),light)
   for(let k=0;k<3;k++)out[i+k]=mix(out[i+k],c[k],t)
  }
 }
 return out
}
