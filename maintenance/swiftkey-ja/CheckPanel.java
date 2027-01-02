package hiro.swiftkey;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import com.microsoft.fluency.ResultsFilter.PredictionSearchType;
public final class CheckPanel {
    static class Candidate implements m40.b {
        final String text;final l40.c req=new l40.c();
        Candidate(String raw,String t){text=t;req.k=raw;req.d=PredictionSearchType.JAPANESE;}
        public String getUserFacingText(){return text;}
        public String getTrailingSeparator(){return "";}
        public String getPredictionInput(){return req.k;}
        public void setTrailingSeparator(String s){throw new AssertionError("mutation");}
        public String getCorrectionSpanReplacementText(){return text;}
        public l40.c subrequest(){return req;}
    }
    static List<m40.b> items(String raw,String... text){
        List<m40.b> list=new ArrayList<>();
        list.add(new Candidate(raw,raw));for(String t:text)list.add(new Candidate(raw,t));return list;
    }
    static Flow263 frame(String raw,List<m40.b> list){
        Flow263 f=new Flow263();f.begin(raw,new int[16384]);
        for(int i=1;i<list.size();i++)f.add(list.get(i).getUserFacingText(),i);
        return f;
    }
    static RankLex lex;
    static void fill(Flow263 f){
        f.orig=f.n;for(int i=0;i<f.n;i++)f.compute(i,lex);
    }
    static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
    static String[] rivals(String s){
        String t=s.substring(0,s.length()-1);
        String u=t+(s.endsWith("る")?"た":"る");
        return new String[]{s,t,u,s+"よ",s+"ね",s+"か"};
    }
    static int stored(String text,List<m40.b> list){
        for(int i=1;i<list.size();i++)if(list.get(i).getUserFacingText().equals(text))return i;
        return -1;
    }
    static int improved,restored;
    static void evaluate(String path)throws Exception{
        int[] initial=new int[10],updated=new int[10];
        int[] support=new int[3],available=new int[3],matched=new int[3];
        int[] out=new int[10],good=new int[10],bad=new int[10],missing=new int[10],keep=new int[10],all=new int[10];
        long[] latency=new long[2000];int calls=0;
        for(String row:Files.readAllLines(Paths.get(path))){
            String[] a=row.split("\t");int kind=Integer.parseInt(a[1]);String raw=a[2],gold=a[3];
            String[] menu=rivals(gold);
            if(kind>=7){
                if(Boost268.future(Boost268.row(raw),a[4].substring(raw.length()))>0)support[kind-7]++;
                String stem=Shared263.read(menu[1]);
                if(stem!=null&&a[4].startsWith(stem)){
                    available[kind-7]++;
                    for(String[] rule:Boost268.PARADIGMS)if(menu[1].endsWith(rule[0])){
                        boolean found=false;
                        for(int j=1;j<rule.length;j++)if(gold.equals(menu[1]+rule[j].substring(rule[0].length())))found=true;
                        if(found){matched[kind-7]++;break;}
                    }
                }
            }
            // Synthetic rank-only test. All six alternatives are supplied. Score
            // both the original order and a rotated order, never pass labels.
            for(int variant=0;variant<2;variant++){
                String[] opts=menu.clone();
                if(variant==1){int j=1+Integer.parseInt(a[0])%5;opts[0]=menu[j];opts[j]=gold;}
                List<m40.b> list=items(raw,opts);
                Flow263 f=frame(raw,list);
                fill(f);
                String repair=Lexical266.repair(raw,opts[0]);
                int before=Recheck266.choose(f,list,list,opts[0],repair);
                int idx=Boost268.choose(f,list,list,opts[0],"");
                long ns=System.nanoTime();
                int rerun=Boost268.choose(f,list,list,opts[0],"");
                check(before==0||before==idx,"changed prior decision");
                latency[calls++]=System.nanoTime()-ns;
                check(idx==rerun&&Math.abs(idx)<list.size(),"invalid or unstable index");
                if(stored(gold,list)==(before>0?before:1))initial[kind]++;
                if(stored(gold,list)==(idx>0?idx:1))updated[kind]++;
                if(idx>0&&variant==0&&before==0){bad[kind]++;System.out.println("REGRESSION "+kind+" "+raw+" "+opts[0]+" "+Shared263.read(opts[0])+" -> "+opts[idx-1]);}
                if(idx>0&&before==0&&variant==1&&idx==stored(gold,list))good[kind]++;
                if(idx>0&&before==0)out[kind]++;
            }
            all[kind]++;
            List<m40.b> absent=items(raw,menu[1],menu[2],menu[3]);
            Flow263 f=frame(raw,absent);fill(f);
            for(int mode=1;mode<=2;mode++){
                String prev=Extend266.alternative(f,absent,menu[1],mode); String extra=Boost268.alternative(f,absent,menu[1],mode);if(prev!=null){check(prev.equals(extra),"lost previous alternative");continue;}
                if(extra!=null){
                    check(stored(extra,absent)<0,"duplicate");
                    if(extra.equals(gold)){keep[kind]++;break;}
                    missing[kind]++;
                }
            }
        }
        Arrays.sort(latency,0,calls);
        System.out.println("remaining keys 1/2/3. key continuation supported="+Arrays.toString(support)+" stem read matches="+Arrays.toString(available)+" includes known form="+Arrays.toString(matched));
        System.out.println(path+" display-only test, equal counts of correct and displaced leaders. rows per condition="+all[0]);
        System.out.println("paired leader hits old="+Arrays.toString(initial)+" new="+Arrays.toString(updated));
        System.out.println("promoted="+Arrays.toString(out)+" rescued="+Arrays.toString(good)+" harmed="+Arrays.toString(bad));
        System.out.println("withheld tail recovered="+Arrays.toString(keep)+" other new choices="+Arrays.toString(missing));
        System.out.println("warm choose p50/p95 ns="+latency[calls/2]+"/"+latency[calls*95/100]);
        for(int i=0;i<10;i++){
            check(all[i]==all[0]&&all[i]>0,"unbalanced conditions");
            check(updated[i]-initial[i]==good[i]-bad[i],"unaccounted change");
            check(bad[i]==0,"lost an existing correct leader");
            improved+=good[i];
            restored+=keep[i];
        }
    }
    public static void main(String[] args)throws Exception{
        for(String key:new String[]{"","a","long-123","a.b@example.com","12345678","a bcd ef","あいうえおかきく"})
            check(!Boost268.valid(key),"non-roman input");
        for(String[] rule:Boost268.PARADIGMS)for(int i=1;i<rule.length;i++)
            check(rule[i].startsWith(rule[0])&&rule[i].length()>rule[0].length(),"malformed form");
        check(Boost268.distance("yokatta","yoktata")==6,"swap");
        check(Boost268.distance("omoshiroi","omosiroi")==9,"deletion");
        check(Boost268.distance("iimakara","imakara")==4,"repeat");
        check(Boost268.distance("kyoukaeru","kyoukaeti")==12,"two adjacent mistakes");
        lex=new RankLex(new File("vocab"));
        for(String p:args)evaluate(p);
        check(improved>0&&restored>0,"no observed benefit");
        int particleChecks=0;
        for(String p:args)for(String sample:Files.readAllLines(Paths.get(p))){
            String[] a=sample.split("\t");
            if(!a[1].equals("0"))continue;
            for(String particle:new String[]{"よ","ね","か"}){
                String stem=a[3],term=stem+particle;
                String read=Shared263.read(stem),lead=Shared263.read(term);
                if(read==null||lead==null||!lead.startsWith(read)||lead.length()!=read.length()+2)continue;
                for(int left=0;left<=3;left++){
                    String raw=lead.substring(0,lead.length()-left);
                    if(!Boost268.valid(raw))continue;
                    check(Boost268.nearer(raw,term,lead,stem,read,Boost268.row(raw),Boost268.distance(raw,lead))==0,
                            "removed intended particle");
                    particleChecks++;
                }
            }
        }
        check(particleChecks>500,"insufficient particle controls");
        System.out.println("Unchanged particle controls="+particleChecks);
        List<m40.b> st=items("kaettekita","帰ってきた","帰ってきたよ","帰ってきて");
        Flow263 fl=frame("kaettekita",st);fill(fl);
        System.out.println("original vs extended: "+Recheck266.choose(fl,st,st,"帰ってきた",null)+" "+Boost268.choose(fl,st,st,"帰ってきた",""));
    }
}
