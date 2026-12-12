import java.util.*;
import com.arkivanov.decompose.router.stack.a;
import com.arkivanov.decompose.value.*;
import com.x.android.main.*;
import com.x.android.main.landing.g;
import com.x.main.api.landing.p1;
import com.x.navigation.*;
import kotlin.jvm.functions.Function0;
import app.hiro.newx.back.RootExit1250;

public class RootBack1250Test {
    static class Box extends b {
        Object value;
        Box(Object value) {this.value=value;}
        @Override public Object b() {return value;}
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
        ef tab;
        List<?> nested=Collections.emptyList();
        Function0<?> complete;
        boolean reject;
        public d c(){return new Box(nested);}
        public p1 q(){return () -> tab;}
        public void e(ef requested,Function0<?> complete) {
            check(requested==ef.HOME);
            if(reject) throw new IllegalArgumentException();
            this.complete=complete;
        }
    }
    static class Case {
        final Screen screen=new Screen();
        final Landing landing=new Landing();
        final a stack=stack(new ff(),null);
        Case(ef tab) {
            landing.tab=tab;
            lb root=new lb();root.s0=landing;root.F0=new Box(stack);
            rz0 child=new rz0();child.a=root;
            screen.o=new a01();screen.o.u=new Box(stack(null,child));
            RootExit1250.install(screen);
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
        Case home=new Case(ef.HOME);home.back();check(home.screen.finishes==1);home.back();check(home.screen.finishes==1);
        for(ef tab:Arrays.asList(ef.EXPLORE,ef.NOTIFICATIONS,ef.DM)) {
            Case other=new Case(tab);other.back();check(other.screen.finishes==0 && other.landing.complete!=null);
            other.back();other.landing.complete.invoke();check(other.screen.finishes==1);
        }
        Case unsupported=new Case(ef.GROK);unsupported.delegated();
        Case nested=new Case(ef.HOME);nested.landing.nested=Arrays.asList("profile");nested.delegated();
        Case detail=new Case(ef.DM);detail.stack.b=Arrays.asList("landing");detail.delegated();
        Case route=new Case(ef.HOME);route.stack.a.a=new Object();route.delegated();
        Case login=new Case(ef.HOME);login.screen.o=null;login.delegated();
        Case refusal=new Case(ef.EXPLORE);refusal.landing.reject=true;refusal.back();check(refusal.screen.finishes==1);
        System.out.println("PASS: four root tabs, deferred native Home selection, repeat Back, other tab, nested stack, detail, non-landing destination, logged-out shell, rejected home selection.");
    }
}
