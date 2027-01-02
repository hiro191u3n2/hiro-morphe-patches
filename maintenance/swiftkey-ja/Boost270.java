package hiro.swiftkey;

import java.util.List;
import java.util.Arrays;

/** Japanese display alternatives only. The base decoder and automatic commit list are untouched. */
final class Boost270 {
    private Boost270(){}
    static final boolean GENERATE=true, RERANK=true;
    static final boolean PHONE="Dalvik".equals(System.getProperty("java.vm.name"));
    static int clamp(int n,int l,int h){return Math.min(h,Math.max(l,n));}
    static String text(List<m40.b> l,int i){m40.b b=l.get(i);return b==null?null:b.getUserFacingText();}
    static boolean valid(String w){return w!=null&&w.length()>1&&Boost269.valid(w);}
    private static final String[] PARTICLES={"ね","よ","な","か"};
    private static final String[] BLOCK_QUESTION={"て","で","ください","だ","よう"};
    private static final String[] ALLOW_PARTICLE={"た","だ","い","す","る","て","で","う","ねん"};
    private static final String[] VOLITION={"べ","れ","め","せ","け","え","げ"};
    private static final String[] FINAL_VERB={"ます","です","た","だ","る","い","て"};
    private static final String[] SOFTEN={"ね","よ","か"};
    private static final String[] PAST={"ました","でした","った","着いた","書いた","描いた","聞いた","聴いた","効いた","歩いた","届いた","付いた"};
    private static final String[] AUX_KEYS={"teru","teiru","kureru","rareru","morau","nakatta","mashita","masen","deshita"};
    private static final String[] PARTIAL={"しまし","いまし","ていま","くださ","くれな","でし","ませ","ましょ","まし","なかっ","られな","ませ","しよ","すれ","たいで"};
    private static final String[] WORD_END={"ます","ました","です","ません","ください","たい","ない","った","たよ","よう","いて","てる","てた","てね","かも","かな","だね","だよ","ったら","れる","る","しい","いね","いい","たね"};
    private static final String[] COMPLETE={"る","た","だ","です","ます","ない","たい","さい","ません","よ","ね","う","よう","かな","ので"};
    private static final String[] POLITE={"も","目","ま","み","む"};
    private static final String[] OPEN_END={"くだ","くださ","いまし","ていま","てくれな","できま","しま","ませ","ましょ"};
    private static final String[] CERTAIN={"ます","ません","ました","でした","ください","です","ませんか","ましょう","ている","てる","ない","たい","なかった","でしょう"};
    private static final String[] MASU_KEYS={"目","も","ま","み","む"};
    static boolean ends(String s,String... choices){
        for(String t:choices)if(s.endsWith(t))return true;
        return false;
    }
    static int wordScore(String w){
        int score=0;
        String[] z=Boost270Data.BIGRAM;
        for(int i=1;i<=w.length();i++){
            int goal=(w.charAt(i-1)<<16)|(i<w.length()?w.charAt(i):'$');
            int lo=0,hi=z.length-1;
            while(lo<=hi){
                int m=(lo+hi)>>>1;
                String r=z[m];
                int val=(r.charAt(0)<<16)|r.charAt(1);
                if(Integer.compareUnsigned(goal,val)<0)hi=m-1;
                else if(Integer.compareUnsigned(goal,val)>0)lo=m+1;
                else{score+=r.charAt(2)-65;break;}
            }
        }
        return score;
    }
    static String row(String[] data,String key){
        int lo=0,hi=data.length-1;
        while(lo<=hi){
            int m=(lo+hi)>>>1;
            String r=data[m];
            int j=0;
            while(j<key.length()&&r.charAt(j)==key.charAt(j))j++;
            int d=r.charAt(j)-(j==key.length()?',':key.charAt(j));
            if(d==0)return r;
            if(d>0)hi=m-1;else lo=m+1;
        }
        return null;
    }
    static class Prior {
        final String raw;
        int stop=50;
        String[] options;
        Prior(String input){
            raw=input;
            for(int n=Math.min(raw.length(),5);n>=2;n--){
                String data=row(Boost270Data.CONTEXT,raw.substring(raw.length()-n));
                if(data==null)continue;
                options=data.split(",");
                stop=Integer.parseInt(options[1]); break;
            }
        }
        int prob(String rem){
            if(options!=null)for(int j=2;j<options.length;j+=2)
                if(rem.equals(options[j]))return Integer.parseInt(options[j+1]);
            return 0;
        }
    }
    // No keystrokes are cached across frames. Time checks stop optional work
    // before another pass and before hand-off. On the host use deterministic fuel.
    static class Budget {
        final long session,start;
        long ns;
        final l40.c request;
        final String raw;
        Budget(List<m40.b> menu,String raw,boolean weak){
            this.raw=raw;start=System.nanoTime();
            session=PHONE?UsageBridge.sessionId():0;
            request=menu.get(1).subrequest();
            ns=weak?4400000:2400000;
        }
        boolean stale(){
            return Thread.currentThread().isInterrupted()||request==null||!raw.equals(request.k)||
                (PHONE&&UsageBridge.sessionId()!=session);
        }
        boolean done(){return stale()||PHONE&&System.nanoTime()-start>ns;}
    }
    // Same compact roman trie as the installed dictionary. Only accept an
    // attested terminal after appending the missing keys, including partial kana.
    static int step(int node,char c){
        if(c<'a'||c>'z')return 0;
        int mask=MorphLex.MASK[MorphLex.INDEX[node>>>14].charAt(node&16383)-1]&0x3ffffff;
        int bit=1<<(c-97);
        if((mask&bit)==0)return 0;
        return MorphLex.BASE[node>>>7]+MorphLex.START[node>>>14].charAt(node&16383)-1+Integer.bitCount(mask&(bit-1));
    }
    static int span(String s){
        for(int i=Math.max(0,s.length()-16);i<s.length()-2;i++){
            int node=0;
            for(int k=i;k<s.length();k++){node=step(node,s.charAt(k));if(node==0)break;}
            if(node!=0&&MorphLex.TERM[node>>>14].charAt(node&16383)>=2)return s.length()-i;
        }
        return 0;
    }
    static int tri(int a,int b,int c){return c<=0?0:Boost270Data.COST.charAt(a*729+b*27+c)-65;}
    static int key(String s,int i){if(i<0||i>=s.length())return 0;int k=s.charAt(i)-96;return k>=1&&k<=26?k:0;}
    // Beam retains competing paths across all three operations. Edits are
    // ordered left-to-right, so no proposal can repeatedly undo the last step.
    static class Beam {
        final String[] keys=new String[5];
        final int[] gain=new int[5],next=new int[5];
        void offer(String s,int p,int drop,int c,int value){
            if(value<=gain[4])return;
            String add=c<0?""+s.charAt(p+1)+s.charAt(p):c==0?"":String.valueOf((char)(96+c));
            String word=s.substring(0,p)+add+s.substring(p+drop);
            int i=0;
            while(i<keys.length&&gain[i]>=value){if(word.equals(keys[i]))return;i++;}
            if(i==keys.length)return;
            int last=i;
            while(last<4&&keys[last]!=null&&!word.equals(keys[last]))last++;
            for(int j=last;j>i;j--){keys[j]=keys[j-1];gain[j]=gain[j-1];next[j]=next[j-1];}
            keys[i]=word;gain[i]=value;next[i]=p+add.length();
        }
        void extend(String s,int from,int total){
            int n=s.length();
            for(int p=from;p<n;p++){
                int a=key(s,p-2),b=key(s,p-1),c=key(s,p),d=key(s,p+1),e=key(s,p+2),h=key(s,p+3);
                int x=tri(a,b,c),y=tri(b,c,d),z=tri(c,d,e);
                if(Math.max(x,Math.max(y,z))<9&&b!=c)continue;
                int old=x+y+z;
                int gain=old-tri(a,b,d)-tri(b,d,e)-(b==c?2:9);
                if(n>8&&gain>0)offer(s,p,1,0,total+gain);
                if(d>0&&d!=c){
                    gain=old+tri(d,e,h)-tri(a,b,d)-tri(b,d,c)-tri(d,c,e)-tri(c,e,h)-5;
                    if(gain>0)offer(s,p,2,-1,total+gain);
                }
                for(int j=1;j<=26;j++){
                    if(c!=j&&Boost268.cost((char)(96+c),(char)(96+j))==6){
                        gain=old-tri(a,b,j)-tri(b,j,d)-tri(j,d,e)-5;
                        if(gain>0)offer(s,p,1,j,total+gain);
                    }
                    if(n<32&&x>=8){
                        gain=x+y-tri(a,b,j)-tri(b,j,c)-tri(j,c,d)-3;
                        if(gain>0)offer(s,p,0,j,total+gain);
                    }
                }
            }
        }
    }
    static String beam(String raw,Budget clock){
        Beam b=new Beam();b.keys[0]=raw;
        String best=null;int top=7;
        for(int round=0;round<3&&!clock.done();round++){
            Beam next=new Beam();
            for(int i=0;i<5&&b.keys[i]!=null&&!clock.done();i++)next.extend(b.keys[i],b.next[i],b.gain[i]);
            for(int i=0;i<5&&next.keys[i]!=null;i++){
                String r=next.keys[i];
                int v=next.gain[i]+Math.min(7,span(r));
                if(v>top&&Boost268.distance(raw,r)<=28){best=r;top=v;}
            }
            b=next;
        }
        return best;
    }

