package hiro.swiftkey;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import com.microsoft.fluency.ResultsFilter.PredictionSearchType;
public final class Driver {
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
    static String[] start(String raw){
        LinkedHashSet<String> set=new LinkedHashSet<>();
        String kana=TapKana.read(raw);
        for(String x:Recover262.suggest(raw,kana)) if(x!=null&&!x.isEmpty()&&!raw.equals(x))set.add(x);
        for(String x:Retry260.propose(raw,kana)) if(x!=null&&!x.isEmpty()&&!raw.equals(x))set.add(x);
        return set.toArray(new String[0]);
    }
    static List<m40.b> run(String raw,String[] text){
        List<m40.b> orig=items(raw,text);
        if(text.length==0||raw.length()<8||raw.length()>32||!Boost268.valid(raw))return orig;
        Flow263 f=frame(raw,orig);fill(f);
        List<m40.b> shown=new ArrayList<>(orig);
        String top=text[0];
        if(Decoder219.timeOrCount(top))return shown;
        int added=0;
        for(int mode=0;mode<=2&&added<2;mode++){
            if(mode==0&&Lexical266.repair(raw,top)==null)continue;
            String x=Boost269.alternative(f,shown,top,mode);
            if(x==null)continue;
            check(!Extend266.present(shown,x),"duplicate");
            int slot=Math.min(4+added++,shown.size());
            shown.add(slot,new Candidate(raw,x));
            int last=f.n; f.add(x,-slot); if(f.n>last)f.compute(last,lex);
        }
        int idx=Boost269.choose(f,orig,shown,top,"");
        if(idx!=0){
           int from=Math.abs(idx),to=idx>0?1:3;
           check(from<shown.size()&&from>=to,"invalid index");
           shown.add(to,shown.remove(from));
        }
        return shown;
    }
    public static void main(String[] a)throws Exception{
        lex=new RankLex(new File("vocab"));
        for(int x=271;x<58500;x+=2804) System.out.println("WORD "+x+" "+lex.word(x)+" "+lex.reading(x)+" "+lex.weights[x]);
        List<String> inputs=Files.readAllLines(Paths.get(a[0]));
        long[] latency=new long[inputs.size()];
        int i=0;
        try(PrintWriter out=new PrintWriter(a[1],"UTF-8")){
            for(String raw:inputs){
                check(raw.matches("[a-z-]+"),"unexpected input");
                String[] source=start(raw);
                long t=System.nanoTime();
                List<m40.b> list=run(raw,source);
                latency[i++]=System.nanoTime()-t;
                out.print(raw+"\t"+source.length);
                for(int j=1;j<list.size();j++){
                   String s=list.get(j).getUserFacingText(),r=Shared263.read(s);
                   out.print("\t"+s+":"+r+":"+(r==null?-1:Boost268.distance(raw,r)));
                }
                out.println();
            }
        }
        Arrays.sort(latency);
        System.out.println(a[1]+" recheck ns median/p95 "+latency[i/2]+" "+latency[i*95/100]);
    }
}
