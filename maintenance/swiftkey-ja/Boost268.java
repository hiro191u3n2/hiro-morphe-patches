package hiro.swiftkey;

import java.util.Arrays;
import java.util.List;

/** Display suggestions only. Called inside the host's guarded Japanese panel.
 * Do not commit text, retain typed text, or touch storage from this class. */
final class Boost268 {
    private Boost268() {}
    static final int[] W={-2,-5,-1,-2,0,-1,2,0,-5,0};
    // Smoothed error rate by position (100 = average) and hit rate by
    // display rank x ending in the previous training runs. See calibrate.cjs.
    static final int[] POSITION={108,115,101,93,97,95,93,97};
    static final int[] CONFIDENCE={80,69,73,10,10,6,2,4,3};
    static final String[] FINAL={"です","ます","ない","たい","下さい","した","する","いる","った","ください","なる","だよ"};
    static final String[] BROKEN={"をを","がが","はは","にに","のの","ててて","るる","ますす","たたた"};
    // Constrained paradigm completions; added keys must also satisfy the key model.
    static final String[] FORMS={
       "まし:ました,まして","でし:でした,でしょう","でしょ:でしょう","くださ:ください",
       "てい:ている,ていた,ていて","てる:てるよ,てるね","てな:てない,てなく",
       "て:てる,てた,てない,ておく,ていた","で:でる,でた,でない,でいた",
       "たい:たいな,たいね","ませ:ません","たかっ:たかった","なかっ:なかった",
       "なか:なかった","かもしれ:かもしれない","らし:らしい","てく:てくる,てくれ",
       "てき:てきた,てきて","てお:ておく,ておいて","てみ:てみる,てみた,てみて",
       "だっ:だった","だろ:だろう","する:するよ,するね","しよ:しよう,しようか",
       "いまし:いました","なんで:なんです","きま:きます,きました","れま:れます,れました",
       "ちゃ:ちゃう,ちゃった","ちゃっ:ちゃった","って:ってた,ってる,ってね",
       "たいで:たいです","くな:くない,くなる","かっ:かった","ってい:っている,っていた",
       "です:ですか,ですね","ます:ますか,ますね","だ:だよ,だね","くれ:くれる,くれた,くれて",
       "た:たい,たよ,たね","ま:ます","そうで:そうです","んで:んです","て:てね,てよ","くださっ:くださった",
       "てほし:てほしい","てしま:てしまう,てしまった","てしまっ:てしまった",
       "な:ない","っ:った,って","てくれ:てくれる,てくれた"
    };
    static final String[][] PARADIGMS=new String[FORMS.length][];
    static {
        for(int i=0;i<FORMS.length;i++)PARADIGMS[i]=FORMS[i].split("[:,]");
    }
    static boolean valid(String s){
        if(s==null||s.length()<8||s.length()>32)return false;
        for(int i=0;i<s.length();i++){char c=s.charAt(i);if(c<'a'||c>'z')return false;}
        return true;
    }
    static boolean safe(String s){
        if(s==null||s.length()<3||s.length()>32)return false;
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);
            if((c<'ぁ'||c>'ヿ')&&(c<'一'||c>'龯')&&c!='々')return false;
        }
        return !Decoder219.timeOrCount(s);
    }
    static int number(String s,int b,int e){
        int r=0;while(b<e)r=r*10+s.charAt(b++)-48;return r;
    }
    static String row(String raw){
        int key=0,m=1;
        String result=null;
        for(int i=raw.length()-1;i>=Math.max(0,raw.length()-6);i--){
            key+=m*(raw.charAt(i)-96);m*=27;
            int index=Arrays.binarySearch(Boost268Data.index,key);
            if(index<0)break;
            result=Boost268Data.rows[index];
        }
        return result;
    }
    static int stop(String r){return r==null?100:number(r,0,r.indexOf('|'));}
    static int future(String r,String rem){
        if(r==null||rem.length()==0||rem.length()>3)return 0;
        int a=r.indexOf('|')+1,b=r.indexOf('|',a),score=0;
        int path=Math.min(2,rem.length());
        for(int p=a;p<b;){
            int q=r.indexOf(',',p);if(q<0||q>b)q=b;
            if(q-p==path&&rem.regionMatches(0,r,p,path))score=4;
            p=q+1;
        }
        for(int p=b+1;p<r.length();){
            int q=r.indexOf(',',p);if(q<0)q=r.length();
            int k=p;while(k<q&&r.charAt(k)>='a')k++;
            if(k-p==rem.length()&&r.regionMatches(p,rem,0,rem.length()))
                return score+number(r,k,q);
            p=q+1;
        }
        return score;
    }
    static boolean ends(String s,String[] forms){
        for(String w:forms)if(s.endsWith(w))return true;return false;
    }
    static boolean broken(String s){for(String w:BROKEN)if(s.contains(w))return true;return false;}
    static boolean kanji(char c){return c>='一'&&c<='龯';}
    // Weak prior only. Below the first three places there are no labels.
    static int rate(String s,int slot){
        if(slot>3)return 0;
        int bin=ends(s,FINAL)?0:("よねか".indexOf(s.charAt(s.length()-1))>=0?1:2);
        return CONFIDENCE[3*(slot-1)+bin];
    }
    static int location(String raw,String read){
        int i=0,n=read.length();
        while(i<Math.min(raw.length(),n)&&raw.charAt(i)==read.charAt(i))i++;
        if(i==n||i==raw.length())return 0;
        return (POSITION[8*i/n]-100)/7;
    }
    static int prior(String s){
        int k=0,t=0,p=0;boolean pair=false;
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);
            if(kanji(c)){k++;if(pair){p++;pair=false;}else pair=true;}
            else {pair=false;if(c>='ァ'&&c<='ヶ')t++;}
        }
        int n=s.length();char c=s.charAt(n-1),prev=s.charAt(n-2);
        return W[0]*Math.min(5,k)+W[1]*Math.min(4,t)+W[2]*Math.min(3,p)
          +("よねか".indexOf(c)>=0?W[3]:0)+(kanji(c)&&prev>='ぁ'&&prev<='ん'?W[5]:0)
          +(ends(s,FINAL)?W[6]:0)+(W[8]*Math.min(14,n)/5);
    }
    static final String[] KEYS={"qwertyuiop","asdfghjkl","zxcvbnm"};
    static final int[] CX=new int[128], CY=new int[128];
    static {
        for(int j=0;j<KEYS.length;j++)for(int i=0;i<KEYS[j].length();i++){
            int c=KEYS[j].charAt(i);CX[c]=4*i+(j==0?0:j==1?1:3);CY[c]=j;
        }
    }
    static int cost(char a,char b){
        return a==b?0:a<128&&b<128&&Math.abs(CY[a]-CY[b])<=1&&Math.abs(CX[a]-CX[b])<=4?6:13;
    }
    // Three reusable rows of optimal string alignment. The common prefix is
    // skipped except for the boundary where a repetition or swap could occur.
    private static final ThreadLocal<int[]> DP=new ThreadLocal<>();
    static int distance(String a,String b){
        if(b==null||b.length()>40||a.length()>40||Math.abs(a.length()-b.length())>4)return 100;
        if(a.equals(b))return 0;
        int start=0;
        while(start<Math.min(a.length(),b.length())&&a.charAt(start)==b.charAt(start))start++;
        if(start>0)start--;
        int[] d=DP.get();if(d==null){d=new int[123];DP.set(d);}
        int m=b.length()-start,n=a.length()-start;
        int prev=0,old=41,cur=82;
        for(int j=0;j<=m;j++)d[j]=9*j;
        for(int i=1;i<=n;i++){
            char c=a.charAt(start+i-1);
            int del=start+i>1&&c==a.charAt(start+i-2)?4:9;
            d[cur]=d[prev]+del;
            for(int j=1;j<=m;j++){
                char other=b.charAt(start+j-1);
                int v=Math.min(Math.min(d[prev+j]+del,d[cur+j-1]+9),d[prev+j-1]+cost(c,other));
                if(i>1&&j>1&&c==b.charAt(start+j-2)&&other==a.charAt(start+i-2))
                    v=Math.min(v,d[old+j-2]+6);
                d[cur+j]=v;
            }
            int tmp=old;old=prev;prev=cur;cur=tmp;
        }
        return d[prev+m];
    }

    static String recover(Flow263 f,List<m40.b> list,String top,int mode){
        String raw=f.raw;
        if(mode<1||!valid(raw)||!safe(top)||list.size()>=28)return null;
        String r=row(raw);
        if(r==null)return null;
        int end=stop(r);
        String best=null;
        int bestScore=0;
        for(int i=0;i<Math.min(f.n,4);i++){
            String s=f.terms[i];
            if(!safe(s))continue;
            String keys=Shared263.read(s);
            if(keys==null||keys.length()<6)continue;
            if(mode==1 && Math.abs(raw.length()-keys.length())<=2
                    && (raw.startsWith(keys)||keys.startsWith(raw)) && end<35){
                // A partial final mora may be part of the stem itself. Score the
                // suffix from the actual input cursor, including that mora.
                for(String[] rule:PARADIGMS){
                    if(!s.endsWith(rule[0]))continue;
                    for(int j=1;j<rule.length;j++){
                        String tail=rule[j].substring(rule[0].length());
                        String extra=Shared263.read(tail);
                        if(extra==null)continue;
                        String whole=keys+extra;
                        if(whole.length()<=raw.length()||whole.length()>raw.length()+3||!whole.startsWith(raw))continue;
                        String left=whole.substring(raw.length());
                        int score=future(r,left);
                        if(score<4)continue;
                        if(keys.equals(raw)&&!unfinished(s)&&score<12)continue;
                        if("よねか".contains(tail)&&raw.length()<=keys.length()&&score<14)continue;
                        int sc=score*2-i;
                        if(sc<=bestScore)continue;
                        String candidate=s+tail;
                        if(!broken(candidate)&&!Extend266.present(list,candidate)
                                &&(raw+left).equals(Shared263.read(candidate))){
                            bestScore=sc;best=candidate;
                        }
                    }
                }
            } else if(mode==2) {
                // A typed suffix can disambiguate a damaged stem. Keep the host
                // stem only when the repaired tail explains extra literal keys.
                int d=distance(raw,keys);
                if(d<12||d>42||keys.length()>=raw.length())continue;
                for(String[] rule:PARADIGMS){
                    if(!s.endsWith(rule[0]))continue;
                    for(int j=1;j<rule.length;j++){
                        String tail=rule[j].substring(rule[0].length());
                        String extra=Shared263.read(tail);
                        if(extra==null||extra.length()<2||!raw.endsWith(extra))continue;
                        String whole=keys+extra;
                        int newer=distance(raw,whole);
                        int sc=d-newer-i;
                        if(newer>22||sc<12)continue;
                        sc+=location(raw,whole);
                        if(sc<=bestScore)continue;
                        String candidate=s+tail;
                        if(!broken(candidate)&&!Extend266.present(list,candidate)
                                &&whole.equals(Shared263.read(candidate))){
                            bestScore=sc;best=candidate;
                        }
                    }
                }
            }
        }
        return best;
    }
    // A dictionary can give different readings to a word and its stem. Preserve
    // the current surface when either analysis agrees with the typed prefix.
    static boolean viableStem(String raw,String top) {
        int n=top.length();
        for(int j=n-1;j>=Math.max(2,n-3);j--){
            char ch=top.charAt(j);
            if(ch<'ぁ'||ch>'ん')break;
            String stem=Shared263.read(top.substring(0,j));
            if(stem==null)continue;
            String tail=Shared263.read(top.substring(j));
            if(tail==null)continue;
            int remaining=stem.length()+tail.length()-raw.length();
            if(remaining>=0&&remaining<=3&&(stem+tail).startsWith(raw))return true;
        }
        return false;
    }
    static String alternative(Flow263 f,List<m40.b> list,String top,int mode){
        String previous=Extend266.alternative(f,list,top,mode);
        if(previous!=null)return previous;
        try{return recover(f,list,top,mode);}
        catch(RuntimeException failure){return null;}
    }
    static boolean fits(m40.b b,String raw,String text){
        return b!=null&&raw.equals(b.getPredictionInput())&&text.equals(b.getCorrectionSpanReplacementText())
               &&!Assist262.text(b.getTrailingSeparator());
    }
    static int choose(Flow263 f,List<m40.b> orig,List<m40.b> shown,String top,String context){
        // Panel263 already checks pin, session, private mode and local selection.
        String repair=Lexical266.repair(f.raw,top);
        int base=Recheck266.choose(f,orig,shown,top,repair);
        if(base!=0)return base;
        try{return rank(f,orig,shown,top,repair,context);}
        catch(RuntimeException failure){return 0;}
    }
    static boolean unfinished(String s){
        return s.endsWith("かもしれ")||s.endsWith("ってい")||s.endsWith("てくれま")
            ||s.endsWith("しまし")||s.endsWith("くださ")||s.endsWith("たかっ")||s.endsWith("なかっ");
    }
    // Prefer a supported nearer ending when the host has also guessed an
    // untyped particle. Do not trim matching text, or infer an end on the
    // strength of just a short prefix with two plausible completions.
    static int nearer(String raw,String top,String lead,String word,String read,
                      String model,int baseCost){
        if(!top.startsWith(word)||top.length()!=word.length()+1
                ||"よねか".indexOf(top.charAt(word.length()))<0
                ||!lead.startsWith(read)||lead.length()!=read.length()+2
                ||unfinished(word)||word.endsWith("っ")||model==null)return 0;
        if(lead.startsWith(raw)){
            int remaining=read.length()-raw.length();
            if(remaining<2||remaining>3||stop(model)>=26)return 0;
            int score=future(model,read.substring(raw.length()));
            return score>=12||(score>=4&&ends(word,FINAL))?27:0;
        }
        // A strong literal match at the end separates typos in the middle
        // from the user still typing an optional particle.
        if(baseCost<21||baseCost>42||read.length()<8||!raw.endsWith(read.substring(read.length()-4))
                ||Math.abs(raw.length()-read.length())>2||stop(model)<12)return 0;
        int cost=distance(raw,read);
        return cost<=23&&cost+16<=baseCost?26:0;
    }
    static int rank(Flow263 f,List<m40.b> orig,List<m40.b> shown,String top,String repair,String context){
        String raw=f.raw;
        if(!valid(raw)||!safe(top)||shown.size()<3||shown.size()>28||repair!=null
            ||!top.equals(shown.get(1).getUserFacingText())||!fits(shown.get(1),raw,top))return 0;
        String lead=Shared263.read(top);
        if(lead==null||(lead.equals(raw)&&!unfinished(top))||lead.length()<5)return 0;
        boolean prefix=lead.startsWith(raw);
        int dist=distance(raw,lead);
        boolean fragment=unfinished(top)||top.endsWith("っ")||top.endsWith("てい")||top.endsWith("まし");
        if(prefix&&lead.length()==raw.length()+1&&!fragment)return 0;
        if(!prefix&&(dist<9||dist>42))return 0;
        if(!prefix&&dist>=12&&viableStem(raw,top))return 0;
        String r=row(raw);
        int stop=stop(r);
        PersonalChoices.Profile profile=null;
        PersonalChoices memory=PersonalChoices.get();
        if(memory!=null&&UsageBridge.personalAllowed()){
            profile=memory.profile(raw,context);
            if(profile==null){
                String kana=TapKana.read(raw);
                if(kana!=null&&!kana.isEmpty())profile=memory.profile(kana,context);
            }
            if(profile!=null&&profile.pinned!=null&&!profile.pinned.isEmpty())return 0;
        }
        int best=0,second=0,index=0;
        int currentPrior=prior(top),protect=(rate(top,1)-70)/5;
        int limit=Math.min(shown.size(),dist>=18?14:8);
        for(int i=2;i<limit;i++){
            m40.b b=shown.get(i);
            if(b==null)continue;
            String word=b.getUserFacingText();
            if(!safe(word)||!fits(b,raw,word)||broken(word)||!Menu262.accept(raw,word))continue;
            int slot=Extend266.find(f,word);
            if(slot>=0){
                int pos=f.pos[slot];
                if(pos>0&&(pos>=orig.size()||orig.get(pos)!=b))continue;
            } else if(i<4)continue;
            String read=Shared263.read(word);
            if(read==null||read.equals(lead)||read.length()<6)continue;
            int gain=nearer(raw,top,lead,word,read,r,dist);
            if(gain==0&&top.startsWith(word)&&!read.equals(raw))continue;
            if(gain==0){
            if(fragment&&word.startsWith(top)&&read.startsWith(raw)&&read.length()-raw.length()<=3
                  &&future(r,read.substring(raw.length()))>=(unfinished(top)?4:12))gain=26;
            else if(raw.startsWith(lead)&&raw.length()>lead.length()&&word.startsWith(top)
                    &&read.startsWith(raw)&&read.length()-raw.length()<=3
                    &&(read.equals(raw)||(stop<20&&future(r,read.substring(raw.length()))>=12)))gain=25;
            else
            if(read.equals(raw)){
                if(prefix||dist<12||Math.abs(word.length()-top.length())>2)continue;
                gain=24;
            }else if(read.startsWith(raw)){
                int more=read.length()-raw.length();
                if(more>3||stop>=22||prefix||dist<12||r==null)continue;
                int weight=future(r,read.substring(raw.length()));
                if(weight<12||word.length()<top.length()-1)continue;
                gain=12+Math.min(16,weight/2);
            }else if(!prefix&&dist>=18){
                int edit=distance(raw,read);
                if(edit>20||edit+12>dist||Math.abs(word.length()-top.length())>2)continue;
                gain=Math.min(26,dist-edit)+location(raw,read);
            }
            }
            if(gain==0)continue;
            if(profile!=null){
                int delta=profile.score(word)-profile.score(top);
                if(delta<0)continue;
                gain+=Math.min(5,delta);
            }
            int preference=Math.max(-5,Math.min(5,prior(word)-currentPrior));
            int value=gain+preference-i+rate(word,i)/8-protect;
            if(value>best){second=best;best=value;index=i;}
            else if(value>second)second=value;
        }
        if(best<15||best-second<4)return 0;
        return best>=20?index:(index>3?-index:0);
    }
}
