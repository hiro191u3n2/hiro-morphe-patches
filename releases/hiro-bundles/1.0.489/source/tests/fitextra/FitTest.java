package app.hiro.mxplay;
import android.os.Build;
import com.mxtech.videoplayer.ActivityScreen;

public final class FitTest {
    private static int cases, improved;
    static void check(int w, int h, int sw, int sh, boolean crop) {
        double width, height;
        double hByW = (double)sw*h/w;
        if (crop ? hByW >= sh : hByW <= sh) {
            width = sw;
            height = hByW;
        } else {
            width = (double)sh*w/h;
            height = sh;
        }
        int destW=(int)QualityFit.pixel(width), destH=(int)QualityFit.pixel(height);
        assert destW>=1 && destH>=1;
        assert crop ? destW>=sw && destH>=sh : destW<=sw && destH<=sh;
        assert destW==sw || destH==sh;
        assert Math.abs(destW-width)<=.5 && Math.abs(destH-height)<=.5;
        long oldError=Math.abs((long)(int)width*h-(long)(int)height*w);
        long newError=Math.abs((long)destW*h-(long)destH*w);
        assert newError<=oldError;
        if(newError<oldError) improved++;
        cases++;
    }
    public static void main(String[] argv) {
        int[][] content={{1920,1080},{3840,2160},{1280,720},{2160,3840},{720,480},{1000,1000},
                {2560,1080},{720,576},{8192,4320},{239,100},{854,480},{2560,1440}};
        for(int[] wh:content) for(int w=320;w<3600;w+=7)
            for(int h:new int[]{361,480,720,1080,1440,1441,1536,2340,3120}) {
                check(wh[0],wh[1],w,h,false);
                check(wh[0],wh[1],w,h,true);
            }
        assert QualityFit.pixel(810.5625)==811;
        assert QualityFit.pixel(2560)==2560;
        for(double x:new double[]{-1,0,0.9,Double.POSITIVE_INFINITY,Double.NaN,1e100})
            assert Double.compare(x,QualityFit.pixel(x))==0;
        ActivityScreen s=new ActivityScreen();
        assert !QualityFit.active(null);
        s.i0.R=4;
        assert QualityFit.active(s);
        s.o2=1280; s.p2=720;
        Build.MODEL="SM-S938Q";
        QualityFit.applied(s);
        assert s.b0.cancelled==0 && s.o2==1280;
        Build.MODEL="SM-S948Q";
        s.i0.R=2;
        QualityFit.applied(s);
        assert s.b0.cancelled==0 && s.p2==720;
        s.i0.R=4;
        QualityFit.applied(s);
        assert s.b0.cancelled==1 && s.b0.code==5 && s.o2==0 && s.p2==0;
        QualityFit.applied(s);
        assert s.b0.cancelled==1;
        System.out.println("Geometry cases="+cases+" lower aspect error="+improved+" worse=0; pending resize tests passed");
    }
}
