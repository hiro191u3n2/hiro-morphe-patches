// Node 18+, JSON lines input, only binned statistics in the Java output.
function train(rows) {
  let freq=new Map(), seen=new Set(), groups=new Map(), endings=new Map(), patterns=new Map();
  const add=(m,k,w=1)=>m.set(k,(m.get(k)||0)+w);
  const group=r=>r.domain;
  const ending=r=>/[よねか]$/.test(r.target)?r.target.slice(-1):'plain';
  const pattern=r=>r.keys.slice(-4);
  for(let r of rows) {
    if(seen.has(r.keys)||!/^[a-z-]+$/.test(r.keys))throw Error("duplicate or invalid training sequence");
    seen.add(r.keys);add(groups,group(r));add(endings,ending(r));add(patterns,pattern(r));
  }
  let prefixes=0,hard=0;
  const bound=(x,l,h)=>Math.min(h,Math.max(l,x));
  for(let r of rows){
    let s=r.keys, difficult=r.first!==r.target;
    let w=bound(Math.sqrt(rows.length/(groups.size*groups.get(group(r)))),0.5,1.8)
         *bound((ending(r)==='plain'?.65:.35/3)*rows.length/endings.get(ending(r)),.45,1.5)
         *bound(Math.sqrt(16/patterns.get(pattern(r))),.55,1.4)*(difficult?1.38:1);
    if(difficult)hard++;
    for(let i=1;i<=s.length;i++){
      prefixes++;
      for(let j=1;j<=Math.min(6,i);j++){
        let h=s.slice(i-j,i),v=freq.get(h);
        if(!v)freq.set(h,v={all:0,stop:0,n:0,suffix:new Map(),next:new Map()});
        v.all+=w;v.n++;
        if(i===s.length)v.stop+=w;
        else {
          for(let k=1;k<=Math.min(2,s.length-i);k++)add(v.next,s.slice(i,i+k),w);
          if(i>=s.length-3)add(v.suffix,s.slice(i),w);
        }
      }
    }
  }
  let table=[];
  const best=(m,n)=>Array.from(m).sort((a,b)=>b[1]-a[1]||a[0].localeCompare(b[0],'en')).slice(0,n);
  for(let [h,v] of freq) {
    if(v.n<4||h.includes('-'))continue;
    let key=0;for(let c of h)key=key*27+(c.charCodeAt(0)-96);
    let stop=Math.round(100*(v.stop+.35)/(v.all+3));
    let seq=best(v.suffix,6).filter(x=>x[1]>.8);
    let paths=[];
    for(let n of [1,2]){
      let cand=new Map([...v.next].filter(x=>x[0].length===n));
      for(let [ss,w] of seq)if(ss.length>=n)add(cand,ss.slice(0,n),2*w);
      paths.push(...best(cand,4).map(x=>x[0]));
    }
    let row=stop+"|"+paths.join(",")+"|"+seq.map(([s,w])=>s+Math.round(100*w/(v.all+3))).join(",");
    table.push([key,row]);
  }
  table.sort((a,b)=>a[0]-b[0]);
  let chunks=[''];
  for(let [n,t] of table){
    if(chunks[chunks.length-1].length>10000)chunks.push('');
    chunks[chunks.length-1]+=n+':'+t+';';
  }
  let src='package hiro.swiftkey;\n// Trained from '+rows.length+' distinct sequences, '+prefixes+' prefixes. No source sentences.\nfinal class Boost268Data {\n'+
  ' static final int[] index = new int['+table.length+'];\n static final String[] rows = new String[index.length];\n static {int n=0; for(String page:new String[]{\n'+chunks.map(x=>JSON.stringify(x)).join(',\n')+'}){int i=0;while(i<page.length()){int p=page.indexOf(58,i), end=page.indexOf(59,p);index[n]=Integer.parseInt(page.substring(i,p));rows[n++]=page.substring(p+1,end);i=end+1;}}}\n}\n';
  return {src,info:{prefixes,hard,distinct:seen.size,contexts:table.length},table};
}

if(typeof require!=="undefined"&&require.main===module){
 const fs=require("fs");
 const rows=fs.readFileSync(process.argv[2],"utf8").trim().split(/\r?\n/).map(s=>JSON.parse(s));
 const {info,src}=train(rows);fs.writeFileSync("Boost268Data.java",src);console.log(info);
}
