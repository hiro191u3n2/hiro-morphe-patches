import java.util.*;
import com.arkivanov.decompose.router.stack.a;
import com.arkivanov.decompose.value.*;
import com.x.android.main.*;
import com.x.android.main.landing.g;
import com.x.main.api.landing.o1;
import com.x.navigation.*;
import kotlin.jvm.functions.Function0;
import app.hiro.newx.back.RootExit1248;

public class RootBack1248Test {
    static class Box extends b {
        Object value;
        Box(Object value) {this.value=value;}
        @Override public Object a() {return value;}
    }
    static class Dispatcher extends androidx.activity.h0 {
        androidx.activity.a0 callback;
        @Override public void a(androidx.activity.a0 callback) {this.callback=callback;}
    }
    static class Screen extends MainActivity {
        Dispatcher dispatcher=new Dispatcher();
        int finishes;
        public Dispatcher getOnBackPressedDispatcher() {return dispatcher;}
        public void finishAndRemoveTask(){finishes++;}
        public boolean isFinishing(){return finishes>0;}
    }
    static class Landing implements g {
        me tab;
        List<?> nested=Collections.emptyList();
        Function0<?> complete;
        boolean reject;
        public d c(){return new Box(nested);}
        public o1 q(){return () -> tab;}
        public void d(me requested,Function0<?> complete) {
            check(requested==me.HOME);
            if(reject) throw new IllegalArgumentException();
            this.complete=complete;
        }
    }
    static class Case {
        final Screen screen=new Screen();
        final Landing landing=new Landing();
        final a stack=stack(new ne(),null);
        Case(me tab) {
            landing.tab=tab;
            db root=new db();root.m0=landing;root.y0=new Box(stack);
            lz0 child=new lz0();child.a=root;
            screen.n=new uz0();screen.n.u=new Box(stack(null,child));
            RootExit1248.install(screen);
            androidx.activity.n.fallbacks=0;
        }
        void back(){screen.dispatcher.callback.handleOnBackPressed();}
        void delegated(){back();check(screen.finishes==0 && androidx.activity.n.fallbacks==1 && landing.complete==null);}
    }
    static a stack(Object config,Object child) {
        a stack=new a();stack.b=new ArrayList<>();stack.a=new com.arkivanov.decompose.b();
        stack.a.a=config;stack.a.b=child;return stack;
    }
    static void check(boolean yes){if(!yes)throw new AssertionError();}
    public static void main(String[] args) {
        Case home=new Case(me.HOME);home.back();check(home.screen.finishes==1);home.back();check(home.screen.finishes==1);
        for(me tab:Arrays.asList(me.EXPLORE,me.NOTIFICATIONS,me.DM)) {
            Case other=new Case(tab);other.back();check(other.screen.finishes==0 && other.landing.complete!=null);
            other.back();other.landing.complete.invoke();check(other.screen.finishes==1);
        }
        Case unsupported=new Case(me.GROK);unsupported.delegated();
        Case nested=new Case(me.HOME);nested.landing.nested=Arrays.asList("profile");nested.delegated();
        Case detail=new Case(me.DM);detail.stack.b=Arrays.asList("landing");detail.delegated();
        Case route=new Case(me.HOME);route.stack.a.a=new Object();route.delegated();
        Case login=new Case(me.HOME);login.screen.n=null;login.delegated();
        Case refusal=new Case(me.EXPLORE);refusal.landing.reject=true;refusal.back();check(refusal.screen.finishes==1);
        System.out.println("PASS: four root tabs, deferred native Home selection, repeat Back, other tab, nested stack, detail, non-landing destination, logged-out shell, rejected home selection.");
    }
}
