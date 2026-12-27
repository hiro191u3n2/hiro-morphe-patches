import java.lang.reflect.*;
public class SelectionGuards {
 static int n,accepted,blocked;
 static void exercise(String cls,String pkg,String v,String code)throws Exception{
     Method validate=Class.forName("app.hiro."+cls).getDeclaredMethod("validatePackage",String.class,String.class,String.class);
     validate.setAccessible(true);
     String[] packages={pkg,pkg+".clone","",null};
     String[] versions={v,v+" ",v+"1","",null};
     String[] codes={code,"0"+code,String.valueOf(Long.parseLong(code)+1),String.valueOf(Long.parseLong(code)-1),"",null};
     for(String p:packages)for(String ver:versions)for(String c:codes){
       boolean ok=pkg.equals(p)&&v.equals(ver)&&code.equals(c);
       boolean returned=true;
       try{validate.invoke(null,p,ver,c);}
       catch(InvocationTargetException ex){
        if(!(ex.getCause() instanceof IllegalStateException)&&!(ex.getCause() instanceof IllegalArgumentException))throw ex;
        returned=false;
       }
       if(ok!=returned)throw new AssertionError(pkg+" "+p+" "+ver+" "+c);
       if(returned)accepted++;else blocked++;
       n++;
     }
     validate.invoke(null,pkg,v,code);
     System.out.println("RECOVER "+pkg+" count=120");
 }
 public static void main(String[] args)throws Exception{
     exercise("quicksearch.patches.QuickSearchRecentsPatch","jp.ddo.sugihiro.quicksearch","0.4.5","36");
     for(String p:new String[]{"com.discord","com.discord.venus"})
         exercise("discord.patches.DiscordSendButtonPatch",p,"351.11 - Stable","351011");
     exercise("amazonreviews.patches.AmazonReviewPatch","com.amazon.mShop.android.shopping","32.19.0.100","1243250306");
     System.out.println("GUARDS "+n+" valid="+accepted+" rejected="+blocked+" recover=4");
 }
}
