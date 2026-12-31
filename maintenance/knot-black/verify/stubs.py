from pathlib import Path as P
def stub(name, code):
 pkg,cls=name.rsplit('.',1)
 f=P('qa/black/stubs')/(name.replace('.','/')+'.java')
 f.parent.mkdir(exist_ok=True,parents=True)
 f.write_text('package '+pkg+'; public '+code+'\n')
k='app.zipper.knot.'

stub('android.content.Context','class Context {public String id="jp.naver.line.android",version="26.20.0";public String getPackageName(){return id;}}')
stub(k+'LineVersion','class LineVersion{public static String getVersionName(android.content.Context x){return x.version;}}')
stub(k+'LoadParam','class LoadParam { public ClassLoader classLoader=getClass().getClassLoader(); public String packageName="jp.naver.line.android",processName=packageName;}')
stub(k+'Knot','class Knot { public static io.github.libxposed.api.XposedInterface module; }')
stub(k+'Main','class Main { public static KnotConfig options=new KnotConfig(); }')
stub(k+'KnotConfig','class KnotConfig{public static class Item{public volatile boolean enabled;}public final Item useAmoledTheme=new Item();}')
stub(k+'SettingsStore','class SettingsStore{public static android.content.Context ctx=new android.content.Context();public static android.content.Context getContext(){return ctx;}}')
stub("ul6.i","class i{}")
stub("wl6.g","class g{public static boolean g(android.view.View root,ul6.i[] args){return true;}}")
stub('android.content.res.ColorStateList','class ColorStateList{}')
stub('android.content.res.Configuration','class Configuration{public int mode;public Configuration(){} public Configuration(Configuration c){mode=c.mode;}public boolean equals(Object o){return o instanceof Configuration c&&mode==c.mode;}}')
stub('android.content.res.XmlResourceParser','interface XmlResourceParser extends AutoCloseable {int next();int getAttributeResourceValue(String namespace,String key,int fallback);String getName();int getDepth();void close();}')
stub('android.content.res.Resources','''class Resources{
 public Configuration c=new Configuration();public int opens,closed;
 public Configuration getConfiguration(){return c;}
 public int getIdentifier(String n,String t,String p){return n.equals("primarySurface")?456:0;}
 public XmlResourceParser getLayout(int id){
  opens++;
  if(id==0x7f0e0300)throw new RuntimeException("no XML");
  return new XmlResourceParser(){
   int i=-1;
   public int next(){return ++i<6?2:1;}
   public String getName(){return "FrameLayout";}
   public int getDepth(){return i==0?1:2;}
   public int getAttributeResourceValue(String n,String k,int d){
    if(!n.equals("http://schemas.android.com/apk/res/android"))return d;
    if(k.equals("id"))return i==5?0:100+i;
    if(k.equals("background"))return i==2?789:i==1?456:0x7f061023;
    return d;
   }
   public void close(){closed++;}
  };
 }
}''')
stub('android.graphics.ColorFilter','class ColorFilter{}')
stub('android.graphics.drawable.Drawable','''class Drawable{
 public boolean state;public android.graphics.ColorFilter filter;
 public boolean isStateful(){return state;}
 public android.graphics.ColorFilter getColorFilter(){return filter;}
}''')
stub('android.graphics.drawable.ColorDrawable','class ColorDrawable extends Drawable {public int c;public ColorDrawable(int c){this.c=c;}public int getColor(){return c;}}')
stub('android.view.View','''class View {
 public int id; public int writes; public android.content.res.ColorStateList tint;
 public android.content.res.Resources resources=new android.content.res.Resources();
 public android.content.Context ctx=new android.content.Context();
 public android.graphics.drawable.Drawable bg=new android.graphics.drawable.ColorDrawable(0xff111111);
 public Runnable later;
 public int getId(){return id;}
 public android.content.Context getContext(){return ctx;}
 public android.content.res.Resources getResources(){return resources;}
 public android.graphics.drawable.Drawable getBackground(){return bg;}
 public android.content.res.ColorStateList getBackgroundTintList(){return tint;}
 public void setBackgroundColor(int c){writes++;bg=new android.graphics.drawable.ColorDrawable(c);}
 public View findViewById(int x){return x==id?this:null;}
 public boolean post(Runnable run){later=run;return true;}
}''')
stub('android.view.ViewGroup','''class ViewGroup extends View{
 public java.util.ArrayList<View> list=new java.util.ArrayList<>();
 public int getChildCount(){return list.size();}
 public View getChildAt(int i){return list.get(i);}
 public View findViewById(int x){if(x==id)return this;for(View v:list)if(v.id==x)return v;return null;}
}''')
stub('android.view.LayoutInflater','class LayoutInflater{public View inflate(int id,ViewGroup parent,boolean attach){return parent;}}')
