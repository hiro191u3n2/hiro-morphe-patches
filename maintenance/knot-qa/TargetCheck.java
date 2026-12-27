import app.morphe.patcher.patch.*;
import java.util.*;
import java.io.File;
import java.nio.file.*;
public class TargetCheck {
 static record Sample(String v, Long code) {}
 static boolean declared(AppTarget t,Sample x){
    if(t.getVersion()==null) return true;
    if(!Objects.equals(t.getVersion(),x.v()))return false;
    var codes=t.getVersionCodes();
    return x.code()==null||codes==null||codes.isEmpty()||codes.containsValue(x.code().intValue());
 }
 public static void main(String[] args)throws Exception{
    var selection=new TreeSet<String>();
    var expected=new TreeSet<String>();
    var pkgs=new TreeSet<String>();
    for(String row:Files.readAllLines(Path.of("base.tsv"))){
        String[] a=row.split("\t");expected.add(a[0]+"\t"+a[2]);
    }
    Random r=new Random(Integer.parseInt(args[1]));
    var versions=new TreeSet<String>();
    var patches=PatchKt.loadPatchesFromJar(Set.of(new File(args[0])));
    for(Patch p:patches)if(p.getName()!=null)for(Compatibility c:p.getCompatibility())
        for(var t:c.getTargets())if(t.getVersion()!=null)versions.add(t.getVersion());
    int count=0,deny=0,allow=0,controls=0;
    for(Patch p:patches)if(p.getName()!=null)for(Compatibility c:p.getCompatibility()){
       String pair=c.getPackageName()+"\t"+p.getName();
       pkgs.add(c.getPackageName());selection.add(pair);
       Set<Sample> inputs=new LinkedHashSet<>();
       for(String v:versions)inputs.add(new Sample(v,null));
       inputs.add(new Sample(null,null));inputs.add(new Sample("",0L));
       for(var t:c.getTargets()){
          String v=Objects.requireNonNullElse(t.getVersion(),"1.0");
          if(!c.supports(v,null)||!t.supports(v,null))throw new AssertionError(pair);
          inputs.add(new Sample(v,null));
          inputs.add(new Sample(v,2147483647L));
          inputs.add(new Sample(v+" ",null));
          inputs.add(new Sample(v+"\n",null));
          inputs.add(new Sample(v.replace('.','．'),null));
          if(t.getVersionCodes()!=null)for(int n:t.getVersionCodes().values())
             for(int d:new int[]{-1,0,1})inputs.add(new Sample(v,Integer.toUnsignedLong(n)+d));
          for(int k=0;k<12;k++)inputs.add(new Sample(v+"."+r.nextInt(1000000),Integer.toUnsignedLong(r.nextInt())));
       }
       List<Sample> shuffled=new ArrayList<>(inputs);Collections.shuffle(shuffled,r);
       int yes=0,no=0;
       for(Sample x:shuffled){
          boolean supported=false;
          for(var t:c.getTargets()){
             boolean truth=declared(t,x);supported|=truth;count++;
             if(t.supports(x.v(),x.code())!=truth)throw new AssertionError(pair+x);
          }
          if(c.supports(x.v(),x.code())!=supported)throw new AssertionError(pair+x);
          count++;
          if(supported)yes++;else no++;
       }
       if(yes==0)throw new AssertionError(pair);
       for(var t:c.getTargets()){
           if(!c.supports(Objects.requireNonNullElse(t.getVersion(),"1.0"),null))throw new AssertionError(pair);
           controls++;
       }
       allow+=yes;deny+=no;
       System.out.println("TARGET\t"+pair+"\t"+yes+"\t"+no);
    }
    if(!selection.equals(expected)||selection.size()!=98||pkgs.size()!=22)throw new AssertionError("coverage");
    int cases=0,collisions=0,fail=0;
    for(String pair:expected){
        String[] p=pair.split("\t");
        for(String pkg:pkgs){
            if(pkg.equals(p[0]))continue;
            String other=pkg+"\t"+p[1];
            boolean sameName=selection.contains(other);
            if(sameName)collisions++;
            boolean matched=false;
            for(Patch v:patches)if(p[1].equals(v.getName()))
                for(Compatibility c:v.getCompatibility())if(pkg.equals(c.getPackageName()))matched=true;
            if(matched!=expected.contains(other))fail++;
            cases++;
        }
    }
    if(cases!=2058||collisions!=20||fail!=0)throw new AssertionError("package+name "+cases+" "+collisions+" "+fail);
    System.out.println("KEYCHECK pairs="+cases+" overlap="+collisions+" mismatch="+fail);
    System.out.println("COMPAT "+args[1]+" pkgs="+pkgs.size()+" options="+selection.size()+" checks="+count+" accepted="+allow+" rejected="+deny+" recovery="+controls);
 }
}
