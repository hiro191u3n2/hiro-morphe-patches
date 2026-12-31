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
stub("wl6.g","class g{public boolean e(android.view.View v,java.util.Set s,ul6.f f){return false;}public static boolean g(android.view.View root,ul6.i[] args){return true;}}")
stub('android.content.res.ColorStateList','class ColorStateList{}')
stub('android.content.res.Configuration','class Configuration{public int mode;public Configuration(){} public Configuration(Configuration c){mode=c.mode;}public boolean equals(Configuration c){return c!=null&&mode==c.mode;}}')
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
 public Drawable mutate(){return this;}public void invalidateSelf(){} public void setColorFilter(int c, android.graphics.PorterDuff.Mode m){if(c!=0xff000000||m!=android.graphics.PorterDuff.Mode.SRC_IN)throw new AssertionError();filter=new android.graphics.ColorFilter();}public boolean state;public android.graphics.ColorFilter filter;
 public boolean isStateful(){return state;}
 public android.graphics.ColorFilter getColorFilter(){return filter;}
}''')
stub('android.graphics.drawable.ColorDrawable','class ColorDrawable extends Drawable {public int c;public ColorDrawable(int c){this.c=c;}public int getColor(){return c;}public void setColor(int n){c=n;}}')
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
 public void setBackground(android.graphics.drawable.Drawable d){writes++;bg=d;}
 public void setBackgroundColor(int c){writes++;
  if(bg instanceof android.graphics.drawable.ColorDrawable) ((android.graphics.drawable.ColorDrawable)bg.mutate()).setColor(c);
  else bg=new android.graphics.drawable.ColorDrawable(c);
 }
 public View findViewById(int x){return x==id?this:null;}
 public boolean post(Runnable run){later=run;return true;}
}''')
stub('android.view.ViewGroup','''class ViewGroup extends View{
 public java.util.ArrayList<View> list=new java.util.ArrayList<>();
 public int getChildCount(){return list.size();}
 public View getChildAt(int i){return list.get(i);}
 public View findViewById(int x){if(x==id)return this;for(View v:list){View t=v.findViewById(x);if(t!=null)return t;}return null;}
}''')
stub('android.view.LayoutInflater','class LayoutInflater{public View inflate(int id,ViewGroup parent,boolean attach){return parent;}}')

stub("ul6.f","class f{}")
stub("android.os.Build","class Build{public static class VERSION{public static int SDK_INT=37;}}")
stub("android.widget.ImageView","class ImageView extends android.view.View{}")
stub("android.graphics.PorterDuff","class PorterDuff{public enum Mode{SRC_IN}}")
stub("android.graphics.Bitmap","""class Bitmap{
 public enum Config{HARDWARE,ARGB_8888}
 public Config config=Config.ARGB_8888;public boolean recycled;public int bottom=0xff111111,top=0;
 public int getWidth(){return 1080;}public int getHeight(){return 225;}public boolean isRecycled(){return recycled;}
 public Config getConfig(){return config;} public Bitmap copy(Config c,boolean m){Bitmap b=new Bitmap();b.top=top;b.bottom=bottom;return b;}
 public void recycle(){recycled=true;}
 public int getPixel(int x,int y){if(recycled||config==Config.HARDWARE)throw new AssertionError();return y<32?top:bottom;}
}""")
stub("android.graphics.drawable.BitmapDrawable","class BitmapDrawable extends Drawable{public android.graphics.Bitmap b=new android.graphics.Bitmap();public android.graphics.Bitmap getBitmap(){return b;}}")
stub("android.graphics.drawable.StateListDrawable","""class StateListDrawable extends Drawable{
 public int[][] states={{1},{2},{-3},{3,-2,4},{}};
 public Drawable[] drawables={new ColorDrawable(0xff223344),new ColorDrawable(0xff223344),new ColorDrawable(0xff223344),new ColorDrawable(0xff112244),new ColorDrawable(0xff111111)};
 public int mutations;
 public int getStateCount(){return states.length;}
 public int[] getStateSet(int i){return states[i];}
 public Drawable getStateDrawable(int i){return drawables[i];}
 public boolean isStateful(){return true;}
 public Drawable mutate(){mutations++;return this;}
}""")

stub('android.app.Activity','class Activity extends android.content.Context{public android.view.View root; public android.view.View findViewById(int id){return root.findViewById(id);}}')
stub('jp.naver.line.android.common.view.header.BottomAlignedImageView','class BottomAlignedImageView extends android.view.View{}')
stub('jp.naver.line.android.activity.chathistory.ChatHistoryActivity','class ChatHistoryActivity extends android.app.Activity{}')
for cls in ['la1.c','pc1.b','com.linecorp.line.chat.ui.impl.header.a','ol6.b']:
 stub(cls,'class '+cls.split('.')[-1]+'{}')
stub('bn1.q','class q{public void a(jp.naver.line.android.activity.chathistory.ChatHistoryActivity room,la1.c m,pc1.b b,com.linecorp.line.chat.ui.impl.header.a header,ol6.b skin){}}')
stub('of8.g','class g{public android.view.ViewGroup a; public void d(boolean active){}}')
