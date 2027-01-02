package hiro.swiftkey;
public class SpaceCases{
 static int n;
 static void one(String text,final String key,int state,String typed,boolean commit,boolean handled){
  ec0.f e=new ec0.f();
  e.a=e.token=text;e.b=e.c=e.j.entry.e=text.length();e.i.d=e.j.entry;
  wb0.n0 field=new wb0.n0();field.b.a=e;
  if(state==1)field.b.e.Y=true;
  if(state==2)e.b=0;
  if(state==3)field.f=false;
  if(state==4)e.i.d=new Object();
  if(state==5)((ec0.y)e.j.entry.b).k=5;
  if(state==6)field.b.a=new ec0.f();
  ac0.b.n=0;ac0.b.value=null;
  boolean r=SpaceConversion.handle(new yb0.c0(){public String c(){return key;}public boolean i(){return false;}public boolean k(){return true;}},e,field,text);
  if(r!=handled||!java.util.Objects.equals(typed,field.sent)||ac0.b.n!=(commit?1:0)||commit&&!text.equals(ac0.b.value))
    throw new AssertionError(text+" key=["+key+"] mode "+state+" result "+r+" commit "+ac0.b.n+" space ["+field.sent+"] value "+ac0.b.value);
  n++;
 }
 public static void main(String[] args){
  for(String key:new String[]{" ","　"}){
   one("hello",key,0,null,true,true);
   one("映画",key,0,key,false,true);
   one("あした",key,0,key,false,true);
   one("😀",key,0,key,false,true);
   for(int x=1;x<=6;x++)one("hello",key,x,key,false,true);
  }
  for(String key:new String[]{"a","\n","!",""})one("test",key,0,null,false,false);
  System.out.println("PASS space="+n);
 }
}