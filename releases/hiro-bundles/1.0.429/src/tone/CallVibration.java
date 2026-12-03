package app.zipper.knot;

final class CallVibration {
    static final int ANSWER=1, END=2;
    private String connected;
    private boolean first=true;

    synchronized int update(String id, boolean freeCall, boolean live, boolean idle, boolean outgoing) {
        int events=0;
        if(connected!=null && (idle || (live && !connected.equals(id)))) {
            events|=END;
            connected=null;
        }
        if(live && freeCall && id!=null && !id.equals(connected)) {
            connected=id;
            if(!first && outgoing)events|=ANSWER;
        }
        first=false;
        return events;
    }
}
