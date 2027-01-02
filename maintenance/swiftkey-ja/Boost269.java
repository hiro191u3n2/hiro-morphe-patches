package hiro.swiftkey;

import java.util.List;

/** Display-only second opinion. No new context buffer or history writes. */
final class Boost269 {
    private Boost269(){}
    // Feature variants are generated for the host's ablation tests only.
    static final boolean FORMS=true, REPAIR=true, RANK=true;
    static boolean roman(String raw){return Boost268.valid(raw);}
    static boolean valid(String s){
        return Boost268.safe(s)&&!Boost268.broken(s)&&!TapRank.emoji(s);
    }
    static int clamp(int x,int lo,int hi){return Math.max(lo,Math.min(x,hi));}
    static int tail(String s,int n){
        int key=0;
        for(int j=Math.max(0,s.length()-n);j<s.length();j++){
            int c=s.charAt(j)-96;if(c<1||c>26)return 0;key=key*27+c;
        }
        return Boost269Model.END.charAt(key)-65;
    }
    static int weight(String s){
        int sum=0,n=s.length();
        for(int i=1;i<n;i++)sum+=Boost269Model.value(s.charAt(i-1),s.charAt(i),0);
        return clamp(sum+Boost269Model.value(s.charAt(n-2),s.charAt(n-1),1),-10,10);
    }

