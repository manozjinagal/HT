// Draws the widget picker previews (app/src/main/res/drawable-nodpi/wp_*.png).
// The picker can't run app code, so these pictures stand in for the widgets there.
// The drawing mirrors Widgets.java with sample habits. Run: node docs/tools/widget-previews.js
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');

const OUT = path.join(__dirname, '../../app/src/main/res/drawable-nodpi');
const SCALE = 3; // px per dp

const page = String.raw`<canvas id=c></canvas><script>
const LIGHT='#F3F5FA', LIGHT2='#8E96AB', CARD='#1A1C22', GREEN='#30D158', ORANGE='#FF9F0A', BLUE='#0A84FF', RED='#FF5A4E', SUNDAY='#FF6B5E', HL='#F6E15B';
const FONT='Roboto, "Noto Sans", Arial, sans-serif';
const TODAY='2026-12-10';
const H = [
  {e:'💧', n:'Drink 3L water', c:'#338ced', s:12, log:{}},
  {e:'📚', n:'Read 10 pages', c:'#e76624', s:5, log:{}},
  {e:'🏃', n:'Morning run', c:'#00a888', s:0, log:{}},
  {e:'🧘', n:'Meditate', c:'#9887ef', s:8, log:{}},
  {e:'💪', n:'50 push-ups', c:'#e24d8b', s:2, log:{}},
  {e:'😴', n:'Sleep by 11', c:'#0aac23', s:3, log:{}},
];
// Sample marks: today 3 done, 1 missed; earlier days mostly done.
const todayMarks=[1,1,null,1,0,null];
function key(d){return d.toISOString().slice(0,10)}
function addDays(k,n){const d=new Date(k+'T00:00:00Z');d.setUTCDate(d.getUTCDate()+n);return key(d)}
let seed=7; function rnd(){seed=(seed*9301+49297)%233280;return seed/233280}
for(let i=1;i<=40;i++){const k=addDays(TODAY,-i);H.forEach(h=>{const r=rnd();h.log[k]=r<.72?1:r<.86?0:null})}
H.forEach((h,i)=>h.log[TODAY]=todayMarks[i]);
const st=(h,k)=>h.log[k]===undefined?null:h.log[k];

function alpha(hex,a){const n=parseInt(hex.slice(1),16);return 'rgba('+(n>>16&255)+','+(n>>8&255)+','+(n&255)+','+a+')'}
function arc(x,cx,cy,r,start,sweep){x.beginPath();x.arc(cx,cy,r,start*Math.PI/180,(start+sweep)*Math.PI/180);x.stroke()}
function wheel(x,cx,cy,r,stroke,k){
  x.lineWidth=stroke; const rr=r-stroke/2, n=H.length, seg=360/n;
  x.lineCap='butt'; x.strokeStyle='rgba(255,255,255,.12)'; x.beginPath(); x.arc(cx,cy,rr,0,7); x.stroke();
  const done=H.filter(h=>st(h,k)===1).map(h=>h.c); if(!done.length) return;
  done.forEach((c,i)=>{x.strokeStyle=c;arc(x,cx,cy,rr,-90+seg*i,seg+(i<done.length-1?.6:0))});
  if(done.length<n){const a0=-Math.PI/2,a1=(-90+seg*done.length)*Math.PI/180;
    x.fillStyle=done[0];x.beginPath();x.arc(cx+rr*Math.cos(a0),cy+rr*Math.sin(a0),stroke/2,0,7);x.fill();
    x.fillStyle=done[done.length-1];x.beginPath();x.arc(cx+rr*Math.cos(a1),cy+rr*Math.sin(a1),stroke/2,0,7);x.fill()}
}
function chip(x,cx,cy,r,color,g){
  x.fillStyle=color;x.beginPath();x.arc(cx,cy,r,0,7);x.fill();
  const s=r*2,X=cx-r,Y=cy-r;x.fillStyle='#fff';x.strokeStyle='#fff';
  if(g===0){x.lineWidth=s*.12;x.lineCap='round';x.lineJoin='round';x.beginPath();x.moveTo(X+s*.3,Y+s*.52);x.lineTo(X+s*.44,Y+s*.66);x.lineTo(X+s*.71,Y+s*.36);x.stroke()}
  else if(g===1){x.beginPath();x.moveTo(X+s*.52,Y+s*.2);x.bezierCurveTo(X+s*.72,Y+s*.38,X+s*.76,Y+s*.52,X+s*.74,Y+s*.62);x.bezierCurveTo(X+s*.71,Y+s*.76,X+s*.61,Y+s*.82,X+s*.5,Y+s*.82);x.bezierCurveTo(X+s*.38,Y+s*.82,X+s*.27,Y+s*.74,X+s*.27,Y+s*.6);x.bezierCurveTo(X+s*.27,Y+s*.5,X+s*.34,Y+s*.44,X+s*.38,Y+s*.4);x.bezierCurveTo(X+s*.4,Y+s*.48,X+s*.44,Y+s*.5,X+s*.46,Y+s*.5);x.bezierCurveTo(X+s*.44,Y+s*.38,X+s*.47,Y+s*.28,X+s*.52,Y+s*.2);x.fill()}
  else{const bw=s*.11,hs=[.22,.36,.28];hs.forEach((h,i)=>{const bx=X+s*(.3+i*.17),by=Y+s*.7;x.beginPath();x.roundRect(bx,by-s*h,bw,s*h,bw/2);x.fill()})}
}
function centerMark(x,cx,cy,dia){x.strokeStyle='rgba(255,255,255,.25)';x.lineWidth=dia*.055;x.lineCap='round';x.lineJoin='round';const s=dia*.34,X=cx-s/2,Y=cy-s/2;x.beginPath();x.moveTo(X+s*.12,Y+s*.52);x.quadraticCurveTo(X+s*.26,Y+s*.62,X+s*.4,Y+s*.82);x.quadraticCurveTo(X+s*.58,Y+s*.42,X+s*.9,Y+s*.16);x.stroke()}
function font(px,bold){return (bold?'700 ':'400 ')+px+'px '+FONT}
function rupee(x,cx,cy,r){x.fillStyle=GREEN;x.beginPath();x.arc(cx,cy,r,0,7);x.fill();x.fillStyle='#fff';x.font=font(r*1.25,1);x.textAlign='center';x.fillText('₹',cx,cy+r*.44);x.textAlign='left'}
function card(x,w,h,r){x.fillStyle=CARD;x.beginPath();x.roundRect(0,0,w,h,r);x.fill()}
const vals=['3','12','78%'],units=[' /6 done',' day streak',' this week'],chips=[GREEN,ORANGE,BLUE],short=['3/6','12','78%'];

function weekRow(x,x0,y0,w,h){
  const col=w/7,lh=16,dia=Math.min(col*.72,h-lh-4);const letters=['M','T','W','T','F','S','S'];
  const first=addDays(TODAY,-3); // Monday
  for(let i=0;i<7;i++){const k=addDays(first,i),cx=x0+col*i+col/2,today=k===TODAY;
    x.font=font(13,today);x.textAlign='center';x.fillStyle=i===6?SUNDAY:today?LIGHT:LIGHT2;x.fillText(letters[i],cx,y0+lh*.8);
    const cy=y0+lh+4+dia/2;
    if(k>TODAY){x.strokeStyle='rgba(255,255,255,.08)';x.lineWidth=dia*.18;x.beginPath();x.arc(cx,cy,dia/2-dia*.09,0,7);x.stroke()}
    else wheel(x,cx,cy,dia/2,dia*.2,k);
    if(today){x.fillStyle=LIGHT;x.beginPath();x.arc(cx,cy,2.2,0,7);x.fill()}}
  x.textAlign='left';
}

const DRAW={
 wheel_2x1(x,W,Hh){card(x,W,Hh,Hh/2);const pad=12,dia=Math.min(Hh-pad*2,W*.42),cx=pad+4+dia/2,cy=Hh/2;wheel(x,cx,cy,dia/2,dia*.15,TODAY);
   const X=cx+dia/2+12,rowH=Math.min((Hh-pad*1.6)/3,26),top=cy-rowH*1.5,cr=Math.min(rowH*.38,9);x.font=font(Math.min(rowH*.62,16),1);x.fillStyle=LIGHT;
   for(let i=0;i<3;i++){const ry=top+rowH*i+rowH/2;chip(x,X+cr,ry,cr,chips[i],i);x.fillStyle=LIGHT;x.fillText(short[i],X+cr*2+6,ry+Math.min(rowH*.62,16)*.36)}},
 wheel_2x2(x,W,Hh){card(x,W,Hh,24);const pad=14,rowH=Math.min(26,(Hh-pad*2)*.16),dia=Math.min(W-pad*2,Hh-pad*2-rowH*3-8),cx=W/2,cy=pad+dia/2;
   wheel(x,cx,cy,dia/2,dia*.13,TODAY);centerMark(x,cx,cy,dia);const cr=Math.min(rowH*.4,11),fs=Math.min(rowH*.66,18);x.font=font(fs,1);
   const bw=cr*2+8+x.measureText('00/00').width,X=Math.max(pad,cx-bw/2),top=cy+dia/2+8;
   for(let i=0;i<3;i++){const ry=top+rowH*i+rowH/2;chip(x,X+cr,ry,cr,chips[i],i);x.fillStyle=LIGHT;x.font=font(fs,1);x.fillText(short[i],X+cr*2+8,ry+fs*.36)}},
 wheel_4x2(x,W,Hh){card(x,W,Hh,24);const pad=16,weekH=Math.min(64,Hh*.36),topH=Hh-pad*2-weekH,dia=Math.min(topH,W*.36),cx=pad+(W*.4-pad)/2,cy=pad+topH/2;
   wheel(x,cx,cy,dia/2,dia*.13,TODAY);centerMark(x,cx,cy,dia);const X=W*.44,rowH=Math.min(topH/3,34),top=cy-rowH*1.5,cr=Math.min(rowH*.36,12),vf=Math.min(rowH*.62,21),uf=Math.min(rowH*.44,14);
   for(let i=0;i<3;i++){const ry=top+rowH*i+rowH/2;chip(x,X+cr,ry,cr,chips[i],i);const tx=X+cr*2+8,b=ry+vf*.36;x.font=font(vf,1);x.fillStyle=LIGHT;x.fillText(vals[i],tx,b);const ux=tx+x.measureText(vals[i]).width;x.font=font(uf,0);x.fillStyle=LIGHT2;x.fillText(units[i],ux,b)}
   weekRow(x,pad,Hh-pad-weekH+4,W-pad*2,weekH-4)},
 list(x,W,Hh){card(x,W,Hh,24);const p=12;wheel(x,p+4+15,p+17,13,4,TODAY);x.font=font(17,1);x.fillStyle=LIGHT;x.fillText('Today',p+4+40,p+23);x.font=font(14,0);x.fillStyle=LIGHT2;x.textAlign='right';x.fillText('3 of 6',W-p-4,p+23);x.textAlign='left';
   let y=p+40;H.forEach((h,i)=>{if(y+42>Hh)return;
     x.fillStyle=h.c;x.beginPath();x.arc(p+4+5,y+21,5,0,7);x.fill();const s=st(h,TODAY);const nx=p+4+20;
     x.font=font(15,0);x.fillStyle=LIGHT;x.fillText(h.e+'  '+h.n,nx,h.s>1?y+18:y+26);if(h.s>1){x.font=font(12,0);x.fillStyle=LIGHT2;x.fillText(h.s+' days in a row',nx,y+34)}
     const mx=W-p-2-14,my=y+21,r=12;
     if(s===1){x.fillStyle=h.c;x.beginPath();x.arc(mx,my,r,0,7);x.fill();x.strokeStyle='#fff';x.lineWidth=2.6;x.lineCap='round';x.lineJoin='round';x.beginPath();x.moveTo(mx-6.4,my+.6);x.lineTo(mx-1.9,my+5.1);x.lineTo(mx+6.7,my-4.5);x.stroke()}
     else if(s===0){x.fillStyle=alpha(RED,.2);x.beginPath();x.arc(mx,my,r,0,7);x.fill();x.strokeStyle=RED;x.lineWidth=2.6;x.beginPath();x.moveTo(mx-4.5,my+4.5);x.lineTo(mx+4.5,my-4.5);x.stroke()}
     else{x.strokeStyle=alpha(h.c,.7);x.lineWidth=2.2;x.beginPath();x.arc(mx,my,r-1,0,7);x.stroke()}
     y+=44})},
 streak(x,W,Hh){card(x,W,Hh,24);const pad=14;chip(x,pad+11,pad+11,11,ORANGE,1);x.font=font(15,1);x.fillStyle=LIGHT;x.fillText('Streaks',pad+30,pad+16);
   let y=pad+32;const hs=[...H].sort((a,b)=>b.s-a.s),max=hs[0].s;const rows=Math.max(1,Math.min(hs.length,Math.floor((Hh-y-pad*.6)/36)));const rowH=Math.min(44,(Hh-y-pad*.6)/rows);
   for(let i=0;i<rows;i++){const h=hs[i],ry=y+rowH*i;x.fillStyle=h.c;x.beginPath();x.arc(pad+5,ry+rowH*.36,5,0,7);x.fill();
     const nf=Math.min(14,rowH*.4),vf=Math.min(16,rowH*.46);x.font=font(vf,1);const vw=x.measureText('000').width;
     x.font=font(nf,0);x.fillStyle=LIGHT;let name=h.e+'  '+h.n;const mw=W-pad*2-20-vw;while(x.measureText(name).width>mw)name=name.slice(0,-2)+'…';x.fillText(name,pad+16,ry+rowH*.36+nf*.36);
     x.font=font(vf,1);x.textAlign='right';x.fillText(String(h.s),W-pad,ry+rowH*.36+vf*.36);x.textAlign='left';
     const bx=pad+16,bw=W-pad*2-16-vw-6,by=ry+rowH*.72;x.fillStyle='rgba(255,255,255,.1)';x.beginPath();x.roundRect(bx,by,bw,4,2);x.fill();if(h.s){x.fillStyle=h.c;x.beginPath();x.roundRect(bx,by,Math.max(4,bw*h.s/max),4,2);x.fill()}}},
 month(x,W,Hh){card(x,W,Hh,24);const pad=14;x.font=font(15,1);x.fillStyle=LIGHT;x.fillText('December',pad,pad+14);x.font=font(13,0);x.fillStyle=LIGHT2;x.textAlign='right';x.fillText('74% done',W-pad,pad+14);
   let y=pad+26;const lead=1,days=31,weeks=Math.ceil((lead+days)/7),lh=14,colW=(W-pad*2)/7,rowH=(Hh-y-pad*.7-lh)/weeks,dia=Math.min(colW,rowH)*.86;
   x.textAlign='center';x.font=font(10.5,0);['M','T','W','T','F','S','S'].forEach((l,i)=>{x.fillStyle=i===6?SUNDAY:LIGHT2;x.fillText(l,pad+colW*i+colW/2,y+10)});y+=lh;
   const sw=Math.max(2,dia*.13);for(let i=0;i<days;i++){const pos=lead+i,cx=pad+colW*(pos%7)+colW/2,cy=y+rowH*Math.floor(pos/7)+rowH/2,k='2026-12-'+String(i+1).padStart(2,'0'),fut=k>TODAY,today=k===TODAY,rr=dia/2-sw/2;
     if(!fut){x.lineWidth=sw;x.lineCap='round';x.strokeStyle='rgba(255,255,255,.1)';x.beginPath();x.arc(cx,cy,rr,0,7);x.stroke();let d=0;H.forEach(h=>{if(st(h,k)===1)d++});const r=d/H.length;if(r>0){x.strokeStyle=GREEN;arc(x,cx,cy,rr,-90,Math.max(4,360*r))}}
     const nf=Math.min(11.5,dia*.36);x.font=font(nf,today);x.fillStyle=fut?'rgba(255,255,255,.35)':LIGHT;x.fillText(String(i+1),cx,cy+nf*.36);
     if(today){x.strokeStyle=LIGHT;x.lineWidth=1.5;x.beginPath();x.arc(cx,cy,dia/2+2,0,7);x.stroke()}
     if([2,5,6,9].includes(i+1)){x.fillStyle=HL;x.beginPath();x.arc(cx+dia*.4,cy-dia*.4,2.6,0,7);x.fill()}}},
 money(x,W,Hh){card(x,W,Hh,24);const pad=14;rupee(x,pad+11,pad+11,11);x.font=font(15,1);x.fillStyle=LIGHT;x.fillText('Money',pad+30,pad+16);x.font=font(13,0);x.fillStyle=LIGHT2;x.textAlign='right';x.fillText('December',W-pad,pad+16);x.textAlign='left';
   let y=pad+32;const colW=W*.52-pad;x.font=font(30,1);x.fillStyle=LIGHT;x.fillText('₹34,526',pad,y+27);y+=27;x.font=font(12.5,0);x.fillStyle=LIGHT2;y+=17;x.fillText('spent, ₹3.4k on card',pad,y);y+=9;
   x.fillStyle='rgba(255,255,255,.12)';x.beginPath();x.roundRect(pad,y,colW,6,3);x.fill();x.fillStyle=BLUE;x.beginPath();x.roundRect(pad,y,colW*.37,6,3);x.fill();y+=12;
   x.font=font(15,1);x.fillStyle=GREEN;x.fillText('₹54k left',pad,y+15);x.fillStyle=LIGHT;x.textAlign='right';x.fillText('₹960 today',pad+colW,y+15);x.textAlign='left';
   const cats=[['🏦','Home loan',12500,'#338ced'],['🛒','Groceries',5398,'#e76624'],['💰','Savings',5000,'#00a888'],['👪','Family support',5000,'#d28e05']];
   const x0=W*.52+8,x1=W-pad,top=pad+32,rowH=(Hh-top-pad)/4;cats.forEach((c,i)=>{const ry=top+rowH*i;x.font=font(13,0);x.fillStyle=LIGHT;x.fillText(c[0]+' '+c[1],x0,ry+rowH*.45);x.font=font(13,1);x.textAlign='right';x.fillText('₹'+(c[2]/1000).toFixed(1).replace('.0','')+'k',x1,ry+rowH*.45);x.textAlign='left';
     const by=ry+rowH*.64;x.fillStyle='rgba(255,255,255,.1)';x.beginPath();x.roundRect(x0,by,x1-x0,3.5,1.75);x.fill();x.fillStyle=c[3];x.beginPath();x.roundRect(x0,by,(x1-x0)*c[2]/12500,3.5,1.75);x.fill()})},
 day(x,W,Hh){card(x,W,Hh,24);const pad=14,hw=(W-pad*2)/2,hh=Hh-pad*2,dia=Math.min(hh,hw*.42),cx=pad+dia/2,cy=pad+hh/2;wheel(x,cx,cy,dia/2,dia*.15,TODAY);
   const vf=Math.min(24,hh*.36,(hw-dia-10)/4.2),tx=cx+dia/2+10;x.font=font(12.5,0);x.fillStyle=LIGHT2;x.fillText('Habits',tx,cy-vf*.25);x.font=font(vf,1);x.fillStyle=LIGHT;x.fillText('3 of 6',tx,cy+vf*.85);
   x.fillStyle='rgba(255,255,255,.12)';x.fillRect(pad+hw-.5,pad+6,1,Hh-pad*2-12);const mx=pad+hw+10,cr=Math.min(dia*.3,14);rupee(x,mx+cr,cy,cr);const mt=mx+cr*2+10;
   x.font=font(12.5,0);x.fillStyle=LIGHT2;x.fillText('Spent today',mt,cy-vf*.25);x.font=font(vf,1);x.fillStyle=LIGHT;x.fillText('₹960',mt,cy+vf*.85)},
 spend(x,W,Hh){const r=Math.min(Hh/2,40);x.fillStyle='rgba(22,26,38,.44)';x.beginPath();x.roundRect(1,1,W-2,Hh-2,r);x.fill();
   const g=x.createLinearGradient(0,0,0,Hh);g.addColorStop(0,'rgba(255,255,255,.19)');g.addColorStop(1,'rgba(255,255,255,.03)');x.fillStyle=g;x.fill();x.strokeStyle='rgba(255,255,255,.31)';x.lineWidth=1;x.stroke();
   const inset=Math.max(10,(Hh-Math.min(Hh*.66,64))/2);let px=Math.max(inset,r*.45);const dia=Hh-inset*2,cx=px+dia/2,cy=Hh/2,sw=dia*.11,rr=dia/2-sw/2;
   x.lineWidth=sw;x.strokeStyle='rgba(255,255,255,.22)';x.beginPath();x.arc(cx,cy,rr,0,7);x.stroke();x.strokeStyle='#fff';x.lineCap='round';arc(x,cx,cy,rr,-90,360*.39);
   x.fillStyle='rgba(47,54,80,.9)';x.beginPath();x.arc(cx,cy,dia/2-sw*1.6,0,7);x.fill();x.font=font(dia*.26,1);x.fillStyle='#fff';x.textAlign='center';x.fillText('₹',cx,cy+dia*.26*.36);
   px+=dia+14;const right=W-Math.max(inset,r*.6);x.textAlign='right';const tl=Math.min(12.5,Hh*.14),tv=Math.min(22,Hh*.25),blk=tl+4+tv,ty=(Hh-blk)/2;
   x.font=font(tl,0);x.fillStyle='rgba(230,234,245,.8)';x.fillText('Today',right,ty+tl);x.font=font(tv,1);x.fillStyle='#fff';x.fillText('₹960',right,ty+blk);const tw=x.measureText('₹960').width;x.textAlign='left';
   const colW=right-tw-12-px,bf=Math.min(28,Hh*.3,colW/4.6),lf=Math.min(13,Hh*.145),sb=bf*.92+6+lf,sy=(Hh-sb)/2;
   x.font=font(bf,1);x.fillStyle='#fff';x.fillText('₹34,526',px,sy+bf*.92);x.font=font(lf,0);x.fillStyle='rgba(230,234,245,.8)';x.fillText('₹53,920 left this month',px,sy+sb)},
 journal(x,W,Hh){card(x,W,Hh,24);const p=16;x.font=font(16,1);x.fillStyle=LIGHT;x.fillText('Journal',p,p+20);x.font=font(13,0);x.fillStyle=LIGHT2;x.textAlign='right';x.fillText('4 days this month',W-14,p+20);x.textAlign='left';
   x.font=font(15,0);x.fillStyle=LIGHT;x.fillText('Last: Slow morning, good run',p,p+50);x.fillStyle=HL;x.beginPath();x.roundRect(p,p+66,78,36,18);x.fill();x.font=font(14,1);x.fillStyle='#1B2559';x.textAlign='center';x.fillText('Write',p+39,p+89);x.textAlign='left'},
};
window.render=(name,w,h,scale)=>{const c=document.getElementById('c');c.width=w*scale;c.height=h*scale;const x=c.getContext('2d');x.scale(scale,scale);x.clearRect(0,0,w,h);DRAW[name](x,w,h);return c.toDataURL('image/png')};
</script>`;

const SIZES = {
  wheel_2x1: [180, 84], wheel_2x2: [170, 170], wheel_4x2: [340, 180],
  list: [340, 260], streak: [170, 170], month: [250, 250], journal: [340, 140],
  money: [340, 180], day: [340, 110], spend: [340, 96],
};

(async () => {
  fs.mkdirSync(OUT, { recursive: true });
  const b = await chromium.launch();
  const p = await b.newPage();
  await p.setContent(page);
  for (const [name, [w, h]] of Object.entries(SIZES)) {
    const url = await p.evaluate(([n, w, h, s]) => window.render(n, w, h, s), [name, w, h, SCALE]);
    fs.writeFileSync(path.join(OUT, 'wp_' + name + '.png'), Buffer.from(url.split(',')[1], 'base64'));
    console.log('wp_' + name + '.png', w + 'x' + h + 'dp');
  }
  await b.close();
})();
