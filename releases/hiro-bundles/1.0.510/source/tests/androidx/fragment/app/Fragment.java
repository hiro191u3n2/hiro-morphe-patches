package androidx.fragment.app;
import android.view.View;
import X.Q0he;
public class Fragment {
 public FragmentActivity host;
 public Fragment parent;
 public Q0he children=new Q0he();
 public boolean resumed=true,visible=true,added=true,removing=false;
 public View view=new View();
 public void attach(FragmentActivity a, Fragment p){
   host=a; parent=p; view.root=a.getWindow().getDecorView();
   getParentFragmentManager().list.add(this);
 }
 public FragmentActivity getActivity(){return host;}
 public Fragment getParentFragment(){return parent;}
 public Q0he getParentFragmentManager(){return parent==null?host.manager:parent.children;}
 public Q0he getChildFragmentManager(){return children;}
 public boolean isResumed(){return resumed;}
 public boolean isVisible(){return visible;}
 public boolean isAdded(){return added;}
 public boolean isRemoving(){return removing;}
 public View getView(){return view;}
}
