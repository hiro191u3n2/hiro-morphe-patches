package hiro.berry;
import android.webkit.*;
import android.os.Build;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowWebView;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,manifest=Config.NONE)
public class HistoryTest {
 static final String H="internal://start-page", Z="about:blank", A="https://one.example/a", B="https://two.example/b", C="https://three.example/", F="https://one.example/a#fragment";
 static class RangeWebView extends WebView {
   RangeWebView(){super(RuntimeEnvironment.getApplication());}
   boolean deny,missing,redirect;
   // Robolectric 4.18.1 ShadowWebView implements goBackOrForward but not the corresponding range predicate.
   public boolean canGoBackOrForward(int delta) {
     WebBackForwardList s=copyBackForwardList();
     int i=s.getCurrentIndex()+delta; return !deny&&i>=0&&i<s.getSize();
   }
   public WebBackForwardList copyBackForwardList(){
     if(missing)throw new IllegalStateException();
     WebBackForwardList list=super.copyBackForwardList();
     if(!redirect)return list;
     // Robolectric's standard history always makes original URL equal to URL.
     return new WebBackForwardList() {
       public int getSize(){return list.getSize();}
       public int getCurrentIndex(){return list.getCurrentIndex();}
       public WebHistoryItem getCurrentItem(){return getItemAtIndex(getCurrentIndex());}
       public WebHistoryItem getItemAtIndex(int i){
         WebHistoryItem item=list.getItemAtIndex(i);
         if(item==null||!HistoryTest.Z.equals(item.getUrl()))return item;
         return new WebHistoryItem(){
           public String getUrl(){return HistoryTest.Z;}
           public String getOriginalUrl(){return A;}
           public String getTitle(){return item.getTitle();}
           public int getId(){return item.getId();}
           public android.graphics.Bitmap getFavicon(){return item.getFavicon();}
           protected WebHistoryItem clone(){return this;}
         };
       }
       protected WebBackForwardList clone(){return this;}
     };
   }
 }
 RangeWebView w;
 ShadowWebView shadow;
 @Before public void init(){assertEquals(37,Build.VERSION.SDK_INT);w=new RangeWebView();shadow=Shadow.extract(w);}
 @After public void cleanup(){assertFalse(shadow.wasClearHistoryCalled());w.destroy();}
 void add(String... urls){for(String u:urls)shadow.pushEntryToHistory(u);}
 void check(boolean root,boolean empty, String previous,int offset){
   String url=w.getUrl();
   assertEquals(root,StartPageHistory.atRoot(w));assertEquals(empty,StartPageHistory.emptyStart(w));
   StartPageHistory target=StartPageHistory.previous(w);
   assertEquals(url,w.getUrl());
   if(previous==null)assertNull(target);
   else{assertNotNull(target);assertEquals(previous,target.url);assertEquals(offset,target.offset);w.goBackOrForward(target.offset);assertEquals(previous,w.getUrl());}
 }
 @Test public void noEntries(){check(false,false,null,0);}
 @Test public void directPage(){add(A);check(true,false,null,0);}
 @Test public void onlyStart(){add(H);check(true,true,null,0);}
 @Test public void onlyBlank(){add(Z);check(true,true,null,0);}
 @Test public void startBeforePage(){add(H,A);check(true,false,null,0);}
 @Test public void blankBeforePage(){add(Z,A);check(true,false,null,0);}
 @Test public void multiplePlaceholders(){add(H+"/",Z,H,B);check(true,false,null,0);}
 @Test public void normalBack(){add(H,A,B);check(false,false,null,0);w.goBack();assertEquals(A,w.getUrl());check(true,false,null,0);}
 @Test public void skipMiddle(){add(A,H,B);check(false,false,A,-2);}
 @Test public void skipMultiple(){add(A,B,H,Z,H+"/",C);check(false,false,B,-4);check(false,false,null,0);}
 @Test public void preserveAnchor(){add(A,F);check(false,false,null,0);w.goBack();assertEquals(A,w.getUrl());}
 @Test public void preserveQuery(){add(H+"?p=123",A);check(false,false,null,0);}
 @Test public void preserveFragment(){add(Z+"#blocked",A);check(false,false,null,0);}
 @Test public void preserveFile(){add("file:///a",H,A);check(false,false,null,0);}
 @Test public void refuseUnavailableOffset(){add(A,H,B);w.deny=true;check(false,false,null,0);}
 @Test public void preserveForward(){add(H,A);w.goBack();check(true,false,null,0);assertTrue(w.canGoForward());w.goForward();assertEquals(A,w.getUrl());}
 @Test public void brokenSnapshot(){add(H,A);w.missing=true;check(false,false,null,0);}
 @Test public void redirectBeforePage(){w.redirect=true;add(Z,B);check(false,false,null,0);}
 @Test public void redirectAsOnlyPage(){w.redirect=true;add(Z);check(true,false,null,0);}
 @Test public void refuseSkippingRedirect(){w.redirect=true;add(A,Z,B);check(false,false,null,0);}
 @Test public void preserveSameSiteNavigation(){add(H,A,A+"?page=2");check(false,false,null,0);w.goBack();assertEquals(A,w.getUrl());check(true,false,null,0);}
 @Test public void preserveRepeatedUrl(){add(H,A,A);check(false,false,null,0);}
 @Test public void skipToFragment(){add(A,F,H,B);check(false,false,F,-2);}
 @Test public void forwardAfterSkip(){add(H,A,H,Z,B);check(false,false,A,-3);assertTrue(w.canGoForward());w.goBackOrForward(+3);assertEquals(B,w.getUrl());}
 @Test public void differentCase(){add("InTeRnAl://StArT-pAgE/","ABOUT:BLANK",B);check(true,false,null,0);}
 @Test public void nullWeb(){assertNull(StartPageHistory.previous(null));assertFalse(StartPageHistory.atRoot(null));assertFalse(StartPageHistory.emptyStart(null));}
 @Test public void contradictoryHistory(){add(A);shadow.setCanGoBack(true);check(false,false,null,0);}
}
