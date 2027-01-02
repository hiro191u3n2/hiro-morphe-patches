package hiro.swiftkey;
import java.util.*;import java.io.*;import java.util.concurrent.*;
public class Stress {
 static final String[][] CASES={
   {"映画を見た","映画を観た"},{"ドラマを見ました","ドラマを観ました"},
   {"本を呼んだ","本を読んだ"},{"先生を読んだ","先生を呼んだ"},
   {"写真を取って","写真を撮って"},{"予約を撮った","予約を取った"},
   {"駅に付いた","駅に着いた"},{"自宅に付いてる","自宅に着いてる"},
   {"印を着けました","印を付けました"},{"名前を着けた","名前を付けた"},
   {"音楽を聞く","音楽を聴く"},{"薬が聞いた","薬が効いた"},
   {"漢字を描いた","漢字を書いた"},{"ピアノを引く","ピアノを弾く"},
   {"映画を見つけた",null},{"動画を見逃した",null},{"本を読み込む",null},
   {"先生が読んだ",null},{"薬を聞いた",null},{"写真を取り込む",null},
   {"名前を着け替えた",null},{"地図を見せた",null},{"本を呼ぶ",null},
   {"花の写真を取り消した",null},{"映画を見直した",null},{"写真を取引先に送る",null}
 };
 static void check(boolean b,String tag){if(!b)throw new AssertionError(tag);}
 static void fromRaw(String raw,int op){
    String top="映画を見た"; List<m40.b> list=Trial.items(raw,top,"映画を観た");
    Flow263 f=Trial.frame(raw,list);Trial.fill(f);
    if(op==0)list.get(1).subrequest().k=null;
    if(op==1)list.get(1).subrequest().k=raw+"a";
    if(op==2)Thread.currentThread().interrupt();
    try{
      if(op<3){
        check(Boost270.choose(f,list,list,top,"")==0,"stale rank");
        check(Boost270.alternative(f,list,top,2)==null,"stale offer");
      }else{
        check(Boost270.decide(f,list,list,top,"",0)==2,"resumed");
      }
    }finally{Thread.interrupted();}
    check(list.size()==3&&list.get(1).getUserFacingText().equals(top),"mutated");
 }
 public static void main(String[] argv)throws Exception{
    Trial.lex=new RankLex(new File("vocab"));
    long seed=Long.parseLong(argv[0]);
    Random r=new Random(seed);Set<String> unique=new HashSet<>();
    ArrayList<String> jobs=new ArrayList<>();
    for(int i=0;i<2048;i++){
       int n=r.nextInt(46);StringBuilder a=new StringBuilder();
       for(int k=0;k<n;k++)a.append("abcdeioujkmprstvwzy".charAt(r.nextInt(19)));
       String s=a.toString();jobs.add(s);unique.add(s);
    }
    java.nio.file.Files.write(java.nio.file.Paths.get("random-"+seed+".txt"),unique);
    for(int i=0;i<45;i++){
        char[] x=new char[i];Arrays.fill(x,'a');String raw=new String(x);
        check(Boost268.valid(raw)==(i>=8&&i<=32),"bounds"+i);
        if(i>0)check(!Boost268.valid(raw.substring(1)+"-"),"hyphen");
    }
    for(String x:new String[]{"ＡＢＣdefgh","a😀bbbbbb","________","a b c d e","日本語","a\nbcdefg","ge-muwosuru"})
        check(!Boost268.valid(x),"guard");
    for(String[] pair:CASES){
       check(Objects.equals(Boost270.counterpart(pair[0],true),pair[1]),"context "+pair[0]);
       if(pair[1]!=null){
          check(pair[0].equals(Boost270.counterpart(pair[1],false)),"reverse");
          check(Boost270.counterpart(pair[1],true)==null,"repeat");
          int n=Math.max(pair[0].lastIndexOf("を"),Math.max(pair[0].lastIndexOf("が"),pair[0].lastIndexOf("に")))+1;
          check(Boost270.context(pair[1].substring(0,n),pair[1].substring(n))==1,"split");
       }
    }
    for(int i=0;i<4;i++)fromRaw("eigawomita",i);
    String[] seq=new String[]{"eigawomita","shashinwotorikeshita","eigagamitsukatta","ekinituita","denkiwotsuketa","ge-muwosuru","tomodachiwoyonda","iroiroarimasu"};
    String[][] source=new String[seq.length][];String[] gold=new String[seq.length];
    for(int i=0;i<seq.length;i++){source[i]=Trial.start(seq[i]);gold[i]=run(seq[i],source[i]);}
    ExecutorService pool=Executors.newFixedThreadPool(4);
    try{
     ArrayList<Future<Integer>> tasks=new ArrayList<>();
     for(int k=0;k<4;k++){
       final int id=k;
       tasks.add(pool.submit(new Callable<Integer>(){public Integer call(){
        for(int i=id;i<jobs.size();i+=4){
           String raw=jobs.get(i);
           if(Boost268.valid(raw)){
              String f=Boost270.beam(raw,new Boost270.Budget(Trial.items(raw,"試験です"),raw,true));
              check(f==null||Boost268.valid(f)&&Boost268.distance(raw,f)<=28,"beam");
           }
           if((i/4)%11==0)fromRaw("eigawomita",i%4);
           if((i/4)%4==0){
              int j=(i/4+id)%seq.length;
              check(gold[j].equals(run(seq[j],source[j])),"thread ordering "+i);
           }
        }
        return 512;
       }}));
     }
     int n=0;for(Future<Integer> t:tasks)n+=t.get();
     System.out.println("STRESS seed="+seed+" generated="+n+" distinct="+unique.size()+" valid="+unique.stream().filter(Boost268::valid).count()+" fourThreadMenus=512 context="+CASES.length);
    }finally{pool.shutdownNow();}
 }
 static String run(String s,String[] src){
    List<m40.b> l=Trial.run(s,src);
    Set<String> t=new LinkedHashSet<>();for(m40.b obj:l)check(t.add(obj.getUserFacingText()),"duplicate");
    check(l.get(0).getUserFacingText().equals(s),"raw loss");
    check(t.containsAll(Arrays.asList(src)),"prior loss");
    return t.toString();
 }
}