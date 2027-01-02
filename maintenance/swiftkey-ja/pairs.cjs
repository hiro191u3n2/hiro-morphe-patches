// Train logistic pair preferences on actual competing surfaces. Never infer a
// training label for lists missing the answer. Weigh lost positive pairs more.
function weights(data){
  function f(s){
    let count=x=>(s.match(x)||[]).length;
    let kanji=count(/[一-龯]/g);
    return [Math.min(5,kanji),Math.min(4,count(/[ァ-ヶ]/g)),Math.min(3,count(/[一-龯][一-龯]/g)),
     +/[よねか]$/.test(s),+/[なにをがでのはとし]$/.test(s),+/[ぁ-ん][一-龯]$/.test(s),
     +/(です|ます|ない|たい|下さい|した|する|いる|った|ください|なる|だよ)$/.test(s),
     +/(をを|がが|はは|にに|のの|ててて|るる|ますす|たたた)/.test(s),
     Math.min(14,s.length)/5,+/(^|[をがは])([一-龯]の){2}/.test(s)];
  }
  let sample=[], w=Array(10).fill(0);
  for(let r of data){
    let k=r.candidates.indexOf(r.target); if(k<0)continue;
    let a=f(r.target);
    for(let s of new Set(r.candidates)){
      if(!s||s==r.target||/[a-zA-Z]/.test(s))continue;
      let b=f(s);sample.push([a.map((v,i)=>v-b[i]),(k?1.7:1)*(/[よねか]$/.test(r.target)?.7:1)]);
    }
  }
  for(let p=0;p<65;p++){
    let g=w.map(x=>-0.03*x),n=sample.length;
    for(let [x,factor] of sample){
      let d=w.reduce((v,k,i)=>v+k*x[i],0), rate=factor/(1+Math.exp(d))/n;
      for(let i=0;i<x.length;i++)g[i]+=rate*x[i];
    }
    for(let j=0;j<w.length;j++)w[j]+=g[j]*.43;
  }
  return {n:sample.length,w:w.map(x=>Math.round(10*x))};
}

module.exports=weights;
