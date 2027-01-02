package hiro.swiftkey;
import java.util.*;
import java.nio.file.*;
public class Suite {
 public static void main(String[] args)throws Exception{
 for(String p:args){
  int n=0,total=0,next=0,ends=0,full=0;
  for(String line:Files.readAllLines(Paths.get(p))){
   String[] a=line.split("\t");String keys=a[2],truth=a[4];
   int kind=Integer.parseInt(a[1]);
   if(kind==0){
     full++;
     if(Boost268.stop(Boost268.row(keys))>=22)ends++;
     if(truth.equals(Shared263.read(a[3])))n++;
   }
   if(kind>=7){total++;if(Boost268.future(Boost268.row(keys),truth.substring(keys.length()))>0)next++;}
   int d=Boost268.distance(keys,truth);
   if((kind==0)!=(d==0))throw new AssertionError(line);
  }
  System.out.println("HOST "+p+" read="+n+" end="+ends+"/"+full+" continuation="+next+"/"+total);
 }
 System.out.println("tail "+Shared263.read("る")+" "+Shared263.read("ない")+" "+Shared263.read("た"));
 }
}