    // Each form is a replacement, not necessarily an appended suffix.
    static final String[][] GROUPS={
        {"ている","ていた","てる","てた","ていて","ていない","てない"},
        {"でいる","でいた","でる","でた","でいて","でいない","でない"},
        {"ておく","ておいた","ておいて","といた","とく"},
        {"てみる","てみて","てみた","てみたい"},
        {"てくる","てきた","てきて","てくれる","てくれた"},
        {"たい","たいな","たいね","たいです","たかった","たくない"},
        {"ました","まして","ましょう","ません","ます","ませんか","ますか"},
        {"です","でした","でしょう","ですか","ですね"},
        {"ない","なかった","なくて","ないよ","ないね"},
        {"する","した","して","しよう","してる","してた","します","しました"},
        {"った","って","ってる","ってた","っちゃった"},
        {"渡る","渡ろう","渡った","渡って"},{"帰る","帰ろう","帰った","帰って"},
        {"作る","作ろう","作った","作って"},{"取る","取ろう","取った","取って"},
        {"走る","走ろう","走った","走って"},{"乗る","乗ろう","乗った","乗って"},
        {"行く","行こう","行った","行って"},{"歩く","歩こう","歩いた","歩いて"},
        {"書く","書こう","書いた","書いて"},{"聞く","聞こう","聞いた","聞いて"},
        {"読む","読もう","読んだ","読んで"},{"飲む","飲もう","飲んだ","飲んで"},
        {"休む","休もう","休んだ","休んで"},{"使う","使おう","使った","使って"},
        {"買う","買おう","買った","買って"},{"会う","会おう","会った","会って"},
        {"食べる","食べよう","食べた","食べて"},{"寝る","寝よう","寝た","寝て"},
        {"見る","見よう","見た","見て"},{"出る","出よう","出た","出て"},
        {"た","て","たよ","たね","てね","てる","てた","たい"},
        {"て","てる","てた","てね","てよ","てたよ","ていて"},
        {"だ","だよ","だね","だった","だろう"},
        {"る","るよ","るね","るの"},{"た","たよ","たね","たの"},
        {"よう","ようか","ようね"},{"しい","しかった","しくて","しくない"}
    };
    static final String[][] KEYS=new String[GROUPS.length][];
    static {
        for(int i=0;i<KEYS.length;i++){
            String[] form=GROUPS[i];KEYS[i]=new String[form.length];
            for(int j=0;j<form.length;j++){
                try{ KEYS[i][j]=Keys259.read(form[j]); }
                catch(RuntimeException badReading){ KEYS[i][j]=null; }
            }
        }
    }
    static boolean ending(String s){
        return s.endsWith("っ")||s.endsWith("まし")||s.endsWith("かもしれ")||s.endsWith("くださ");
    }
    // Only confirm candidates that reread to the assembled key sequence.
    // Keep the completed sentence at the front in ambiguous cases.
    static String forms(Flow263 f,List<m40.b> shown,String lead){
        String raw=f.raw,r=Boost268.row(raw);
        if(r==null)return null;
        int stop=Boost268.stop(r),best=0,attempts=0;
        String result=null;
        for(int i=0;i<Math.min(5,f.n)&&attempts<32;i++){
            String current=f.terms[i];
            if(!valid(current))continue;
            String read=Shared263.read(current);
            if(read==null||Math.abs(raw.length()-read.length())>6)continue;
            for(int k=0;k<GROUPS.length&&attempts<32;k++){
                String[] g=GROUPS[k],key=KEYS[k];
                for(int t=0;t<g.length;t++){
                    if(!current.endsWith(g[t])||key[t]==null||!read.endsWith(key[t]))continue;
                    int split=read.length()-key[t].length();
                    if(split<5||split>raw.length()||!raw.regionMatches(0,read,0,split))continue;
                    int consumed=raw.length()-split;
                    for(int j=0;j<g.length;j++){
                        if(j==t||key[j]==null||!raw.regionMatches(split,key[j],0,consumed))continue;
                        int left=key[j].length()-consumed;
                        if(left<0||left>3||++attempts>32)continue;
                        if(left!=0&&stop>=32&&!read.equals(raw))continue;
                        String rem=key[j].substring(consumed);
                        int future=Boost268.future(r,rem);
                        if(left!=0&&future<4)continue;
                        String word=current.substring(0,current.length()-g[t].length())+g[j];
                        if(!valid(word)||word.equals(lead)||Extend266.present(shown,word))continue;
                        String whole=raw+rem;
                        int score=(left==0?90:Math.min(48,future)+tail(whole,3))-i*2-left;
                        if(score<=best||!whole.equals(Shared263.read(word)))continue;
                        if(!Menu262.accept(raw,word))continue;
                        best=score;result=word;
                    }
                    break;
                }
            }
        }
        return result;
    }
    static int trigram(int a,int b,int c){
        return Boost269Model.COST.charAt(729*a+27*b+c)-65;
    }
    static int letter(String s,int i){return i<0?0:s.charAt(i)-96;}
    // Edit search scores only trigrams touched by one operation. At most
    // three edits and one fresh pass through the existing word decoder.
    static String spelling(String s){
        int budget=3;
        while(budget-->0){
            int n=s.length(),best=9,at=-1,add=0,remove=0;
            for(int i=0;i<n;i++){
                int a=letter(s,i-2),b=letter(s,i-1),c=letter(s,i);
                int d=i+1<n?letter(s,i+1):0,e=i+2<n?letter(s,i+2):0;
                int p=trigram(a,b,c),q=d==0?0:trigram(b,c,d),z=e==0?0:trigram(c,d,e);
                if(Math.max(p,Math.max(q,z))<9&&b!=c)continue;
                int old=p+q+z;
                int diff=old-(d==0?0:trigram(a,b,d))-(e==0?0:trigram(b,d,e))-(c==b?0:7);
                if(diff>best&&n>8){best=diff;at=i;remove=1;add=0;}
                if(d!=0&&c!=d){
                    int h=i+3<n?letter(s,i+3):0;
                    diff=old-trigram(a,b,d)-trigram(b,d,c)-(e==0?0:trigram(d,c,e))
                        +(h==0?0:trigram(d,e,h)-trigram(c,e,h))-2;
                    if(diff>best){best=diff;at=i;remove=2;add=0;}
                }
                for(int j=1;j<=26;j++){
                    if(Boost268.cost((char)(96+c),(char)(96+j))==6){
                        diff=old-trigram(a,b,j)-(d==0?0:trigram(b,j,d))-(e==0?0:trigram(j,d,e))-2;
                        if(diff>best){best=diff;at=i;remove=1;add=j;}
                    }
                    if(n<32&&p>=9){
                        diff=p+q-trigram(a,b,j)-trigram(b,j,c)-(d==0?0:trigram(j,c,d))+1;
                        if(diff>best){best=diff;at=i;remove=0;add=j;}
                    }
                }
            }
            if(at<0)break;
            String x=remove==2?""+s.charAt(at+1)+s.charAt(at):add==0?"":String.valueOf((char)(96+add));
            s=s.substring(0,at)+x+s.substring(at+remove);
        }
        return s;
    }
    // Re-segment an uncertain sentence at a shared particle. Compare the
    // two independent readings at that boundary before joining surfaces.
    static String splice(Flow263 f,List<m40.b> shown,String raw,String fixed,int initial){
        int best=0,checks=0;
        String result=null;
        int count=Math.min(f.n,5);
        for(int i=0;i<count&&checks<10;i++){
            String first=f.terms[i];
            if(!valid(first))continue;
            for(int p=first.length()-3;p>=2&&checks<10;p--){
                char c=first.charAt(p);
                if("をにがはでと".indexOf(c)<0)continue;
                for(int j=0;j<count&&checks<10;j++){
                    if(i==j)continue;
                    String second=f.terms[j];
                    if(!valid(second))continue;
                    int q=second.lastIndexOf(c);
                    if(q<2||q+2>=second.length()||Math.abs(q-p)>3)continue;
                    if(p==q&&first.regionMatches(0,second,0,p))continue;
                    if(first.length()-p==second.length()-q&&first.regionMatches(p,second,q,first.length()-p))continue;
                    String word=first.substring(0,p)+second.substring(q);
                    if(!valid(word)||Extend266.present(shown,word)||!Menu262.accept(raw,word))continue;
                    checks++;
                    String keys=Shared263.read(word);
                    if(keys==null||Math.abs(keys.length()-raw.length())>3)continue;
                    int align=Boost268.distance(raw,keys);
                    if(align>25||align>initial)continue;
                    int clean=fixed.equals(raw)?align:Boost268.distance(fixed,keys);
                    if(align>initial-4&&clean>=align)continue;
                    int score=48-Math.min(40,align+clean/2)+weight(word)-i-j;
                    if(score>best){result=word;best=score;}
                }
            }
        }
        return result;
    }
    static String repair(Flow263 f,String raw,List<m40.b> shown,String top){
        String lead=Shared263.read(top);
        int d=lead==null?100:Boost268.distance(raw,lead);
        if(d<18||(lead!=null&&lead.startsWith(raw)))return null;
        String fixed=spelling(raw);
        String joined=splice(f,shown,raw,fixed,d);
        if(joined!=null)return joined;
        // A second full decode is expensive. Permit it only on a nearly
        // empty, poorly aligned menu with multiple independent repairs.
        if(shown.size()>3||d<28||fixed.equals(raw))return null;
        int corrections=Boost268.distance(raw,fixed);
        if(corrections<12||corrections>28)return null;
        String[] hypotheses=Recover262.suggest(fixed,top);
        int best=0;
        String result=null;
        for(int j=0;j<Math.min(5,hypotheses.length);j++){
            String x=hypotheses[j];
            if(!valid(x)||Extend266.present(shown,x)||!Menu262.accept(raw,x))continue;
            String read=Shared263.read(x);
            if(read==null)continue;
            int edits=Boost268.distance(raw,read);
            int penalty=Boost268.distance(fixed,read);
            if(edits>27||penalty>13)continue;
            int score=42-edits-penalty-j+weight(x);
            if(score>best){best=score;result=x;}
        }
        return result;
    }
    static String alternative(Flow263 f,List<m40.b> shown,String top,int mode){
        String prior=Boost268.alternative(f,shown,top,mode);
        if(prior!=null||mode==0||shown.size()>=26||!roman(f.raw)||!valid(top))return prior;
        try {
            if(FORMS&&mode==1&&Lexical266.repair(f.raw,top)==null)return forms(f,shown,top);
            if(REPAIR&&mode==2)return repair(f,f.raw,shown,top);
        } catch(RuntimeException ignored){return prior;}
        return prior;
    }
    static boolean protectedByUser(String raw,String context,String current,String proposal){
        PersonalChoices p=PersonalChoices.get();
        if(p==null||!UsageBridge.personalAllowed())return false;
        PersonalChoices.Profile z=p.profile(raw,context);
        if(z==null){
            String kana=TapKana.read(raw);
            if(kana!=null&&!kana.isEmpty())z=p.profile(kana,context);
        }
        return z!=null&&((z.pinned!=null&&!z.pinned.isEmpty())||z.score(current)>z.score(proposal));
    }
    static int choose(Flow263 f,List<m40.b> orig,List<m40.b> shown,String top,String context){
        int old=Boost268.choose(f,orig,shown,top,context);
        if(!RANK||!roman(f.raw)||shown.size()<3||shown.size()>28)return old;
        try{return reconsider(f,orig,shown,top,context,old);}
        catch(RuntimeException ignored){return old;}
    }
    static int quality(String raw,String word,String read,String model){
        if(read==null||read.length()<5)return -100;
        int delta=read.length()-raw.length();
        int score=weight(word);
        if(ending(word))score-=14;
        if(read.equals(raw))return 46+score;
        if(read.startsWith(raw)&&delta<=3){
            int next=Boost268.future(model,read.substring(raw.length()));
            return 22+score+Math.min(13,next/3)-delta*2+tail(read,3);
        }
        return 34-Boost268.distance(raw,read)+score;
    }
    // Compare a completion with an actual shorter candidate in the menu;
    // keep the literal intact when both are plausible. This branch is only
    // allowed to improve slot 2 and never changes a previous selection.
    static int runnerUp(String raw,List<m40.b> shown,String lead,String read,String model,String context){
        if(!read.startsWith(raw)||model==null||shown.size()<5)return 0;
        int best=0,index=0;
        for(int i=2;i<Math.min(shown.size(),9);i++){
            m40.b b=shown.get(i);
            if(b==null)continue;
            String x=b.getUserFacingText();
            if(!valid(x)||!Boost268.fits(b,raw,x)||!Menu262.accept(raw,x)||x.length()<lead.length()-1)continue;
            if(x.length()>lead.length()+3)continue;
            String next=Shared263.read(x);
            if(next==null||!next.startsWith(raw)||next.length()==raw.length()||next.length()>raw.length()+3)continue;
            int future=Boost268.future(model,next.substring(raw.length()));
            if(future==0)continue;
            int common=0;
            while(common<Math.min(x.length(),lead.length())&&x.charAt(common)==lead.charAt(common))common++;
            if(common<lead.length()-2)continue;
            int score=Math.min(18,future)+(x.startsWith(lead)?9:0)+tail(next,3)+weight(x)/2-i;
            if(score>best){best=score;index=i;}
        }
        if(index>3&&best>=8){
            m40.b atRisk=shown.get(3);
            if(atRisk!=null&&raw.equals(Shared263.read(atRisk.getUserFacingText())))return 0;
            if(!protectedByUser(raw,context,lead,shown.get(index).getUserFacingText()))return -index;
        }
        return 0;
    }
    static boolean anchored(String a,String b){
        int m=Math.min(a.length(),b.length());
        if(m<5||!a.regionMatches(a.length()-3,b,b.length()-3,3))return false;
        int head=0,tail=0;
        while(head<m&&a.charAt(head)==b.charAt(head))head++;
        while(tail<m-head&&a.charAt(a.length()-1-tail)==b.charAt(b.length()-1-tail))tail++;
        // Exchanges across two content words are easily confused with
        // alternate readings of a single kanji.
        return a.length()-head-tail<=1;
    }
    static int reconsider(Flow263 f,List<m40.b> orig,List<m40.b> shown,String top,String context,int old){
        String raw=f.raw;
        int base=old>0?old:1;
        m40.b current=shown.get(base);
        if(current==null)return old;
        String lead=current.getUserFacingText();
        if(!valid(lead)||!Boost268.fits(current,raw,lead)||Lexical266.repair(raw,top)!=null)return old;
        String read=Shared263.read(lead);
        if(read==null||read.length()<5)return old;
        String model=Boost268.row(raw);
        if(read.equals(raw)&&!ending(lead))return old!=0?old:runnerUp(raw,shown,lead,read,model,context);
        int before=quality(raw,lead,read,model);
        boolean prefix=read.startsWith(raw);
        int distance=Boost268.distance(raw,read);
        if(!prefix&&distance>=12&&Boost268.viableStem(raw,lead))return old;
        if(before>=41||(!prefix&&distance<=10))
            return old!=0?old:runnerUp(raw,shown,lead,read,model,context);
        int limit=Math.min(shown.size(),before<=15?11:7);
        int best=0,second=0,index=0;
        String choice=null;
        for(int i=1;i<limit;i++){
            if(i==base)continue;
            m40.b b=shown.get(i);
            if(b==null)continue;
            String word=b.getUserFacingText();
            if(!valid(word)||!Boost268.fits(b,raw,word)||!Menu262.accept(raw,word))continue;
            int place=Extend266.find(f,word);
            if(place>=0&&f.pos[place]>0&&(f.pos[place]>=orig.size()||orig.get(f.pos[place])!=b))continue;
            String keys=Shared263.read(word);
            if(keys==null||keys.equals(read)||keys.length()<6)continue;
            boolean perfect=keys.equals(raw),future=keys.startsWith(raw)&&!perfect;
            if(future&&(keys.length()>raw.length()+3||Boost268.stop(model)>=42))continue;
            if(prefix&&!perfect&&!future)continue;
            if(!perfect&&!future&&Boost268.distance(raw,keys)>23)continue;
            if(lead.startsWith(word))continue;
            // Dropping a written particle can turn two noun phrases into
            // a single, incorrectly interpreted compound.
            if(lead.length()>word.length()&&lead.indexOf('の')>0&&word.indexOf('の')<0)continue;
            if(Math.abs(lead.length()-word.length())>3)continue;
            int gain=quality(raw,word,keys,model)-before-Math.min(5,(i-1)/2);
            if(gain>best){choice=word;index=i;second=best;best=gain;}
            else second=Math.max(second,gain);
        }
        if(index==0||best<9||best-second<3)
            return old!=0?old:runnerUp(raw,shown,lead,read,model,context);
        if(protectedByUser(raw,context,lead,choice))return old;
        // The existing display code uses a negative index for slot 2.
        // No replacement applies to the automatic commit list.
        String winner=Shared263.read(choice);
        boolean extension=choice.startsWith(lead)&&winner!=null&&winner.startsWith(raw);
        boolean aligned=anchored(lead,choice)&&Math.abs(lead.length()-choice.length())<=1;
        boolean prefixRepair=winner!=null&&winner.startsWith(raw)&&lead.length()>=5&&choice.length()>=5
            &&lead.regionMatches(0,choice,0,Math.min(lead.length(),choice.length())-2);
        if((extension||aligned||prefixRepair&&distance>20&&!winner.equals(raw))&&best>=(old>0?30:22))return index==1?0:index;
        return old==0&&index>3?-index:old;
    }
}
