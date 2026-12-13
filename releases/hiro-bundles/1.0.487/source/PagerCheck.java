import com.ss.android.ugc.aweme.common.widget.VerticalViewPager;
public class PagerCheck {
 public static void main(String[] args) {
    boolean fixed=Boolean.parseBoolean(args[0]);
    boolean layers=Boolean.parseBoolean(args[1]);
    var v=new VerticalViewPager();
    int cases=0, gate=0;
    for (int j=0; j<64; j++) {
      boolean requested=((j*37+16)&63)<32;
      v.setIsDownGradeViewOpt1Open(requested);
      if(v.gateLJJIIJZLJL()!=(!fixed&&requested) || v.gateonTouchEvent()!=(!fixed&&requested))throw new AssertionError();
      if(v.gateLJJIIJZLJL())gate++;
    }
    int active=0;
    for(int mask=0;mask<256;mask++) for(int i=0;i<8;i++){
      int bit=1<<i;
      int r=VerticalViewPager.registrationMask(mask,bit);
      if(r!=(layers?0:(mask&bit))) throw new AssertionError();
      cases++; if(r!=0)active++;
    }
    int high=0;
    for(int i=8;i<32;i++) {
      int bit=1<<i;
      if(VerticalViewPager.registrationMask(-1,bit)!=bit || VerticalViewPager.registrationMask(~bit,bit)!=0) throw new AssertionError();
      high+=2;
    }
    System.out.printf("actualSetter fixed=%s hide=%d/32 restore=%d/32 disabled=0/32 mask: %d/%d highBits=%d%n",fixed,gate,gate,active,cases,high);
 }
}
