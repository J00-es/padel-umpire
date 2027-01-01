// Approved nine-hole badge, without the launcher icon's purple square.
export function badge(c:CanvasRenderingContext2D,x:number,y:number,width:number,mirror:boolean){
 c.save();c.translate(x,y);c.scale((mirror?-1:1)*width/100,width/100)
 c.lineJoin='round';c.lineWidth=5;c.strokeStyle='#0c082b';c.fillStyle='#fff'
 const pala=new Path2D('M-43 44Q-49 43 -46 34L-32 -19Q-26 -41 -5 -41H24Q46 -40 40 -17Q35 18 11 18H-11L-17 40Q-18 44 -24 44Z')
 c.fill(pala);c.stroke(pala)
 c.fillStyle=c.strokeStyle
 for(let r=0;r<3;r++)for(let i=0;i<3;i++){c.beginPath();c.arc(-6+i*10-r*2,-20+r*10,3.55,0,Math.PI*2);c.fill()}
 c.beginPath();c.arc(30,-29,16,0,Math.PI*2);c.fillStyle='#e2ff00';c.fill();c.stroke()
 c.lineWidth=2.8;c.stroke(new Path2D('M21 -16C34 -23 26 -35 40 -41'));c.restore()
}

// Bake a fixed silhouette once when the choice changes. The head, eyes and feet
// keep their original dimensions and all idle animation uses the same silhouette.
export function fit(c:CanvasRenderingContext2D,size:string|undefined,center:number,unit:number){
 if(!size||size==='M')return
 const {width:w,height:h}=c.canvas,original=c.getImageData(0,0,w,h)
 const result=c.createImageData(w,h),a=original.data,b=result.data
 const smooth=(x:number)=>{const u=Math.max(0,Math.min(1,x));return u*u*(3-2*u)}
 for(let y=0;y<h;y++){
  const t=y/h,amt=(size==='L'?.23:-.135)*smooth((t-.328)/.10)*smooth((.86-t)/.18)
  if(amt===0){b.set(a.subarray(y*w*4,(y+1)*w*4),y*w*4);continue}
  for(let x=0;x<w;x++){
   const off=x-center,fall=smooth((.44-Math.abs(off/unit))/.27)
   const pos=x-off*amt*fall/(1+amt),u=Math.floor(pos),frac=pos-u
   const dest=(y*w+x)*4,src=(y*w+u)*4
   for(let j=0;j<4;j++)b[dest+j]=a[src+j]*(1-frac)+a[src+j+4]*frac
  }
 }
 c.putImageData(result,0,0)
}