    static final String[] TAIL={
        "ください","くださいね","ださい","さい","ですか","でした","でしたか","ます","ました",
        "ますか","ましょう","しょう","ません","ない","ないで","ないよ","ないね","いた","いる",
        "たい","たいな","たいね","だよ","だね","かも","かな","かなあ","てる","てた","てね",
        "とく","そう","よう","ようか","って","った","よ","ね","な","か","る","て","た","う"
    };
    static final String[] ROMAN=new String[TAIL.length];
    static {for(int i=0;i<TAIL.length;i++)try{ROMAN[i]=Keys259.read(TAIL[i]);}catch(RuntimeException ignored){ROMAN[i]=null;}}
    static class Search {
        final List<m40.b> shown;
        final String raw,top,lead;
        final Prior prior;final Budget clock;
        int best=0,deep=0,diversity=0,min=100,scanned;
        // Lifetime limited to this invocation. Reuse prefix readings across
        // suffix and dictionary passes, including negative lookups.
        final String[] roots=new String[32], sounds=new String[32];
        String read(String s){
            int z=(s.hashCode()^(s.hashCode()>>>12))&31;
            if(s.equals(roots[z]))return sounds[z];
            roots[z]=s;
            return sounds[z]=Shared263.read(s);
        }
        String answer,extend;
        Search(List<m40.b> menu,String raw,String top,Budget limit){
            this.raw=raw;this.top=top;shown=menu;
            clock=limit;
            lead=read(top);
            String[] unique=new String[8];
            for(int i=1;i<Math.min(9,shown.size());i++){
                String word=text(shown,i);
                if(!valid(word))continue;
                String r=read(word);
                if(r==null)continue;
                int d=Boost268.distance(raw,r);
                min=Math.min(min,d);
                if(d>18)continue;
                int j=0;
                while(j<diversity&&!r.equals(unique[j]))j++;
                if(j==diversity)unique[diversity++]=r;
            }
            if(min>=12||diversity<=1)clock.ns=4400000;
            prior=new Prior(raw);
        }
        void offer(String s,String expected,int v){
            if(expected.length()>32||v<=best||scanned>=40||!valid(s)||s.equals(top)||Extend266.present(shown,s))return;
            scanned++;
            if(!expected.equals(read(s))||!Menu262.accept(raw,s))return;
            answer=s;best=v;
        }
        void suffix(String rem,int v){
            if(rem.isEmpty()||rem.length()>3||raw.length()+rem.length()>32)return;
            if(v+12<=deep)return;
            String all=raw+rem;
            int length=span(all);
            int score=v+Math.min(length,12);
            if(length>=3&&score>deep){deep=score;extend=all;}
        }
        // One separate slot for a surviving exact prefix; all prefix lookups
        // start with raw input, even when the current top spelling is wrong.
        boolean soundJoin(String prefix,String suffix){
            if(suffix.isEmpty())return false;
            if(prefix.isEmpty()||!raw.equals(lead)||!completed(top)||stump(top)||
               !top.startsWith(prefix)||prefix.length()>=top.length()||
               !Boost268.kanji(suffix.charAt(0))||Boost268.kanji(top.charAt(prefix.length())))return true;
            // Keep a completed verb intact when extending it. A particle is
            // a plausible word boundary; an internal kana of the stem is not.
            int last=prefix.length()-1;
            if("をにがはでもとへやの".indexOf(prefix.charAt(last))>=0)return true;
            return !Boost268.kanji(prefix.charAt(last))&&(last<1||!Boost268.kanji(prefix.charAt(last-1)));
        }
        void complete(){
            int n=raw.length();
            if(prior.options!=null)for(int j=2;j<prior.options.length;j+=2)
                suffix(prior.options[j],10+Integer.parseInt(prior.options[j+1])/3);
            for(int i=Math.max(0,n-16);i<=n-2&&!clock.done();i++){
                String line=row(Boost270Data.LEX,raw.substring(i));
                if(line==null)continue;
                String[] a=line.split(",");
                String prefix=i==0?"":null;
                for(int k=1;k<Math.min(5,shown.size())&&prefix==null;k++){
                    String w=text(shown,k);
                    if(!valid(w))continue;
                    for(int p=w.length()-1;p>0&&!clock.done();p--){
                        String part=w.substring(0,p);
                        String r=read(part);
                        if(r!=null&&r.length()==i&&raw.startsWith(r)){prefix=part;break;}
                        if(r!=null&&r.length()<i)break;
                    }
                }
                for(int j=1;j<a.length;j+=3){
                    String rem=a[j];
                    int v=7+(n-i)*2+Integer.parseInt(a[j+2])+prior.prob(rem)/4;
                    suffix(rem,v);
                    if(prefix!=null&&soundJoin(prefix,a[j+1]))offer(prefix+a[j+1],raw+rem,v+5);
                }
            }
            for(int k=1;k<Math.min(5,shown.size())&&!clock.done();k++){
                String w=text(shown,k);
                if(!valid(w))continue;
                for(int p=w.length();p>=Math.max(2,w.length()-4)&&!clock.done();p--){
                    String root=w.substring(0,p);
                    String base=read(root);
                    if(base==null||base.length()>n||!raw.startsWith(base))continue;
                    int typed=n-base.length();
                    if(typed>10)break;
                    for(int j=0;j<ROMAN.length;j++){
                        String ending=ROMAN[j];
                        if(ending==null||ending.length()<=typed||ending.length()>typed+3||
                           !raw.regionMatches(base.length(),ending,0,typed))continue;
                        String rem=ending.substring(typed);
                        if(typed==0&&p!=w.length())continue;
                        if(typed==0){
                            boolean particle=ends(TAIL[j],PARTICLES)&&TAIL[j].length()==1;
                            if(particle&&TAIL[j].equals("か")&&ends(w,BLOCK_QUESTION))continue;
                            if(particle&&!ends(w,ALLOW_PARTICLE))continue;
                            if(!particle&&!(TAIL[j].equals("よう")&&ends(w,VOLITION)))continue;
                        }
                        if(typed>0&&typed<3&&span(raw+rem)<Math.min(5,typed+rem.length()+1)
                                &&prior.prob(rem)<10)continue;
                        int v=13+typed*4+prior.prob(rem)/4+Math.min(15,Boost269.tail(raw+rem,3))-k*3-rem.length();
                        if(typed==0&&ends(w,FINAL_VERB)&&ends(TAIL[j],SOFTEN))v+=7;

                        if(typed>1)suffix(rem,v-5);
                        if(v>best)offer(root+TAIL[j],raw+rem,v);
                    }
                }
            }
        }
        String search(){
            boolean fragment="aiueon".indexOf(raw.charAt(raw.length()-1))<0;
            boolean weak=min>=13||diversity<2&&min>=7;
            boolean partial=fragment||min==0||lead!=null&&lead.startsWith(raw);
            if(partial)complete();
            if(clock.done())return null;
            String proposal=null;
            if(weak&&min>=15&&diversity<=2&&min<100&&(!partial||deep<24))proposal=beam(raw,clock);
            boolean more=proposal==null;
            if(more&&min>=9&&deep>=28&&best<deep+3&&diversity<=2&&fragment)proposal=extend;
            if(proposal!=null&&!clock.done()){
                // Do not run another full decode for a well-represented reading.
                int equivalent=0;
                for(int k=1;k<Math.min(9,shown.size());k++){
                    String item=text(shown,k);
                    if(valid(item)&&proposal.equals(read(item))&&++equivalent>=2)
                        return clock.done()?null:answer;
                }
                String[] list=Recover262.suggest(proposal,TapKana.read(proposal));
                for(int i=0;i<Math.min(list.length,6);i++)
                    offer(list[i],proposal,(more?deep+7:45)-i*3);
            }
            return clock.done()?null:answer;
        }
    }
    // Frame-local numeric metadata only. A speculative fourth/fifth item
    // must never displace a prior winner by changing the size of the list.
    static final ThreadLocal<int[]> ADDED=new ThreadLocal<>();
    static int[] marker(){
        int[] mark=ADDED.get();
        if(mark==null){mark=new int[4];ADDED.set(mark);}
        return mark;
    }
    static String mark(Flow263 f,List<m40.b> shown,String s){
        if(s!=null){
            int[] m=marker();m[0]=System.identityHashCode(f);m[1]=f.n;
            m[2]=shown.size();m[3]=System.identityHashCode(s);
        }
        return s;
    }
    static boolean current(Flow263 f,List<m40.b> shown){
        if(Thread.currentThread().isInterrupted()||f==null||f.raw==null||shown==null||shown.size()<2)return false;
        m40.b lead=shown.get(1);
        if(lead==null)return false;
        l40.c request=lead.subrequest();
        return request!=null&&f.raw.equals(request.k);
    }
    // The same key sequence may arrive again after an edit or a session change.
    static boolean intact(Flow263 f,List<m40.b> shown,m40.b head,l40.c request,
                          String raw,String label,int size,long session){
        return shown.size()==size&&raw.equals(f.raw)&&shown.get(1)==head&&
            label!=null&&label.equals(head.getUserFacingText())&&head.subrequest()==request&&
            raw.equals(request.k)&&!Thread.currentThread().isInterrupted()&&
            (!PHONE||UsageBridge.sessionId()==session)&&raw.equals(f.raw)&&
            shown.size()==size&&shown.get(1)==head;
    }
    static String alternative(Flow263 f,List<m40.b> shown,String top,int mode){
        return alternative(f,shown,top,mode,"");
    }
    static String alternative(Flow263 f,List<m40.b> shown,String top,int mode,String ctx){
        marker()[2]=0;
        try{
            if(!current(f,shown)||top==null)return null;
            long session=PHONE?UsageBridge.sessionId():0;
            int size=shown.size();
            m40.b head=shown.get(1); l40.c request=head.subrequest();
            String raw=f.raw,label=head.getUserFacingText();
            if(request==null||!top.equals(label))return null;
            String result=generate(f,shown,top,mode,ctx);
            if(result==null)return null;
            if(invalidExtension(top,result,ctx)||!intact(f,shown,head,request,raw,label,size,session)){
                marker()[2]=0;return null;
            }
            return result;
        }catch(RuntimeException invalidMenu){marker()[2]=0;return null;}
    }
    // Only reject newly generated alternatives. Do not remove original choices.
    static boolean invalidExtension(String top,String candidate,String ctx){
        if(candidate.endsWith("たい")&&candidate.length()==top.length()+1&&candidate.startsWith(top)&&
           ends(top,PAST))return true;
        if(top.endsWith("よね")&&candidate.length()>top.length()&&
           candidate.startsWith("寝",top.length()-1)&&candidate.regionMatches(0,top,0,top.length()-1))return true;
        int at=top.lastIndexOf('取');
        if(at>=0&&candidate.startsWith("撮",at)&&candidate.regionMatches(0,top,0,at)){
            String prior=top.substring(0,at);
            if(ctx!=null&&!ctx.isEmpty()&&at<32)prior=ctx.substring(Math.max(0,ctx.length()-32))+prior;
            if(prior.endsWith("写真を")&&retrieval(prior,prior.length()-3))return true;
        }
        return false;
    }
    static String generate(Flow263 f,List<m40.b> shown,String top,int mode,String ctx){
        if(!current(f,shown))return null;
        String old=Boost269.alternative(f,shown,top,mode);
        if(!current(f,shown))return null;
        if(!GENERATE||old!=null||mode!=2||shown.size()>=26||!Boost268.valid(f.raw)||!valid(top))return old;
        try{
            Budget limit=new Budget(shown,f.raw,false);
            String rewrite=other(ctx,top,true);
            if(valid(rewrite)&&!Extend266.present(shown,rewrite)&&Menu262.accept(f.raw,rewrite)){
                String a=contextualReading(ctx,top),b=contextualReading(ctx,rewrite);
                if(a!=null&&a.equals(b)&&Boost268.distance(f.raw,a)<=9&&!limit.done())return mark(f,shown,rewrite);
            }
            // A typed, complete auxiliary verb needs no speculative terminal.
            if(ends(f.raw,AUX_KEYS)
                    &&completed(top))return null;
            if(limit.done())return null;
            return mark(f,shown,new Search(shown,f.raw,top,limit).search());
        }
        catch(RuntimeException unavailable){return old;}
    }

