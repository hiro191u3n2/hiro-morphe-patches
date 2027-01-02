// Aggregate only. Input contains target, correct roman keys, edits and the
// incumbent top three in display order. A label can be absent from the list.
function calibrate(rows){
 const loc=Array(8).fill(0),exposure=Array(8).fill(0),n=Array(9).fill(0),ok=Array(9).fill(0);
 function cls(s){return /(です|ます|ない|たい|下さい|した|する|いる|った|ください|なる|だよ)$/.test(s)?0:/[よねか]$/.test(s)?1:2}
 for(let r of rows){
  let len=r.keys.length;
  if(r.edits){
   for(let j=0;j<len;j++)exposure[Math.floor(j*8/len)]++;
   for(let edit of r.edits.split(" ")){
    let i=Number(edit.split("/")[0])-1;
    if(i>=0&&i<len)loc[Math.floor(i*8/len)]++;
   }
  }
  for(let j=0;j<3;j++){
    let s=r.candidates[j];if(!s||/[a-zA-Z]/.test(s))continue;
    let bin=3*j+cls(s);
    n[bin]++;if(s===r.target)ok[bin]++;
  }
 }
 let total=loc.reduce((x,y)=>x+y,0),size=exposure.reduce((x,y)=>x+y,0);
 return {total,position:loc.map((x,i)=>Math.round(100*(x+20)/(exposure[i]+20*size/total)/(total/size))),counts:n,
         confidence:ok.map((x,i)=>Math.round(100*(x+1)/(n[i]+2)))}
}
if(require.main===module){
 const rows=require('fs').readFileSync(0,'utf8').trim().split(/\r?\n/).map(l=>JSON.parse(l));
 console.log(calibrate(rows));
}