    static final String[][] SENSE={
        {"映画|舞台|試合|動画|ドラマ|番組|アニメ|映像","観","見"},
        {"時計|様子|天気|画面|写真|資料|地図|景色","見","観"},
        {"駅|空港|家|会社|目的地|会場|ホテル|自宅|学校|実家|職場|病院|現地|バス停|お店","着","付"},
        {"電気|明かり|印|名前|記号|電源","付け","着け"},
        {"音楽|曲|楽曲|新曲|名曲|アルバム|ラジオ|歌声|演奏","聴","聞"},
        {"話|理由|道|事情|意見|予定|説明","聞","聴"},
        {"写真|動画|映像|風景","撮","取"},
        {"予約|休み|時間|番号|連絡|資格|許可","取","撮"},
        {"本|絵本|脚本|文庫本|単行本|参考書|教科書|小説|雑誌|メール|説明書|論文|新刊|辞書|手紙|文章|記事|新聞|漫画","読","呼"},
        {"友達|友人|家族|先生|タクシー|社長|部長|課長|子供|子ども|救急車|同僚|先輩|後輩|医師|医者|店員|警察|駅員|係員|警備員|担当者|看護師|運転手|職員|上司|部下","呼","読"},
        {"薬|目薬|風邪薬|飲み薬|頭痛薬|頭痛|眠気|冷房|暖房|効果","効","聞"},
        {"橋|歩道橋|道路|横断歩道|交差点|川","渡","亘"},
        {"ピアノ|ギター|楽器|ベース|バイオリン","弾","引"},
        {"地図|図形|絵|イラスト|漫画|似顔絵","描","書"},
        {"文章|手紙|書類|漢字|名前|日記","書","描"}
    };
    // Only change a matched Japanese verb. A stem followed by the rest of a
    // compound verb or by a noun is not evidence for a spelling change.
    static final String[] CASES={"を","を","に","を","を","を","を","を","を","を","が","を","を","を","を"};
    static final String[][] OBJECTS=new String[SENSE.length][];
    static final String[][] VERBS={
        {"る","た","て","たかった","たくない","たくなかった","ていた","ていました","たら","たい","よう","ない","なかった","ます","ました","ません","ましょう","ています","ている","てた","てる","てください","てみた","に行く","に行った","に行こう","に行きます","に行かない","にいく","にいこう","に行きたい","に行って","に来た","に来て","に来る"},
        {"いた","いて","いたら","いています","いている","いてた","いてる","いてください","く","きます","きました","きたい","かない","かなかった","きません","こう","いていた","いていました","いたばかり"},
        {"く","いた","いて","いています","いていました","いてきた","いてきました","いていた","きます","きました","きたい","こう","かない","かなかった","きません","いている","いてる","いてください"},
        {"る","った","って","っています","っていました","っていた","ります","りました","りたい","ろう","らない","らなかった","りません","っている","ってる","ってください"},
        {"んだ","んで","んでいます","んでいました","んでいた","んだら","んでる","んでた","んでいる","んでください"}
    };
    static final int[] KIND={0,0,1,0,2,2,3,3,4,4,2,3,2,2,2};
    static {
        for(int i=0;i<SENSE.length;i++)OBJECTS[i]=SENSE[i][0].split("\\|");
    }
    static boolean inflected(String w,int pos,int kind){
        int end=w.length();
        if(end>pos&&"。！？!?".indexOf(w.charAt(end-1))>=0)end--;
        for(String form:VERBS[kind]){
            int extra=end-pos-form.length();
            if(extra<0||extra>2||!w.startsWith(form,pos))continue;
            if(extra==0||extra==1&&"よねなか".indexOf(w.charAt(end-1))>=0)return true;
            if(extra==2&&(w.startsWith("よね",end-2)||w.startsWith("かな",end-2)))return true;
        }
        return false;
    }
    // Signed group number gives the matched reading and direction in one lookup.
    static int match(String ctx,String s){
        if(s==null||s.length()<2)return 0;
        for(int i=0;i<SENSE.length;i++){
            String[] group=SENSE[i];
            int pos=Math.max(s.lastIndexOf(group[1]),s.lastIndexOf(group[2]));
            if(pos<0)continue;
            if(!inflected(s,pos+group[1].length(),KIND[i]))continue;
            String before=pos==0?ctx:s;
            int end=pos==0?(ctx==null?0:ctx.length()):pos;
            if(pos>0&&pos<32&&ctx!=null&&!ctx.isEmpty()){
                before=ctx.substring(Math.max(0,ctx.length()-32))+s.substring(0,pos);
                end=before.length();
            }
            if(end<2)continue;
            // Common two-kanji surnames ending in 本 are people, not books.
            if(i==9&&end>=3&&before.charAt(end-1)=='を'&&before.charAt(end-2)=='本'&&
               "山松橋坂岡宮藤杉塚竹岩森岸谷池河浜平榎柿".indexOf(before.charAt(end-3))>=0&&
               (end==3||!Boost268.kanji(before.charAt(end-4))))return s.startsWith(group[1],pos)?i+1:-i-1;
            char particle=before.charAt(end-1);
            if(i!=10&&particle!=CASES[i].charAt(0))continue;
            for(String word:OBJECTS[i]){
                if(i==10&&particle!=(("頭痛".equals(word)||"眠気".equals(word))?'に':'が'))continue;
                if(!objectAt(before,end-1,word))continue;
                if(i==6&&retrieval(before,end-1-word.length()))return 0;
                return s.startsWith(group[1],pos)?i+1:-i-1;
            }
        }
        return 0;
    }
    // A physical source suggests retrieval. Temporal から (今から, これから)
    // does not carry that meaning.
    static final String[] STORAGE={"机","棚","箱","袋","封筒","引き出し","引出し","財布","アルバム","バッグ","かばん","鞄","ポケット","冷蔵庫","ケース","ファイル","テーブル","床","本棚","ロッカー","カバン","ソファ","壁","引出"};
    static final String[] PLACE={"から","の上の","の中の","の中から","の上から","にある","に置いた",
        "の中にある","の上にある","に置いてある","に飾ってある","に貼ってある","に入っている","の中に入っていた",
        "に入っていた","に入れた","にしまった","の上に置いた","の上に置いてある","に挟んだ","に入れてある",
        "にあった","の中にあった","の上にあった","に置いてあった","の上に置いてあった",
        "に置かれた","の上に置かれた","から出てきた","の中から出てきた","に貼ってあった",
        "に飾ってあった","にしまってあった","の中にしまってあった","に挟んであった",
        "に置いておいた","の上に置いておいた","にしまっておいた","の中にしまっておいた",
        "に入れておいた","の中に入れておいた","に貼っている","に貼っておいた","に飾っている",
        "に置いていた","の上に置いていた","に置かれている","の上に置かれている",
        "に置かれていた","の上に置かれていた","に貼られた","に貼られていた","に挟まっていた"};
    static final String[] MODIFIER={"この","その","あの","とても","すごく","かなり","少し","ずいぶん","一番","最も","古い","新しい","小さい","大きい","小さな","大きな","白黒の","昔の",
        "前の","昨日の","一枚の","二枚の","家族の","子供の","子どもの","記念の","旅行の","思い出の","大切な","大事な","お気に入りの"};
    static int trimModifier(String s,int end){
        if(end>=3&&s.startsWith("枚の",end-2)){
            int p=end-2;
            while(p>0&&"0123456789０１２３４５６７８９一二三四五六七八九十数".indexOf(s.charAt(p-1))>=0)p--;
            if(p<end-2)return p;
        }
        for(String m:MODIFIER)if(s.startsWith(m,end-m.length()))return end-m.length();
        return end;
    }
    static boolean retrieval(String s,int end){
        // The context window, not a count of adjectives, limits this scan.
        int floor=Math.max(0,end-24);
        while(end>floor){
            int previous=trimModifier(s,end);
            if(previous==end)break;
            end=previous;
        }
        if(end<3)return false;
        if(storageAt(s,end))return true;
        // For an unlisted short modifier, require an actual storage phrase
        // just to its left. Keep the scan within the same noun phrase.
        if("いなのたる".indexOf(s.charAt(end-1))<0)return false;
        for(int left=end-1;left>=Math.max(floor,end-12)&&left>1;left--){
            char c=s.charAt(left);
            if(!Boost268.kanji(c)&&(c<'ぁ'||c>'ヺ')||"・をはてでもがに、。".indexOf(c)>=0)break;
            if(left+1<end&&storageAt(s,left))return true;
        }
        return false;
    }
    static boolean storageAt(String s,int end){
        for(String rel:PLACE){
            int p=end-rel.length();
            if(p<=0||!s.startsWith(rel,p))continue;
            for(String noun:STORAGE)if(s.startsWith(noun,p-noun.length()))return true;
        }
        return false;
    }
    static boolean objectAt(String s,int end,String word){
        int start=end-word.length();
        if(start<0||!s.startsWith(word,start))return false;
        if(word.equals("駅"))return true;
        // Do not treat the final kana of a database or a base as a musical instrument.
        if(word.equals("ベース")&&(s.startsWith("データ",start-3)||s.startsWith("ホーム",start-3)||
                s.startsWith("ナレッジ",start-4)||s.startsWith("コード",start-3)))return false;
        if(word.equals("番号")&&start>0&&Boost268.kanji(s.charAt(start-1))&&!s.startsWith("整理",start-2))return false;
        // A standalone noun must not match the last character of a surname.
        if(start==0||word.length()!=1||!Boost268.kanji(s.charAt(start-1)))return true;
        if(word.equals("本"))return "絵台脚古".indexOf(s.charAt(start-1))>=0;
        return false;
    }
    static int context(String ctx,String s){
        // 読む/呼ぶ are distinct readings. Credit a positive usage, but never
        // change these stems unless the inflected forms are actually homophones.
        if(s!=null&&(s.endsWith("呼ぶ")||s.endsWith("読む"))){
            int i=s.endsWith("呼ぶ")?9:8;
            String before=s.substring(0,s.length()-2);
            if(ctx!=null&&before.length()<16)before=ctx.substring(Math.max(0,ctx.length()-16))+before;
            for(String obj:OBJECTS[i])if(before.endsWith("を")&&objectAt(before,before.length()-1,obj))return 1;
        }
        return Integer.signum(match(ctx,s));
    }
    static String counterpart(String w,boolean repair){return other("",w,repair);}
    static String other(String ctx,String w,boolean repair){
        int id=match(ctx,w);
        if(id==0||repair!=(id<0))return null;
        String[] g=SENSE[Math.abs(id)-1];
        String from=g[repair?2:1],to=g[repair?1:2];
        int pos=w.lastIndexOf(from);
        String result=w.substring(0,pos)+to+w.substring(pos+from.length());
        return match(ctx,result)==-id?result:null;
    }
    static String contextualReading(String ctx,String w){
        String r=Shared263.read(w);
        if(r!=null)return r;
        String a=other(ctx,w,true);
        if(a==null)a=other(ctx,w,false);
        return a==null?null:Shared263.read(a);
    }
    static boolean pair(String a,String b){
        if(a.length()!=b.length())return false;
        int n=0;for(int i=0;i<a.length();i++)if(a.charAt(i)!=b.charAt(i))n++;
        return n==1;
    }
    static boolean stump(String s){
        return Boost269.ending(s)||ends(s,PARTIAL);
    }
    static int bit(boolean b){return b?1:0;}
    static int[] features(Prior p,String w,String r,int rank,int base){
        String raw=p.raw;
        boolean known=r!=null;
        int d=known?Math.min(40,Boost268.distance(raw,r)):18;
        boolean exact=known&&r.equals(raw);
        int delta=known?r.length()-raw.length():0;
        boolean ext=known&&delta>=1&&delta<=3&&r.startsWith(raw);
        int future=ext?p.prob(r.substring(raw.length())):0;
        boolean consonant="aiueon".indexOf(raw.charAt(raw.length()-1))<0;
        int ok=wordScore(w);
        int kana=0,kanji=0;
        for(int j=0;j<w.length();j++){
            char c=w.charAt(j);
            if(c>=0x3040&&c<=0x309f)kana++;
            if(Boost268.kanji(c))kanji++;
        }
        boolean end=ends(w,WORD_END);
        int quality=clamp(Boost269.weight(w),-10,10);
        int tail=known?Boost269.tail(r,3):0;
        return new int[]{bit(rank==base)*10,bit(rank==1)*10,Math.min(10,rank),bit(rank<=3)*10,
            bit(known)*10,bit(exact)*10,bit(ext)*10,bit(ext&&consonant)*10,
            ext?delta*3:0,ext?future/10:0,ext?p.stop/10:0,exact?p.stop/10:0,
            d/3,bit(d<=9)*10,bit(d>=18)*10,bit(d>=27)*10,bit(ext&&delta==1)*10,
            clamp(delta,-3,3)*3,bit(stump(w))*10,bit(end)*10,quality,tail,ok/5,ok/w.length(),
            bit(kanji==0)*10,Math.min(12,kanji*2),Math.min(12,kana),bit(kanji>0&&kana>0)*10,
            bit(w.endsWith("を")||w.endsWith("に")||w.endsWith("が")||w.endsWith("の"))*10,
            bit(ext&&end)*10,bit(ext&&rank==base)*10,bit(exact&&rank==base)*10,
            bit(ext&&delta==3)*10,bit(rank==base&&consonant)*10,bit(ext&&future>25)*10};
    }
    static int score(int[] v){
        // Limit template-specific surface evidence on vocabulary outside training.
        int n=0;
        for(int j=0;j<v.length;j++){
            int z=v[j]*Boost270Weights.W[j];
            n+=j>=20&&j<=27?z/4:z;
        }
        return n;
    }
    static PersonalChoices.Profile profile(String raw,String ctx){
        if(!UsageBridge.personalAllowed())return null;
        PersonalChoices c=PersonalChoices.get();if(c==null)return null;
        PersonalChoices.Profile p=c.profile(raw,ctx);
        if(p==null){String y=TapKana.read(raw);if(y!=null)p=c.profile(y,ctx);}
        return p;
    }
    static boolean sameEnd(String a,String b){
        return a.length()>=2&&b.length()>=2&&a.regionMatches(a.length()-2,b,b.length()-2,2);
    }
    static boolean completed(String s){
        return ends(s,COMPLETE);
    }
    static int baseChoice(Flow263 f,List<m40.b> orig,List<m40.b> shown,String top,String ctx){
        int[] m=marker();
        int size=m[2];m[2]=0;
        if(size>0&&shown.size()==size+1&&m[0]==System.identityHashCode(f)){
            for(int i=Math.min(4,size);i<=Math.min(5,size);i++){
                if(System.identityHashCode(text(shown,i))!=m[3]&&
                        !(m[1]<f.n&&f.terms[m[1]].equals(text(shown,i))&&f.pos[m[1]]==-i))continue;
                java.util.ArrayList<m40.b> base=new java.util.ArrayList<>(shown);
                base.remove(i);
                int n=f.n,old;
                try{
                    if(m[1]<=n)f.n=m[1];
                    old=Boost269.choose(f,orig,base,top,ctx);
                }finally{f.n=n;}
                if(Math.abs(old)>=i)old+=old>0?1:-1;
                int before=old>0?old:1;
                String w=text(shown,before);
                if(!valid(w))return old;
                String read=Shared263.read(w);
                boolean polite=f.raw.endsWith("m")&&ends(w,POLITE);
                if(!polite&&!stump(w)&&(read==null||read.startsWith(f.raw)&&read.length()<=f.raw.length()+1))return old;
                if("aiueon".indexOf(f.raw.charAt(f.raw.length()-1))>=0&&!stump(w))return old;
                int candidate=Boost269.choose(f,orig,shown,top,ctx);
                if(candidate>0){
                    String target=text(shown,candidate);
                    String key=valid(target)?Shared263.read(target):null;
                    if(key!=null&&key.startsWith(f.raw)&&key.length()<=f.raw.length()+3&&
                            (stump(w)||!sameEnd(w,target)&&(!completed(w)||polite)))return candidate;
                }
                return old;
            }
        }
        return Boost269.choose(f,orig,shown,top,ctx);
    }
    static int choose(Flow263 f,List<m40.b> orig,List<m40.b> shown,String top,String ctx){
        try{
            if(orig==null||top==null||!current(f,shown))return 0;
            long session=PHONE?UsageBridge.sessionId():0;
            int size=shown.size();
            m40.b head=shown.get(1); l40.c request=head.subrequest();
            String raw=f.raw,label=head.getUserFacingText();
            if(request==null||!top.equals(label))return 0;
            int result=rank(f,orig,shown,top,ctx);
            if(result==0)return 0;
            int index=Math.abs(result);
            if(index<=0||index>=size||shown.size()!=size)return 0;
            m40.b winner=shown.get(index);
            return winner!=null&&intact(f,shown,head,request,raw,label,size,session)&&
                   shown.get(index)==winner?result:0;
        }catch(RuntimeException invalidMenu){return 0;}
        finally{marker()[2]=0;}
    }
    static int rank(Flow263 f,List<m40.b> orig,List<m40.b> shown,String top,String ctx){
        int old=baseChoice(f,orig,shown,top,ctx);
        if(!current(f,shown))return 0;
        if(!RERANK||shown.size()<3||shown.size()>28||!Boost268.valid(f.raw))return old;
        int choice=decide(f,orig,shown,top,ctx,old);
        // The outer guard validates the head and winner together. Another
        // callback here would allow a replacement before that snapshot.
        return choice;
    }
    static boolean unchanged(List<m40.b> shown,int slot,m40.b chosen,String expected,String raw){
        if(chosen==null||expected==null||slot<1||slot>=shown.size()||shown.get(slot)!=chosen)return false;
        return expected.equals(chosen.getUserFacingText())&&Boost268.fits(chosen,raw,expected)&&
               slot<shown.size()&&shown.get(slot)==chosen;
    }
    static int decide(Flow263 f,List<m40.b> orig,List<m40.b> shown,String top,String ctx,int old){
        // A timeout can return an older signed index. Validate that fallback
        // against its original object, label and request as well as the head.
        if(old==0)return evaluate(f,orig,shown,top,ctx,0);
        int size=shown.size();
        int index=Math.abs(old);
        if(index<=0||index>=shown.size())return 0;
        m40.b item=shown.get(index);
        if(item==null)return 0;
        l40.c request=item.subrequest();
        String label=item.getUserFacingText(),keys=f.raw;
        int result;
        try{result=evaluate(f,orig,shown,top,ctx,old);}
        catch(RuntimeException invalid){result=old;}
        if(result!=old)return result;
        if(index>=shown.size()||shown.get(index)!=item||label==null||
           !label.equals(item.getUserFacingText())||request==null||
           item.subrequest()!=request||!keys.equals(request.k)||!keys.equals(f.raw)||
           shown.size()!=size||shown.get(index)!=item||Thread.currentThread().isInterrupted())return 0;
        return old;
    }
    static int evaluate(Flow263 f,List<m40.b> orig,List<m40.b> shown,String top,String ctx,int old){
        int base=old>0?old:1;
        m40.b originalLead=shown.get(base);
        String raw=f.raw,lead=originalLead==null?null:originalLead.getUserFacingText();
        if(!valid(lead)||!Boost268.fits(originalLead,raw,lead))return old;
        String lexical=Lexical266.repair(raw,top);
        if(lexical!=null&&!lexical.equals(other(ctx,lead,true)))return old;
        Budget clock=new Budget(shown,raw,false);
        String r=contextualReading(ctx,lead);
        if(r==null||r.length()<5)return old;
        Prior p=new Prior(raw);
        int before=score(features(p,lead,r,base,base));
        boolean exact=raw.equals(r)&&!stump(lead);
        int sense=context(ctx,lead);
        int max=-1000000,other=-1000000,slot=0;
        m40.b chosen=null;String expected=null;
        l40.c chosenRequest=null;
        boolean strong=false,canLead=false;
        PersonalChoices.Profile user=null;
        boolean checked=false;
        int leadChoice=0,bestChoice=0;
        int d=Boost268.distance(raw,r);
        boolean prefix=r.startsWith(raw)&&!r.equals(raw);
        // Do not exchange a well-aligned one-key hypothesis for a
        // different continuation solely on a frequency advantage.
        boolean keepOne=prefix&&r.length()==raw.length()+1&&!stump(lead);
        boolean unfinished=stump(lead)||ends(lead,OPEN_END);
        for(int i=1;i<shown.size();i++){
            if(i==base)continue;
            if((i&3)==0&&clock.done())return old;
            m40.b b=shown.get(i);
            String w=b==null?null:b.getUserFacingText();
            if(!valid(w)||w.equals(lead))continue;
            l40.c initial=b.subrequest();
            if(initial==null||!raw.equals(initial.k)||!Boost268.fits(b,raw,w)||!Menu262.accept(raw,w)||Decoder219.timeOrCount(w))continue;
            int loc=Extend266.find(f,w);
            if(loc>=0&&f.pos[loc]>0&&(f.pos[loc]>=orig.size()||orig.get(f.pos[loc])!=b))continue;
            String keys=Shared263.read(w);
            boolean twins=pair(lead,w);
            int evidence=twins?context(ctx,w)-sense:0;
            if(keys==null&&evidence==2&&w.equals(other(ctx,lead,true)))keys=r;
            if(keys==null||keys.length()<5)continue;
            // A different known reading is not a homophone. The explicit
            // matched-pair alias above is used only for a missing reading.
            boolean same=keys.equals(r),literal=keys.equals(raw);
            boolean ahead=keys.startsWith(raw)&&!literal;
            if(ahead&&keys.length()>raw.length()+3)continue;
            if(!same&&!ahead&&!literal&&Boost268.distance(raw,keys)>27)continue;
            if(exact&&!same&&!ahead)continue;
            if(same&&!checked){
                user=profile(raw,ctx);checked=true;
                if(user!=null){
                    if(user.pinned!=null&&!user.pinned.isEmpty())return old;
                    leadChoice=bestChoice=user.score(lead);
                }
            }
            int value=same&&user!=null?user.score(w):leadChoice;
            if(value<bestChoice)continue;
            int style=Integer.compare(value,leadChoice);
            if(style<0)continue;
            int local=same?evidence:0;
            boolean explicit=same&&(style>0||local==2);
            int change=score(features(p,w,keys,i,base))-before;
            if(same)change+=local*550+(style>0?2400:0);
            if(explicit)change=Math.max(change,4800);
            boolean certain=ends(w,CERTAIN);
            boolean promotion=explicit||!exact&&!keepOne&&!same&&ahead&&p.stop<77&&
                (unfinished||!prefix&&d>=6&&certain&&"aiueon".indexOf(raw.charAt(raw.length()-1))<0);
            if(!explicit&&(sameEnd(lead,w)||completed(lead)))promotion=false;
            if(ahead&&certain&&unfinished)change+=250;
            if(ahead&&raw.endsWith("m")&&ends(lead,MASU_KEYS)&&w.endsWith("ます")&&
                    w.length()>=4&&w.substring(0,w.length()-2).equals(lead.substring(0,lead.length()-1))){
                change+=850;promotion=true;
            }
            if(ahead&&stump(lead))change+=320;
            if(literal&&!exact&&d>=12)change+=150;
            if(ahead&&p.stop>77)change-=200;
            if(keepOne&&!explicit)change-=150;
            if(exact&&same&&!explicit&&local<=0)promotion=false;
            if(r!=null&&lead.length()>w.length()&&lead.indexOf('の')>0&&w.indexOf('の')<0)promotion=false;
            if(value>bestChoice||change>max){
                bestChoice=value;chosen=b;expected=w;chosenRequest=initial;
                other=max;max=change;slot=i;strong=explicit;canLead=promotion;
            }else if(change>other)other=change;
        }
        if(slot==0||clock.stale())return old;
        if(Boost269.protectedByUser(raw,ctx,lead,expected))return old;
        if(clock.done())return old;
        // A recycled menu slot can keep its index while its content changes.
        if(!unchanged(shown,slot,chosen,expected,raw)||!unchanged(shown,base,originalLead,lead,raw)||
           chosenRequest==null||chosen.subrequest()!=chosenRequest||!raw.equals(chosenRequest.k)||
           slot>=shown.size()||shown.get(slot)!=chosen||shown.get(base)!=originalLead)return 0;
        if(canLead&&(strong||max>=Boost270Weights.CUT&&max-other>=70))
            return slot==1?0:slot;
        if(old==0&&slot>3&&max>=-240&&!raw.equals(Shared263.read(text(shown,3))))
            return slot<shown.size()&&shown.get(slot)==chosen?-slot:0;
        return old;
    }
}
