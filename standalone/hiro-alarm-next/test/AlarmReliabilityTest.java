package app.hiro.clocknext;

import android.app.AlarmManager;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class AlarmReliabilityTest {
    private Context context;
    private TimeZone originalZone;
    @Before public void setup() {
        context=RuntimeEnvironment.getApplication();
        originalZone=TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));
        Timetable.prefs(context).edit().clear().putBoolean(CountdownOverlay.PREFERENCE,false).commit();
    }
    @After public void restoreZone(){TimeZone.setDefault(originalZone);}

    private static Alarm weekly(String id, long due, int mask) {
        ZonedDateTime date=Instant.ofEpochMilli(due).atZone(ZoneId.systemDefault());
        Alarm alarm=new Alarm(id);
        alarm.days=mask; alarm.hour=date.getHour(); alarm.minute=date.getMinute(); alarm.due=due;
        return alarm;
    }

    @Test public void longShutdownStillDeliversTodaysRecentRepeatOnce() {
        long now=System.currentTimeMillis(), recent=now/60000*60000-2*60000;
        int weekday=1<<(Instant.ofEpochMilli(recent).atZone(ZoneId.systemDefault()).getDayOfWeek().getValue()-1);
        Alarm alarm=weekly("weekly",recent-14*86400000L,weekday);
        Timetable.store(context,alarm);
        for(String action: new String[]{Intent.ACTION_LOCKED_BOOT_COMPLETED,Intent.ACTION_BOOT_COMPLETED}){
            assertTrue(Timetable.reconcile(context,action));
            assertEquals("recent scheduled occurrence after a two-week shutdown",recent,Timetable.load(context,alarm.id).due);
        }
        assertFalse(Timetable.fire(context,alarm.id,alarm.due,now));
        assertTrue(Timetable.fire(context,alarm.id,recent,now));
        assertFalse(Timetable.fire(context,alarm.id,recent,now));
    }

    @Test public void oldStopCannotSilenceAnotherOccurrenceAtIdenticalWallTime() {
        long slot=System.currentTimeMillis()/60000*60000;
        Alarm alarm=weekly("repeat",slot,127);
        Timetable.install(context,alarm);
        assertTrue(Timetable.fire(context,alarm.id,slot,slot));
        long oldStop=Timetable.load(context,alarm.id).ringing;
        assertTrue(Timetable.finish(context,alarm.id,oldStop,false,slot));
        Alarm off=Timetable.load(context,alarm.id); off.enabled=false; assertTrue(Timetable.save(context,off));
        Alarm on=Timetable.load(context,alarm.id); on.enabled=true; assertTrue(Timetable.save(context,on));
        // The user rolled the clock back and explicitly armed the same local slot again.
        Alarm rearmed=Timetable.load(context,alarm.id);
        Timetable.cancel(context,rearmed);
        rearmed.due=slot;Timetable.install(context,rearmed);
        assertEquals(slot,context.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
        assertTrue(Timetable.fire(context,alarm.id,slot,slot));
        Alarm second=Timetable.load(context,alarm.id);
        assertFalse("previous notification stopped the newly armed occurrence",Timetable.finish(context,alarm.id,oldStop,false,slot));
        assertEquals(slot,second.firedAt());
        assertTrue(Timetable.finish(context,alarm.id,second.ringing,false,slot));
    }

    @Test public void endOfSnoozesDoesNotRingTwiceOnFallbackSunday() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
        ZoneId zone=ZoneId.systemDefault();
        ZonedDateTime first=LocalDateTime.parse("2026-11-01T01:04").atZone(zone);
        long slot=first.toInstant().toEpochMilli();
        Alarm weekly=weekly("sunday",slot,64);
        Timetable.install(context,weekly);
        assertTrue(Timetable.fire(context,weekly.id,slot,slot));
        Alarm last=Timetable.load(context,weekly.id);
        // Ten prompt stops finish before the second 01:04.
        last.snoozeNumber=10; Timetable.store(context,last);
        assertTrue(Timetable.finish(context,last.id,last.ringing,false,slot+50*60000));
        assertEquals(first.plusWeeks(1).toInstant().toEpochMilli(),Timetable.load(context,last.id).due);
        Alarm fresh=weekly("new",slot,64);
        assertEquals(first.withLaterOffsetAtOverlap().toInstant().toEpochMilli(),fresh.next(first.toInstant(),zone));
    }

    @Test public void redeliveredWidgetOnCannotTurnTheAlarmOff() {
        Alarm alarm=new Alarm("from-home");alarm.enabled=false;Timetable.store(context,alarm);
        Timetable.prefs(context).edit().putString(AlarmWidget.key(18),alarm.id).commit();
        Intent on=Timetable.identity(context,AlarmWidget.class,AlarmWidget.TOGGLE,alarm.id,18)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,18).putExtra("enabled",true);
        AlarmWidget widget=new AlarmWidget(); widget.onReceive(context,on);
        long due=Timetable.load(context,alarm.id).due;
        widget.onReceive(context,on);
        assertTrue(Timetable.load(context,alarm.id).enabled);
        assertTrue(due>0); assertEquals(due,Timetable.load(context,alarm.id).due);
    }

    @Test public void damagedVolumeBackupDoesNotBlockAnotherStreamsRestoreOrColdOpen() {
        SharedPreferences prefs=context.createDeviceProtectedStorageContext().getSharedPreferences("ring_volume",0);
        String music=Integer.toString(AudioManager.STREAM_MUSIC), alarm=Integer.toString(AudioManager.STREAM_ALARM);
        prefs.edit().putString(music,"unreadable").putInt(alarm,3).putBoolean(alarm+"mute",false).commit();
        Reconcile.onOpen(context);
        assertFalse(prefs.contains(music));assertFalse(prefs.contains(alarm));
        assertEquals(3,context.getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_ALARM));
    }

    @Test public void partialCountdownRecordStillOffersAWorkingStop() {
        SharedPreferences prefs=context.createDeviceProtectedStorageContext().getSharedPreferences("countdown",0);
        prefs.edit().putInt("phase",Countdown.RINGING).putLong("generation",12)
            .putLong("duration",30000).putLong("wallDeadline",System.currentTimeMillis()).commit();
        Countdown interrupted=Countdown.read(context);
        assertNotNull(interrupted.ringingAlarm());
        assertTrue(interrupted.dismiss(context,interrupted.ringingAlarm().ringing));
        assertTrue(Countdown.read(context).start(context,1000));
    }

    @Test public void calendarAgreesWithAnIndependentMinuteIndex() {
        // The oracle indexes actual instants. It never calls Alarm.next or constructs a zoned alarm.
        int checked=0;
        for(String name:new String[]{"Asia/Tokyo","America/New_York","Australia/Lord_Howe"}){
            ZoneId zone=ZoneId.of(name);
            for(LocalDate week:new LocalDate[]{LocalDate.of(2024,2,26),LocalDate.of(2026,12,28)}){
                long start=week.atStartOfDay(zone).toInstant().toEpochMilli();
                for(int minuteOfDay:new int[]{0,64,451,1439}){
                    List<Long> slots=new ArrayList<>();
                    List<Integer> weekdays=new ArrayList<>();
                    for(int minute=0;minute<15*1440;minute++){
                        long cursor=start+minute*60000L;
                        ZonedDateTime local=Instant.ofEpochMilli(cursor).atZone(zone);
                        if(local.getHour()*60+local.getMinute()!=minuteOfDay)continue;
                        slots.add(cursor);weekdays.add(1<<(local.getDayOfWeek().getValue()-1));
                    }
                    Alarm alarm=new Alarm("calendar");
                    alarm.hour=minuteOfDay/60;alarm.minute=minuteOfDay%60;
                    for(int day=0;day<7;day++)for(int mask=0;mask<128;mask++)for(long delta:new long[]{-1,0,1}){
                        alarm.days=mask;
                        long from=slots.get(day)+delta;
                        int i=day;
                        while(slots.get(i)<=from || (mask!=0 && (weekdays.get(i)&mask)==0))i++;
                        assertEquals(slots.get(i).longValue(),alarm.next(Instant.ofEpochMilli(from),zone));
                        checked++;
                    }
                }
            }
        }
        assertEquals(64512,checked);
    }

    @Test public void timezoneTransitionsHandleSkippedAndRepeatedLocalMinutes() {
        String[][] slots={
            {"America/New_York","2026-03-08T06:58:00Z","02:15","2026-03-08T07:15:00Z"},
            {"America/New_York","2026-11-01T05:10:00Z","01:09","2026-11-01T06:09:00Z"},
            {"Australia/Lord_Howe","2026-10-03T15:29:00Z","02:10","2026-10-03T15:40:00Z"},
            {"Australia/Lord_Howe","2026-04-04T14:56:00Z","01:55","2026-04-04T15:25:00Z"}
        };
        for(String[] row:slots){
            Alarm alarm=new Alarm("transition"); LocalTime time=LocalTime.parse(row[2]);
            alarm.hour=time.getHour(); alarm.minute=time.getMinute(); alarm.days=127;
            assertEquals(row[0],Instant.parse(row[3]).toEpochMilli(),alarm.next(Instant.parse(row[1]),ZoneId.of(row[0])));
        }
    }

    @Test public void randomizedCountdownSequencesMatchIndependentStateAndActualReservations() {
        checkCountdownSequences(81011L,48,80,false);
    }

    @Test public void randomizedCountdownKeepsTheRightReservationAcrossFailedWrites() {
        checkCountdownSequences(20261204L,64,160,true);
    }

    private void checkCountdownSequences(long seedBase,int trials,int steps,boolean interruptWrites) {
        AlarmManager manager=context.getSystemService(AlarmManager.class);
        int failedStarts=0,failedRestarts=0,failedPauses=0,failedResets=0;
        for(int seed=0;seed<trials;seed++){
            Random random=new Random(seedBase+seed);
            SharedPreferences prefs=context.createDeviceProtectedStorageContext().getSharedPreferences("countdown",0);
            prefs.edit().clear().commit();
            int phase=Countdown.IDLE;
            long remaining=0,duration=0,token=0;
            for(int step=0;step<steps;step++){
                Countdown app=Countdown.read(context);
                String where="seed="+seed+" step="+step;
                long ms=(1+random.nextInt(12))*1000;
                boolean refuse=interruptWrites && random.nextInt(4)==0;
                switch(random.nextInt(12)){
                    case 0: case 1:
                        boolean canStart=phase==Countdown.IDLE || phase==Countdown.PAUSED;
                        if(canStart && refuse){
                            assertThrows(where,IllegalStateException.class,()->app.start(refuseNextWrite("countdown"),ms));
                            failedStarts++;break;
                        }
                        assertEquals(where,canStart,app.start(context,ms));
                        if(canStart){
                            if(phase==Countdown.IDLE)remaining=duration=ms;
                            phase=Countdown.RUNNING;token++;
                        }
                        break;
                    case 2:
                        if(phase==Countdown.RUNNING && remaining==0){
                            var requests=Shadows.shadowOf(RuntimeEnvironment.getApplication());
                            while(requests.getNextStartedService()!=null){ /* Earlier steps may also have requested expiry. */ }
                            assertFalse(where,app.restart(context,ms));
                            Intent expiry=requests.getNextStartedService();
                            assertNotNull(where,expiry);
                            assertEquals(where,RingService.class.getName(),expiry.getComponent().getClassName());
                            assertEquals(where,Timetable.FIRE,expiry.getAction());
                            assertEquals(where,Countdown.ID,expiry.getStringExtra("id"));
                            assertEquals(where,token,expiry.getLongExtra("stamp",-1));
                            break;
                        }
                        boolean canRestart=phase==Countdown.RUNNING || phase==Countdown.PAUSED;
                        if(canRestart && refuse){
                            assertThrows(where,IllegalStateException.class,()->app.restart(refuseNextWrite("countdown"),ms));
                            failedRestarts++;break;
                        }
                        assertEquals(where,canRestart,app.restart(context,ms));
                        if(canRestart){phase=Countdown.RUNNING;remaining=duration=ms;token++;}
                        break;
                    case 3:
                        if(refuse && phase==Countdown.RUNNING && remaining>0){
                            assertFalse(where,app.pause(refuseNextWrite("countdown")));failedPauses++;break;
                        }
                        app.pause(context);
                        if(phase==Countdown.RUNNING && remaining>0)phase=Countdown.PAUSED;
                        break;
                    case 4:
                        if(refuse && phase!=Countdown.RINGING){
                            assertFalse(where,app.reset(refuseNextWrite("countdown")));failedResets++;break;
                        }
                        app.reset(context);
                        if(phase!=Countdown.RINGING){
                            if(phase==Countdown.IDLE)duration=0;
                            phase=Countdown.IDLE;remaining=duration;
                        }
                        break;
                    case 5: case 6: case 7:
                        ShadowSystemClock.advanceBy(Duration.ofMillis(ms));
                        if(phase==Countdown.RUNNING)remaining=Math.max(0,remaining-ms);
                        break;
                    case 8:
                        boolean due=phase==Countdown.RUNNING && remaining==0;
                        assertEquals(where,due,Timetable.fire(context,Countdown.ID,token,System.currentTimeMillis()));
                        if(due)phase=Countdown.RINGING;
                        break;
                    case 9:
                        assertEquals(where,phase==Countdown.RINGING,
                            Timetable.finish(context,Countdown.ID,token,false,System.currentTimeMillis()));
                        if(phase==Countdown.RINGING){phase=Countdown.IDLE;remaining=duration;}
                        break;
                    case 10:
                        assertFalse(where,Timetable.fire(context,Countdown.ID,token-1,System.currentTimeMillis()));
                        assertFalse(where,Timetable.finish(context,Countdown.ID,token-1,false,System.currentTimeMillis()));
                        break;
                    default:
                        if(phase==Countdown.RUNNING)app.reconcile(context,null);
                }
                Countdown reloaded=Countdown.read(context);
                assertEquals(where,phase,reloaded.phase);assertEquals(where,token,reloaded.generation);
                assertEquals(where,duration,reloaded.duration);assertEquals(where,remaining,reloaded.left());
                var alarms=Shadows.shadowOf(manager).getScheduledAlarms();
                assertEquals(where,phase==Countdown.RUNNING?1:0,alarms.size());
                if(phase==Countdown.RUNNING){
                    var alarm=alarms.get(0);
                    assertEquals(where,AlarmManager.RTC_WAKEUP,alarm.getType());assertNotNull(alarm.getAlarmClockInfo());
                    Intent intent=Shadows.shadowOf(alarm.operation).getSavedIntent();
                    assertEquals(where,token,intent.getLongExtra("stamp",-1));
                    assertEquals(where,Timetable.FIRE,intent.getAction());
                }
            }
            Countdown timer=Countdown.read(context);
            if(timer.phase==Countdown.RINGING)timer.dismiss(context,timer.ringing);else timer.reset(context);
        }
        if(interruptWrites)assertTrue(failedStarts>0 && failedRestarts>0 && failedPauses>0 && failedResets>0);
    }

    private Context refuseNextWrite(String file) {
        Context protectedStorage=context.createDeviceProtectedStorageContext();
        SharedPreferences original=protectedStorage.getSharedPreferences(file,0);
        java.util.concurrent.atomic.AtomicBoolean refuse=new java.util.concurrent.atomic.AtomicBoolean(true);
        SharedPreferences wrapped=(SharedPreferences)java.lang.reflect.Proxy.newProxyInstance(
            getClass().getClassLoader(),new Class<?>[]{SharedPreferences.class},(p,method,args)->{
                if(!method.getName().equals("edit"))return method.invoke(original,args);
                SharedPreferences.Editor editor=original.edit();
                return java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{SharedPreferences.Editor.class},(proxy,edit,values)->{
                        Object result=edit.invoke(editor,values);
                        if(edit.getName().equals("commit") && refuse.getAndSet(false))return false;
                        return result==editor?proxy:result;
                    });
            });
        return new android.content.ContextWrapper(context){
            @Override public Context createDeviceProtectedStorageContext(){
                return new android.content.ContextWrapper(protectedStorage){
                    @Override public SharedPreferences getSharedPreferences(String name,int mode){
                        return file.equals(name)?wrapped:super.getSharedPreferences(name,mode);
                    }
                };
            }
        };
    }

    @Test public void failedDiskWriteWhileChangingTimeKeepsOriginalSystemReservation() {
        Alarm first=new Alarm("before");first.hour=5;assertTrue(Timetable.save(context,first));
        Alarm edited=Timetable.load(context,first.id);edited.hour=8;
        assertFalse(Timetable.save(refuseNextWrite("alarms"),edited));
        assertEquals(first.due,Timetable.load(context,first.id).due);
        var alarms=Shadows.shadowOf(context.getSystemService(AlarmManager.class)).getScheduledAlarms();
        assertEquals(1,alarms.size());assertEquals(first.due,alarms.get(0).getTriggerAtMs());
    }

    @Test public void failedDiskWriteWhileReplacingCountdownKeepsOldRun() {
        Countdown old=Countdown.read(context);assertTrue(old.start(context,3000));
        try {
            assertFalse(Countdown.read(context).restart(refuseNextWrite("countdown"),24000));
        }catch(IllegalStateException refused){/* The timer page displays this registration error. */}
        Countdown actual=Countdown.read(context);
        assertEquals(old.generation,actual.generation);assertEquals(old.deadline,actual.deadline);
        var alarms=Shadows.shadowOf(context.getSystemService(AlarmManager.class)).getScheduledAlarms();
        assertEquals(1,alarms.size());
        assertEquals(old.generation,Shadows.shadowOf(alarms.get(0).operation).getSavedIntent().getLongExtra("stamp",0));
    }

    @Test public void lostEditorDraftRetainsSavedTrackAndItsNameTogether() {
        Alarm alarm=new Alarm("music");
        alarm.choice=new MusicChoice("original","",List.of(new MusicChoice.Track("saved","Original","Singer")));
        alarm.playlist=alarm.choice.label;Timetable.store(context,alarm);
        android.os.Bundle state=new android.os.Bundle();
        state.putString("draft","cache-evicted");state.putBoolean("pendingChoice",true);state.putString("playlist","new song");
        var screen=Robolectric.buildActivity(Editor.class,new Intent(context,Editor.class).putExtra("id",alarm.id)).create(state);
        assertNotNull(screen.get().choice);
        assertEquals("saved",screen.get().choice.tracks.get(0).id);
        assertEquals("original",screen.get().playlist.getText().toString());
        screen.destroy();
    }

    @Test public void everyCombinationOfTenSnoozeStopsAndTimeoutsKeepsExactlyOneNextReservation() {
        AlarmManager manager=context.getSystemService(AlarmManager.class);
        long first=System.currentTimeMillis()/60000*60000;
        for(int pattern=0;pattern<1024;pattern++){
            int days=(pattern&1)==0?0:127;
            Alarm alarm=weekly("snooze-matrix",first,days);
            Timetable.install(context,alarm);
            long expectedDue=first, previousToken=0;
            for(int number=0;number<=10;number++){
                String where="combination="+pattern+" snooze="+number;
                var reservations=Shadows.shadowOf(manager).getScheduledAlarms();
                assertEquals(where,1,reservations.size());
                var reservation=reservations.get(0);
                assertEquals(where,expectedDue,reservation.getTriggerAtMs());
                Intent delivery=Shadows.shadowOf(reservation.operation).getSavedIntent();
                assertEquals(where,expectedDue,delivery.getLongExtra("stamp",0));
                manager.cancel(reservation.operation); // Android consumed the one-shot alarm.
                assertTrue(where,Timetable.fire(context,alarm.id,expectedDue,expectedDue));
                Alarm live=Timetable.load(context,alarm.id);
                assertEquals(where,number,live.snoozeNumber);
                assertFalse(where,Timetable.fire(context,alarm.id,expectedDue,expectedDue));
                assertFalse(where,Timetable.finish(context,alarm.id,previousToken,false,expectedDue));
                previousToken=live.ringing;
                if(number==0 || ((pattern >>> (number-1))&1)!=0){
                    long pressed=expectedDue+9000;
                    assertTrue(where,Timetable.finish(context,alarm.id,live.ringing,false,pressed));
                    expectedDue=pressed+300000;
                }else{
                    assertEquals(where,180000,live.ringDuration());
                    ShadowSystemClock.advanceBy(Duration.ofMillis(180000));
                    Timetable.expire(context,live,expectedDue+180000);
                    expectedDue+=300000;
                }
                assertEquals(where,0,Timetable.load(context,alarm.id).ringing);
            }
            Alarm last=Timetable.load(context,alarm.id);
            assertEquals(days!=0,last.enabled);assertEquals(0,last.snoozeNumber);
            assertEquals(days==0?0:first+86400000L,last.due);
            assertEquals(days==0?0:1,Shadows.shadowOf(manager).getScheduledAlarms().size());
            Timetable.delete(context,last);
        }
    }

    @Test public void missedRepeatsOutsideGraceAreNeverPlayedOnBoot() {
        long now=System.currentTimeMillis(), old=now/60000*60000-16*60000;
        Alarm weekly=weekly("too-late",old-7*86400000L,127);
        Alarm oneShot=weekly("one-shot",old,0);
        Timetable.install(context,weekly);Timetable.install(context,oneShot);
        Timetable.reconcile(context,Intent.ACTION_BOOT_COMPLETED);
        assertEquals(old+86400000L,Timetable.load(context,weekly.id).due);
        assertFalse(Timetable.load(context,oneShot.id).enabled);
        assertEquals(1,Shadows.shadowOf(context.getSystemService(AlarmManager.class)).getScheduledAlarms().size());
    }

    @Test public void olderWidgetSwitchCannotUndoAnInterveningEdit() {
        Alarm a=new Alarm("bedtime");a.hour=21;Timetable.save(context,a);
        Timetable.prefs(context).edit().putString(AlarmWidget.key(7),a.id).commit();
        Intent stale=Timetable.identity(context,AlarmWidget.class,AlarmWidget.TOGGLE,a.id,7)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,7).putExtra("revision",a.switchRevision).putExtra("enabled",false);
        a.hour=22;Timetable.save(context,a);
        new AlarmWidget().onReceive(context,stale);
        Alarm current=Timetable.load(context,a.id);assertTrue(current.enabled);assertEquals(22,current.hour);
    }

    @Test public void migratedWallTimeActionCanFinishOnlyItsOriginalRing() throws Exception {
        long slot=System.currentTimeMillis()/60000*60000;
        Alarm original=weekly("old-release",slot,127);original.ringing=slot;original.due=0;
        org.json.JSONObject legacy=new org.json.JSONObject(original.encode());
        for(String key:List.of("lastRingToken","lastRegularSlot","firedWall","switchRevision"))legacy.remove(key);
        Timetable.prefs(context).edit().putString("alarm."+original.id,legacy.toString()).commit();
        assertTrue(Timetable.finish(context,original.id,slot,false,slot));
        Alarm snooze=Timetable.load(context,original.id);
        assertTrue(Timetable.fire(context,snooze.id,snooze.due,snooze.due));
        assertFalse(Timetable.finish(context,snooze.id,slot,false,snooze.due));
        Alarm live=Timetable.load(context,snooze.id);
        assertEquals(snooze.due,live.firedAt());
        assertTrue(Timetable.finish(context,live.id,live.ringing,false,live.firedAt()));
    }

    @Test public void failedDeleteCannotRemoveOrUnscheduleTheSavedAlarm() {
        Alarm a=new Alarm("retain");a.hour=11;Timetable.save(context,a);
        assertFalse(Timetable.delete(refuseNextWrite("alarms"),a));
        assertEquals(a.due,Timetable.load(context,a.id).due);
        assertEquals(a.due,context.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
    }

    @Test public void recoveryWindowAcrossMidnightAndNewYearUsesTheScheduledDay(){
        ZoneId zone=ZoneId.systemDefault();
        long slot=LocalDateTime.parse("2026-12-31T23:59").atZone(zone).toInstant().toEpochMilli();
        int thursdayOnly=1<<3;
        for(long delay:new long[]{0,1,1000,14*60000+59999,15*60000,15*60000+1}){
            Alarm recurring=weekly("midnight",slot-14*86400000L,thursdayOnly);
            Timetable.install(context,recurring);
            assertTrue(Timetable.reconcileAlarm(context,recurring,Intent.ACTION_BOOT_COMPLETED,slot+delay));
            long expected=delay<Timetable.MAX_RING?slot:slot+7*86400000L;
            assertEquals("delay="+delay,expected,Timetable.load(context,recurring.id).due);
            assertEquals(expected,context.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
            Timetable.delete(context,recurring);
        }
    }

    @Test public void launcherSendsTheIntendedStateAndRejectsTheOldButtonAfterEditing(){
        var manager=AppWidgetManager.getInstance(context);
        var host=Shadows.shadowOf(manager);
        int widget=host.createWidget(AlarmWidget.class,R.layout.widget_empty);
        Alarm a=new Alarm("on-home");a.hour=19;Timetable.save(context,a);
        Timetable.prefs(context).edit().putString(AlarmWidget.key(widget),a.id).commit();
        AlarmWidget.update(context,manager,widget);
        host.getViewFor(widget).findViewById(R.id.hiro_alarm_toggle).performClick();
        Intent tap=Shadows.shadowOf((android.app.Application)context).getBroadcastIntents().stream()
            .filter(i->AlarmWidget.TOGGLE.equals(i.getAction())).reduce((previous,last)->last).orElseThrow();
        assertFalse(tap.getBooleanExtra("enabled",true));assertEquals(a.switchRevision,tap.getLongExtra("revision",-1));
        new AlarmWidget().onReceive(context,tap);
        Alarm edited=Timetable.load(context,a.id);edited.enabled=true;edited.hour=20;Timetable.save(context,edited);
        new AlarmWidget().onReceive(context,tap);
        assertTrue(Timetable.load(context,a.id).enabled);
        assertEquals(edited.due,Timetable.load(context,a.id).due);
    }

    @Test public void aPreviousDaysSnoozeCannotConsumeTodaysRepeatAtBoot(){
        long now=System.currentTimeMillis(), today=now/60000*60000-60000;
        for(boolean wasRinging:new boolean[]{false,true}){
            Alarm alarm=weekly("from-yesterday",today,127);
            long yesterday=today-86400000;
            alarm.lastRegularSlot=yesterday;
            alarm.snoozeNumber=4;
            long snooze=yesterday+4*300000;
            if(wasRinging){
                alarm.ringing=snooze;alarm.firedWall=snooze;alarm.soundSince=snooze;alarm.due=0;
            }else alarm.due=snooze;
            Timetable.store(context,alarm);
            assertTrue(Timetable.reconcile(context,Intent.ACTION_LOCKED_BOOT_COMPLETED));
            Alarm restored=Timetable.load(context,alarm.id);
            assertEquals("ringing before shutdown="+wasRinging,today,restored.due);
            assertEquals(0,restored.snoozeNumber);assertEquals(0,restored.ringing);
            assertEquals(today,context.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
            assertTrue(Timetable.fire(context,alarm.id,today,now));
            assertFalse(Timetable.fire(context,alarm.id,today,now));
            Timetable.delete(context,Timetable.load(context,alarm.id));
        }
    }

    @Test public void rebootAfterClockRollbackCannotUndoTimeAlreadyCountedBeforePause(){
        Countdown timer=Countdown.read(context);assertTrue(timer.start(context,60000));
        ShadowSystemClock.advanceBy(Duration.ofSeconds(55));timer.pause(context);
        long left=timer.remaining;assertEquals(5000,left);
        timer=Countdown.read(context);assertTrue(timer.start(context,0));
        SharedPreferences prefs=context.createDeviceProtectedStorageContext().getSharedPreferences("countdown",0);
        prefs.edit().putInt("boot",789).putLong("wallDeadline",System.currentTimeMillis()+3600000).commit();
        Countdown.read(context).reconcile(context,Intent.ACTION_LOCKED_BOOT_COMPLETED);
        Countdown restored=Countdown.read(context);
        assertEquals("resumed a 5-second remainder",left,restored.left());
        ShadowSystemClock.advanceBy(Duration.ofMillis(left));
        assertTrue(Timetable.fire(context,Countdown.ID,restored.generation,System.currentTimeMillis()));
    }

    @Test public void finishingOldSnoozesRespectsWeekdaysOneShotsAndTheRecoveryBoundary(){
        ZoneId zone=ZoneId.systemDefault();
        long today=LocalDateTime.parse("2026-12-07T07:00").atZone(zone).toInstant().toEpochMilli();
        for(int days:new int[]{0,1,2,127})for(long late:new long[]{0,1,899999,900000,900001}){
            Alarm alarm=weekly("old-series",today,days);
            alarm.lastRegularSlot=today-7*86400000L;alarm.snoozeNumber=10;
            alarm.due=alarm.lastRegularSlot+50*60000;
            Timetable.install(context,alarm);
            assertTrue(Timetable.reconcileAlarm(context,alarm,Intent.ACTION_LOCKED_BOOT_COMPLETED,today+late));
            Alarm live=Timetable.load(context,alarm.id);
            long expected=days==0?0:days==2?today+86400000L:late<900000?today:today+(days==1?7:1)*86400000L;
            assertEquals("days="+days+" late="+late,expected,live.due);
            assertEquals(days!=0,live.enabled);assertEquals(0,live.snoozeNumber);
            Timetable.delete(context,live);
        }
    }

    @Test public void failedPauseWhileRunningKeepsTheTimerAndItsAndroidReservation(){
        assertRunningTimerSurvivesRejectedChange(true);
    }

    @Test public void failedResetWhileRunningKeepsTheTimerAndItsAndroidReservation(){
        assertRunningTimerSurvivesRejectedChange(false);
    }

    private void assertRunningTimerSurvivesRejectedChange(boolean pause){
        Countdown timer=Countdown.read(context);assertTrue(timer.start(context,60000));
        Countdown action=Countdown.read(context);Context failing=refuseNextWrite("countdown");
        if(pause)action.pause(failing);else action.reset(failing);
        Countdown saved=Countdown.read(context);
        assertEquals(Countdown.RUNNING,saved.phase);assertEquals(timer.deadline,saved.deadline);
        var reservations=Shadows.shadowOf(context.getSystemService(AlarmManager.class)).getScheduledAlarms();
        assertEquals(1,reservations.size());
        assertEquals(timer.generation,Shadows.shadowOf(reservations.get(0).operation).getSavedIntent().getLongExtra("stamp",0));
        ShadowSystemClock.advanceBy(Duration.ofMinutes(1));
        assertTrue(saved.fire(context,timer.generation,System.currentTimeMillis()));
        assertTrue(Countdown.read(context).dismiss(context,timer.generation));
    }

    @Test public void firstDeliveryAndSnoozeWindowsAcrossDelayBoundaries(){
        long[] delays={-1001,-1,0,1,999,179999,180000,180001,899999,900000,900001,1800000};
        long slot=System.currentTimeMillis()/60000*60000;
        int checked=0;
        for(boolean awake:new boolean[]{true,false}){
            Shadows.shadowOf(context.getSystemService(android.os.PowerManager.class)).setIsInteractive(awake);
            for(int snooze:new int[]{0,1,9,10}){
                for(long delay:delays){
                    Alarm alarm=weekly("boundary",slot,127);
                    alarm.snoozeNumber=snooze;Timetable.store(context,alarm);
                    long arrival=slot+delay;
                    boolean expected=delay>=-1000 && (snooze==0 || delay<Alarm.SNOOZE_RING);
                    assertEquals("snooze="+snooze+", delay="+delay,expected,
                        Timetable.fire(context,alarm.id,slot,arrival));
                    Alarm saved=Timetable.load(context,alarm.id);
                    if(expected){
                        assertEquals(slot,saved.firedAt());
                        assertEquals(snooze==0?arrival:slot,saved.soundSince);
                        assertFalse(Timetable.fire(context,alarm.id,slot,arrival));
                    }else assertEquals(0,saved.ringing);
                    assertTrue(Timetable.delete(context,saved));
                    checked++;
                }
            }
        }
        assertEquals(96,checked);
    }

    @Test public void countdownDeliveryBeforeAtAndAfterRecoveryLimit(){
        long[] delays={-1,0,1,1000,179999,180000,899998,899999,900000,900001,1800000};
        for(long delay:delays){
            Countdown timer=Countdown.read(context);assertTrue(timer.start(context,1000));
            ShadowSystemClock.advanceBy(Duration.ofMillis(1000+delay));
            long now=System.currentTimeMillis();
            boolean accepted=delay>=0 && delay<Timetable.MAX_RING;
            assertEquals("delay="+delay,accepted,timer.fire(context,timer.generation,now));
            if(accepted){
                Countdown saved=Countdown.read(context);
                assertEquals(now-delay,saved.ringingAlarm().firedAt());assertEquals(now,saved.soundSince);
                assertFalse(saved.fire(context,timer.generation,now));assertTrue(saved.dismiss(context,timer.generation));
            }else if(delay<0){
                assertEquals(Countdown.RUNNING,Countdown.read(context).phase);timer.reset(context);
            }else assertEquals(Countdown.IDLE,Countdown.read(context).phase);
        }
    }

    @Test public void bootCounterTemporarilyUnavailableCannotEraseAnActiveTimerDuringClockAdjustment() {
        android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,7);
        Countdown timer=Countdown.read(context);
        assertTrue(timer.start(context,120000));
        long deadline=timer.deadline;
        ShadowSystemClock.advanceBy(Duration.ofSeconds(30));
        SharedPreferences prefs=context.createDeviceProtectedStorageContext().getSharedPreferences("countdown",0);
        prefs.edit().putLong("wallDeadline",System.currentTimeMillis()-3600000).commit();
        android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);
        Countdown.read(context).reconcile(context,Intent.ACTION_TIME_CHANGED);
        Countdown kept=Countdown.read(context);
        assertEquals(Countdown.RUNNING,kept.phase);
        assertEquals(deadline,kept.deadline);
        assertEquals(90000,kept.left());
        assertEquals(7,kept.boot);
        android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,7);
        kept.reconcile(context,Intent.ACTION_MY_PACKAGE_REPLACED);
        assertEquals(deadline,Countdown.read(context).deadline);
        ShadowSystemClock.advanceBy(Duration.ofSeconds(90));
        assertTrue(Countdown.read(context).fire(context,timer.generation,System.currentTimeMillis()));
    }

    @Test public void newlyAvailableBootCounterCannotExtendTheTimerAfterAClockRollback() {
        android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);
        Countdown timer=Countdown.read(context);
        assertTrue(timer.start(context,60000));
        ShadowSystemClock.advanceBy(Duration.ofSeconds(45));
        SharedPreferences prefs=context.createDeviceProtectedStorageContext().getSharedPreferences("countdown",0);
        prefs.edit().putLong("wallDeadline",System.currentTimeMillis()+3600000).commit();
        android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,8);
        Countdown.read(context).reconcile(context,Intent.ACTION_TIME_CHANGED);
        Countdown kept=Countdown.read(context);
        assertEquals(15000,kept.left());
        assertEquals(8,kept.boot);
        long before=System.currentTimeMillis();
        long scheduled=context.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime();
        assertTrue(scheduled>=kept.wallDeadline && scheduled<=before+15000);
    }

    @Test public void actualBootBroadcastRestoresWallTimeWhenEitherBootCountIsUnavailable() {
        for(int[] counts:new int[][]{{7,-1},{-1,8},{-1,-1}}){
            android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,counts[0]);
            Countdown timer=Countdown.read(context);
            assertTrue(timer.start(context,120000));
            SharedPreferences prefs=context.createDeviceProtectedStorageContext().getSharedPreferences("countdown",0);
            long wall=System.currentTimeMillis()+23000;
            prefs.edit().putLong("wallDeadline",wall).commit();
            android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,counts[1]);
            long before=System.currentTimeMillis();
            Countdown.read(context).reconcile(context,Intent.ACTION_LOCKED_BOOT_COMPLETED);
            long after=System.currentTimeMillis();
            Countdown restored=Countdown.read(context);
            assertTrue(restored.left()>=wall-after && restored.left()<=wall-before);
            assertEquals(counts[1],restored.boot);
            assertTrue(restored.reset(context));
        }
    }

    @Test public void resetElapsedClockRecoversTimerBeforeBootBroadcastEvenWithoutBootCount() {
        android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);
        Countdown timer=Countdown.read(context);
        assertTrue(timer.start(context,120000));
        long wall=System.currentTimeMillis()+12000;
        context.createDeviceProtectedStorageContext().getSharedPreferences("countdown",0).edit()
                .putLong("deadline",android.os.SystemClock.elapsedRealtime()+86400000)
                .putLong("wallDeadline",wall).commit();
        long before=System.currentTimeMillis();
        Countdown.read(context).reconcile(context,null);
        long after=System.currentTimeMillis();
        Countdown restored=Countdown.read(context);
        assertTrue(restored.left()>=wall-after && restored.left()<=wall-before);
        assertEquals(Countdown.RUNNING,restored.phase);
        assertEquals(wall,restored.wallDeadline);
    }

    @Test public void rebootWithClockRollbackBoundsThePendingFiveMinuteSnooze(){
        long now=System.currentTimeMillis();
        for(int boot:new int[]{12,-1})for(boolean legacy:new boolean[]{false,true})
                for(long remaining:new long[]{90000,3600000}){
            android.provider.Settings.Global.putInt(context.getContentResolver(),
                android.provider.Settings.Global.BOOT_COUNT,boot);
            Alarm a=new Alarm("reboot-snooze");
            a.snoozeNumber=2;a.snoozeBoot=boot==12?11:-1;
            a.snoozeDeadline=legacy?0:15300000;a.due=now+remaining;
            Timetable.install(context,a);
            assertTrue(Timetable.reconcileAlarm(context,a,Intent.ACTION_LOCKED_BOOT_COMPLETED,now));
            Alarm restored=Timetable.load(context,a.id);
            assertEquals("boot="+boot+" remaining="+remaining,
                now+Math.min(remaining,Alarm.SNOOZE_INTERVAL),restored.due);
            assertEquals(2,restored.snoozeNumber);
            assertEquals(restored.due,context.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
            Timetable.delete(context,restored);
        }
    }

    @Test @Config(shadows=AlarmIntegrationTest.RejectingAlarmManager.class)
    public void timezoneRebookingFailureDoesNotSkipTodaysAlarmWhenTheRetryIsLate(){
        long target=System.currentTimeMillis()/60000*60000+120000;
        for(int days:new int[]{0,127}){
            Alarm a=weekly("timezone-retry",target,days);
            // A Tokyo-local alarm that Android initially booked while the phone was in UTC.
            a.due=target+9*3600000L;
            Timetable.install(context,a);
            AlarmIntegrationTest.RejectingAlarmManager.refuse=true;
            try{assertFalse(Timetable.reconcile(context,Intent.ACTION_TIMEZONE_CHANGED));}
            finally{AlarmIntegrationTest.RejectingAlarmManager.refuse=false;}
            long retry=target+2000;
            assertTrue(Timetable.reconcileAlarm(context,Timetable.load(context,a.id),Intent.ACTION_TIMEZONE_CHANGED,retry));
            Alarm restored=Timetable.load(context,a.id);
            assertEquals("missed today's local alarm, days="+days,target,restored.due);
            assertEquals(target,context.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
            assertTrue(Timetable.fire(context,a.id,target,retry));
            assertFalse(Timetable.fire(context,a.id,target,retry));
            Timetable.delete(context,Timetable.load(context,a.id));
        }
    }

    @Test public void aTemporarilyUnreadableBootCountKeepsThePendingSnooze(){
        checkPendingSnoozeWithUncertainBoot(true);
    }

    @Test public void aNewlyAvailableBootCountKeepsThePendingSnooze(){
        checkPendingSnoozeWithUncertainBoot(false);
    }

    private void checkPendingSnoozeWithUncertainBoot(boolean losesCounter){
        for(boolean deliveryFirst:new boolean[]{false,true})for(long clockChange:new long[]{3600000L,-3600000L}){
            int savedBoot=losesCounter?7:-1,currentBoot=losesCounter?-1:7;
            android.provider.Settings.Global.putInt(context.getContentResolver(),
                android.provider.Settings.Global.BOOT_COUNT,currentBoot);
            long elapsed=android.os.SystemClock.elapsedRealtime();
            long now=System.currentTimeMillis();
            Alarm a=new Alarm("snooze-count-change");
            a.snoozeNumber=4;a.snoozeBoot=savedBoot;a.snoozeDeadline=elapsed+90000;
            a.due=now+90000-clockChange;
            Timetable.install(context,a);
            long old=a.due;
            if(deliveryFirst){
                Timetable.cancel(context,a);
                assertFalse(Timetable.fire(context,a.id,old,now));
            }
            else assertTrue(Timetable.reconcileAlarm(context,a,Intent.ACTION_TIME_CHANGED,now));
            long after=System.currentTimeMillis();
            Alarm next=Timetable.load(context,a.id);
            assertTrue("snooze stayed enabled",next.enabled);
            assertEquals(4,next.snoozeNumber);
            assertTrue("90 seconds remain after the clock moved",next.due>=now+90000 && next.due<=after+90000);
            assertEquals("last confirmed boot",7,next.snoozeBoot);
            assertEquals(next.due,context.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
            assertFalse(Timetable.fire(context,a.id,old,now));
            // Android consumes each one-shot before delivering it to the service.
            Timetable.cancel(context,next);
            assertTrue(Timetable.fire(context,a.id,next.due,next.due));
            assertFalse(Timetable.fire(context,a.id,next.due,next.due));
            Timetable.delete(context,Timetable.load(context,a.id));
        }
    }

    @Test public void missingBootCountWithARealResetUsesTheSnoozesWallBooking(){
        for(boolean broadcast:new boolean[]{false,true})for(boolean losesCounter:new boolean[]{false,true}){
            int currentBoot=losesCounter?-1:22;
            android.provider.Settings.Global.putInt(context.getContentResolver(),
                android.provider.Settings.Global.BOOT_COUNT,currentBoot);
            long now=System.currentTimeMillis();
            Alarm a=new Alarm("snooze-real-reboot");a.snoozeNumber=7;
            a.snoozeBoot=losesCounter?21:-1;
            a.snoozeDeadline=android.os.SystemClock.elapsedRealtime()+(broadcast?90000:3600000);
            a.due=now+30000;
            Timetable.install(context,a);
            assertTrue(Timetable.reconcileAlarm(context,a,broadcast?Intent.ACTION_LOCKED_BOOT_COMPLETED:null,now));
            Alarm recovered=Timetable.load(context,a.id);
            assertEquals(7,recovered.snoozeNumber);
            assertEquals(now+30000,recovered.due);
            assertEquals(currentBoot,recovered.snoozeBoot);
            assertEquals(recovered.due,context.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
            Timetable.delete(context,recovered);
        }
    }


    @Test public void activeClockAndTimerKeepTheirSoundWindowWhenTheBootCountDisappears(){
        checkInterruptedSoundWindow(false);
    }

    @Test public void queuedClockAndTimerKeepTheirSpeakerTurnWhenTheBootCountDisappears(){
        checkInterruptedSoundWindow(true);
    }

    private void checkInterruptedSoundWindow(boolean waiting){
        for(boolean timer:new boolean[]{false,true})for(int[] boots:new int[][]{{8,-1},{-1,8},{-1,-1}}){
            long now=System.currentTimeMillis(),elapsed=android.os.SystemClock.elapsedRealtime();
            android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,boots[1]);
            Alarm a=saveSoundWindow(timer,waiting,boots[0],now-3600000,elapsed,90000);
            if(timer)Countdown.read(context).reconcile(context,Intent.ACTION_TIME_CHANGED);
            else assertTrue(Timetable.reconcileAlarm(context,a,Intent.ACTION_TIME_CHANGED,now));
            Alarm saved=Timetable.occurrence(context,a.id);
            assertNotNull("timer="+timer+" waiting="+waiting,saved);
            assertEquals("a fresh ringing token must survive",a.ringing,saved.ringing);
            assertEquals(elapsed+90000,saved.soundDeadline);
            assertEquals(boots[1]>=0?boots[1]:boots[0],saved.soundBoot);
            assertTrue(Timetable.canResumeSound(context,saved,now));
            if(waiting)assertTrue("wait was rebased to the new clock",Math.abs(saved.waitUntil-(now+90000))<1000);
            else assertEquals(saved.ringDuration()-90000,saved.soundAge(context,now));
            ShadowSystemClock.advanceBy(Duration.ofMillis(90001));
            assertFalse("the original sound window must still end",Timetable.canResumeSound(context,saved,now));
        }
    }

    @Test public void realBootRebuildsActiveAndQueuedClockAndTimerDeadlinesFromWallTime(){
        for(boolean timer:new boolean[]{false,true})for(boolean waiting:new boolean[]{false,true})
                for(long wallLeft:new long[]{-60000,30000}){
            long before=System.currentTimeMillis(),elapsed=android.os.SystemClock.elapsedRealtime();
            android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);
            Alarm a=saveSoundWindow(timer,waiting,19,before+wallLeft-90000,elapsed,90000);
            if(timer)Countdown.read(context).reconcile(context,Intent.ACTION_LOCKED_BOOT_COMPLETED);
            else assertTrue(Timetable.reconcileAlarm(context,a,Intent.ACTION_LOCKED_BOOT_COMPLETED,before));
            Alarm saved=Timetable.occurrence(context,a.id);
            if(wallLeft<0){assertTrue(saved==null || saved.ringing==0);continue;}
            assertNotNull(saved);assertEquals(a.ringing,saved.ringing);assertEquals(-1,saved.soundBoot);
            long after=System.currentTimeMillis();
            assertTrue("recovered from the saved 30 seconds",saved.soundDeadline<=elapsed+wallLeft &&
                saved.soundDeadline>=elapsed+wallLeft-(after-before));
            assertTrue(Timetable.canResumeSound(context,saved,before));
            ShadowSystemClock.advanceBy(Duration.ofMillis(30001));
            assertFalse(Timetable.canResumeSound(context,saved,before));
        }
    }

    private Alarm saveSoundWindow(boolean timer,boolean waiting,int boot,long wall,long elapsed,long left){
        Alarm a=new Alarm(timer?Countdown.ID:"clock-sound-window");
        a.ringing=97;a.firedWall=wall-Timetable.MAX_RING;
        a.soundSince=waiting?Alarm.WAITING_FOR_SPEAKER:wall-Timetable.MAX_RING+left;
        a.waitUntil=waiting?wall+left:0;a.soundBoot=boot;a.soundDeadline=elapsed+left;
        if(timer){
            context.createDeviceProtectedStorageContext().getSharedPreferences("countdown",0).edit().clear()
                .putInt("phase",Countdown.RINGING).putLong("generation",97).putLong("ringing",97)
                .putLong("wallDeadline",a.firedWall).putLong("soundSince",a.soundSince).putLong("waitUntil",a.waitUntil)
                .putLong("soundDeadline",a.soundDeadline).putInt("boot",boot).commit();
        }else Timetable.store(context,a);
        return a;
    }


    @Test public void restartAtTheDeadlinePreservesTheOriginalTimerUntilItRings(){
        for(int delta:new int[]{0,1,800}){
            Countdown timer=Countdown.read(context);
            assertTrue(timer.start(context,1000));
            long generation=timer.generation;
            ShadowSystemClock.advanceBy(Duration.ofMillis(1000+delta));
            assertFalse(Countdown.read(context).restart(context,60000));
            Countdown due=Countdown.read(context);
            assertEquals(generation,due.generation);
            assertEquals(0,due.left());
            assertTrue(due.fire(context,generation,System.currentTimeMillis()));
            assertTrue(Countdown.read(context).dismiss(context,generation));
        }
    }

    @Test public void restartOneMillisecondBeforeDeadlineStillReplacesTheOldTimer(){
        Countdown timer=Countdown.read(context);
        assertTrue(timer.start(context,1000));
        long oldGeneration=timer.generation;
        ShadowSystemClock.advanceBy(Duration.ofMillis(999));
        assertTrue(Countdown.read(context).restart(context,60000));
        Countdown replacement=Countdown.read(context);
        assertTrue(replacement.generation>oldGeneration);
        assertFalse(replacement.fire(context,oldGeneration,System.currentTimeMillis()));
        assertEquals(60000,replacement.left());
    }

    private static class FailedTimerWrites extends android.content.ContextWrapper {
        boolean applyInMemory;
        int successfulCommits;
        final java.util.concurrent.atomic.AtomicInteger refused=new java.util.concurrent.atomic.AtomicInteger();
        FailedTimerWrites(Context base,int remaining){
            super(base);refused.set(remaining);
        }
        @Override public Context createDeviceProtectedStorageContext(){
            return new android.content.ContextWrapper(super.createDeviceProtectedStorageContext()){
                @Override public SharedPreferences getSharedPreferences(String name,int mode){
                    SharedPreferences delegate=super.getSharedPreferences(name,mode);
                    if(!"countdown".equals(name))return delegate;
                    return (SharedPreferences)java.lang.reflect.Proxy.newProxyInstance(getClassLoader(),
                        new Class<?>[]{SharedPreferences.class},(proxy,method,args)->{
                            if(!"edit".equals(method.getName()))return method.invoke(delegate,args);
                            SharedPreferences.Editor editor=delegate.edit();
                            return java.lang.reflect.Proxy.newProxyInstance(getClassLoader(),
                                new Class<?>[]{SharedPreferences.Editor.class},(wrapped,edit,values)->{
                                    if("commit".equals(edit.getName())){
                                        if(refused.getAndUpdate(n->Math.max(0,n-1))>0){
                                            if(applyInMemory)edit.invoke(editor,values);
                                            return false;
                                        }
                                        successfulCommits++;
                                    }
                                    Object result=edit.invoke(editor,values);
                                    return result==editor?wrapped:result;
                                });
                        });
                }
            };
        }
    }

    @Test public void failedFirstWriteOnExpiryStillDeliversARecoverableTimer(){
        Countdown first=Countdown.read(context);
        assertTrue(first.start(context,1000));
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1));
        FailedTimerWrites failure=new FailedTimerWrites(context,1);
        assertTrue(Countdown.read(failure).fire(failure,first.generation,System.currentTimeMillis()));
        assertEquals(0,failure.refused.get());
        Countdown restored=Countdown.read(context);
        assertEquals(Countdown.RINGING,restored.phase);
        assertNotNull(restored.ringingAlarm());
        assertTrue(restored.dismiss(context,first.generation));
    }

    @Test public void failedFirstWriteOnStopCannotLeaveARecoverableRingingTimer(){
        Countdown first=Countdown.read(context);
        assertTrue(first.start(context,1000));
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1));
        assertTrue(first.fire(context,first.generation,System.currentTimeMillis()));
        FailedTimerWrites failure=new FailedTimerWrites(context,1);
        assertTrue(Countdown.read(failure).dismiss(failure,first.generation));
        assertEquals(0,failure.refused.get());
        assertEquals(Countdown.IDLE,Countdown.read(context).phase);
        assertEquals(1000,Countdown.read(context).remaining);
        assertNull(Countdown.read(context).ringingAlarm());
    }

    @Test public void repeatedlyRejectedExpiryWriteRecoversWithTheSameTimerGeneration(){
        Countdown first=Countdown.read(context);
        assertTrue(first.start(context,1000));
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1));
        FailedTimerWrites failure=new FailedTimerWrites(context,2);
        Intent firstDue=consumeTimerReservation(context,Timetable.FIRE);
        assertEquals(first.generation,firstDue.getLongExtra("stamp",-1));
        assertFalse(Timetable.fire(failure,Countdown.ID,first.generation,System.currentTimeMillis()));
        Countdown pending=Countdown.read(context);
        assertEquals(Countdown.RUNNING,pending.phase);
        assertEquals(first.generation,pending.generation);
        new Reconcile().onReceive(context,consumeTimerReservation(context,"app.hiro.clocknext.RETRY_RESERVATIONS"));
        Intent due=consumeTimerReservation(context,Timetable.FIRE);
        assertEquals(first.generation,due.getLongExtra("stamp",-1));
        assertTrue(Timetable.fire(context,Countdown.ID,due.getLongExtra("stamp",-1),System.currentTimeMillis()));
        FailedTimerWrites blockedStop=new FailedTimerWrites(context,2);
        assertFalse(Countdown.read(blockedStop).dismiss(blockedStop,first.generation));
        Countdown ringing=Countdown.read(context);
        assertEquals(Countdown.RINGING,ringing.phase);
        assertTrue(ringing.dismiss(context,first.generation));
        new Reconcile().onReceive(context,consumeTimerReservation(context,"app.hiro.clocknext.RETRY_RESERVATIONS"));
    }

    @Test public void memoryOnlyStopIsPersistedOnRetryWithoutRevivingThePreviousRun(){
        Countdown first=Countdown.read(context);assertTrue(first.start(context,1000));
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1));
        assertTrue(first.fire(context,first.generation,System.currentTimeMillis()));
        FailedTimerWrites blocked=new FailedTimerWrites(context,2);blocked.applyInMemory=true;
        assertTrue(Countdown.read(blocked).dismiss(blocked,first.generation));
        assertEquals(Countdown.IDLE,Countdown.read(context).phase);
        assertEquals(0,blocked.successfulCommits);
        new Reconcile().onReceive(blocked,consumeTimerReservation(blocked,"app.hiro.clocknext.RETRY_RESERVATIONS"));
        assertTrue(blocked.successfulCommits>0);
        assertEquals(Countdown.IDLE,Countdown.read(context).phase);
        assertNull(Countdown.read(context).ringingAlarm());
    }


    private Intent consumeTimerReservation(Context c,String action){
        AlarmManager manager=c.getSystemService(AlarmManager.class);
        for(var booking:Shadows.shadowOf(manager).getScheduledAlarms()){
            if(booking.operation==null)continue;
            Intent event=Shadows.shadowOf(booking.operation).getSavedIntent();
            if(action.equals(event.getAction()) && (!Timetable.FIRE.equals(action) || Countdown.ID.equals(event.getStringExtra("id")))){
                manager.cancel(booking.operation);
                return event;
            }
        }
        throw new AssertionError("Missing timer reservation for "+action);
    }

    @Test public void lateOldFireAtTheNewLocalAlarmTimeStillDeliversTheAlarmOnce(){
        checkMovedAlarm("Asia/Tokyo","Asia/Singapore",true,false);
        checkMovedAlarm("Asia/Kathmandu","Asia/Kolkata",true,true);
    }

    @Test public void timezoneBroadcastAndColdOpenRecoverTheSameRecentLocalAlarm(){
        checkMovedAlarm("Asia/Tokyo","Asia/Singapore",false,true);
        checkMovedAlarm("Asia/Singapore","Asia/Tokyo",false,false);
        checkMovedAlarm("Asia/Kolkata","Asia/Kathmandu",false,true);
    }

    private void checkMovedAlarm(String before,String after,boolean oldFireFirst,boolean legacy){
        long target=System.currentTimeMillis()/60000*60000;
        ZoneId destination=ZoneId.of(after),origin=ZoneId.of(before);
        LocalDateTime intended=Instant.ofEpochMilli(target).atZone(destination).toLocalDateTime();
        long old=intended.atZone(origin).toInstant().toEpochMilli();
        for(String action:new String[]{Intent.ACTION_TIMEZONE_CHANGED,null}){
            for(int days:new int[]{0,127})for(long delay:new long[]{0,2000,Timetable.MAX_RING-1,Timetable.MAX_RING}){
                TimeZone.setDefault(TimeZone.getTimeZone(before));
                Alarm a=weekly("local-slot",old,days);
                Timetable.install(context,a);
                if(legacy){
                    String key="alarm."+a.id;
                    try{
                        org.json.JSONObject record=new org.json.JSONObject(Timetable.prefs(context).getString(key,null));
                        record.remove("bookedDay");
                        Timetable.prefs(context).edit().putString(key,record.toString()).commit();
                    }catch(org.json.JSONException error){throw new AssertionError(error);}
                }
                TimeZone.setDefault(TimeZone.getTimeZone(after));
                long now=target+delay;
                if(oldFireFirst){
                    Timetable.cancel(context,a);
                    assertFalse(Timetable.fire(context,a.id,old,now));
                }else{
                    assertTrue(Timetable.reconcileAlarm(context,Timetable.load(context,a.id),action,now));
                }
                Alarm saved=Timetable.load(context,a.id);
                long expected=delay<Timetable.MAX_RING?target:target+86400000L;
                assertEquals(before+" to "+after+" days="+days+" delay="+delay+" action="+action,expected,saved.due);
                assertEquals(expected,context.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
                assertFalse(Timetable.fire(context,a.id,old,now));
                if(delay<Timetable.MAX_RING){
                    assertTrue(Timetable.fire(context,a.id,target,now));
                    assertFalse(Timetable.fire(context,a.id,target,now));
                }
                Timetable.cancel(context,saved);
                Timetable.delete(context,Timetable.load(context,a.id));
            }
        }
    }

    @Test public void timezoneChangeJustAfterTodaysTimeDoesNotPreemptTomorrowsAlarm(){
        long recent=System.currentTimeMillis()/60000*60000;
        for(boolean legacy:new boolean[]{false,true}){
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));
            ZoneId destination=ZoneId.of("Asia/Singapore");
            LocalDateTime tomorrow=Instant.ofEpochMilli(recent).atZone(destination).toLocalDateTime().plusDays(1);
            long old=tomorrow.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            Alarm a=weekly("tomorrows-alarm",old,0);
            if(legacy)Timetable.store(context,a);else Timetable.install(context,a);
            TimeZone.setDefault(TimeZone.getTimeZone(destination));
            assertTrue(Timetable.reconcileAlarm(context,Timetable.load(context,a.id),Intent.ACTION_TIMEZONE_CHANGED,recent+2000));
            assertEquals(tomorrow.atZone(destination).toInstant().toEpochMilli(),Timetable.load(context,a.id).due);
            Timetable.delete(context,Timetable.load(context,a.id));
        }
    }

    @Test public void transientWriteFailureDoesNotResurrectStoppedAlarmOnProcessRestart() throws Exception {
        checkDurableStop(1);
    }

    @Test public void repeatedWriteFailureSchedulesAnotherAttemptToPersistTheStop() throws Exception {
        checkDurableStop(2);
    }

    private void checkDurableStop(int failures) throws Exception {
        long now=System.currentTimeMillis();
        Alarm a=weekly("durable-stop",now/60000*60000,0);
        Timetable.install(context,a);Timetable.cancel(context,a);
        assertTrue(Timetable.fire(context,a.id,a.due,now));
        String key="alarm."+a.id;
        SharedPreferences records=Timetable.prefs(context);
        java.io.File file=org.robolectric.util.ReflectionHelpers.getField(records,"mFile");
        java.util.concurrent.atomic.AtomicInteger remaining=new java.util.concurrent.atomic.AtomicInteger(failures);
        // Interrupt only the backup-rename step of Android's actual atomic XML writer.
        java.io.File failing=new java.io.File(file.getPath()){
            @Override public boolean renameTo(java.io.File target){
                return remaining.getAndDecrement()<=0 && super.renameTo(target);
            }
        };
        org.robolectric.util.ReflectionHelpers.setField(records,"mFile",failing);
        try{
            long ringing=Timetable.load(context,a.id).ringing;
            assertTrue(Timetable.finish(context,a.id,ringing,false,now));
            Alarm stopped=Timetable.load(context,a.id);
            assertEquals(0,stopped.ringing);
            if(failures>1){
                var bookings=Shadows.shadowOf(context.getSystemService(AlarmManager.class)).getScheduledAlarms();
                assertTrue("system retry after repeated write failures",bookings.stream().anyMatch(item ->
                    item.operation!=null && "app.hiro.clocknext.RETRY_RESERVATIONS".equals(Shadows.shadowOf(item.operation).getSavedIntent().getAction())));
                new Reconcile().onReceive(context,new Intent("app.hiro.clocknext.RETRY_RESERVATIONS"));
            }
            // A fresh SharedPreferences instance reads only what actually reached disk.
            SharedPreferences fresh=(SharedPreferences)org.robolectric.util.ReflectionHelpers.callConstructor(
                records.getClass(),
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(java.io.File.class,file),
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(int.class,0));
            Alarm restarted=Alarm.decode(a.id,fresh.getString(key,null));
            assertEquals("the dismissed occurrence must stay stopped",0,restarted.ringing);
            assertEquals(1,restarted.snoozeNumber);
            assertEquals(stopped.due,restarted.due);
            assertEquals(stopped.due,context.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
        }finally{org.robolectric.util.ReflectionHelpers.setField(records,"mFile",file);}
    }


    @Test public void rearmingALostRecoveryReservationKeepsItsOriginalDeadline(){
        Reconcile receiver=new Reconcile();
        receiver.onReceive(context,new Intent("app.hiro.clocknext.RETRY_RESERVATIONS"));
        AlarmManager manager=context.getSystemService(AlarmManager.class);
        var system=Shadows.shadowOf(manager);
        Reconcile.retryLater(context);
        var first=system.getScheduledAlarms().stream().filter(row->row.operation!=null &&
                "app.hiro.clocknext.RETRY_RESERVATIONS".equals(Shadows.shadowOf(row.operation).getSavedIntent().getAction()))
                .findFirst().orElseThrow();
        ShadowSystemClock.advanceBy(Duration.ofMillis(1500));
        manager.cancel(first.operation);
        Reconcile.retryLater(context);
        var pending=system.getScheduledAlarms().stream().filter(row->row.operation!=null &&
                "app.hiro.clocknext.RETRY_RESERVATIONS".equals(Shadows.shadowOf(row.operation).getSavedIntent().getAction())).toList();
        assertEquals(1,pending.size());assertEquals(first.getTriggerAtMs(),pending.get(0).getTriggerAtMs());
        receiver.onReceive(context,consumeTimerReservation(context,"app.hiro.clocknext.RETRY_RESERVATIONS"));
    }

    @Test @Config(shadows=AlarmIntegrationTest.RejectingAlarmManager.class)
    public void anotherAlarmsRetryMustNotReplayBootAgainstANewSnooze(){
        android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);
        long now=System.currentTimeMillis(), slot=now/60000*60000;
        Alarm blocked=weekly("blocked-booking",slot+7200000,127);
        Alarm next=weekly("other-booking",slot,0);
        Timetable.install(context,blocked);Timetable.install(context,next);
        Timetable.cancel(context,blocked);
        AlarmIntegrationTest.RejectingAlarmManager.refusedId=blocked.id;
        try{new Reconcile().onReceive(context,new Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED));}
        finally{AlarmIntegrationTest.RejectingAlarmManager.refusedId=null;}
        Timetable.cancel(context,next);
        assertTrue(Timetable.fire(context,next.id,slot,now));
        assertTrue(Timetable.finish(context,next.id,Timetable.load(context,next.id).ringing,false,now));
        Alarm snooze=Timetable.load(context,next.id);Timetable.cancel(context,snooze);
        long elapsed=android.os.SystemClock.elapsedRealtime();
        // The wall clock advances an hour before TIME_SET arrives; 90 elapsed seconds remain.
        snooze.snoozeDeadline=elapsed+90000;snooze.due=now+90000-3600000;
        Timetable.install(context,snooze);
        new Reconcile().onReceive(context,consumeTimerReservation(context,"app.hiro.clocknext.RETRY_RESERVATIONS"));
        Alarm retried=Timetable.load(context,next.id);
        assertTrue("an unrelated failed booking disabled the snoozing alarm",retried.enabled);
        assertEquals(1,retried.snoozeNumber);assertEquals(snooze.snoozeDeadline,retried.snoozeDeadline);
        assertTrue("snooze should retain its elapsed 90 seconds",Math.abs(retried.due-(now+90000))<1500);
        assertEquals(blocked.due,Timetable.load(context,blocked.id).due);
        assertEquals(2,Shadows.shadowOf(context.getSystemService(AlarmManager.class)).getScheduledAlarms().size());
    }

    @Test @Config(shadows=AlarmIntegrationTest.RejectingAlarmManager.class)
    public void anAlarmBookingRetryMustNotReplayOldBootAgainstTheCurrentCountdown(){
        checkCountdownAtSharedRetry(false,false);
    }
    @Test @Config(shadows=AlarmIntegrationTest.RejectingAlarmManager.class)
    public void blockedCountdownCanStillRecoverItsOwnBootAction(){
        checkCountdownAtSharedRetry(true,false);
    }
    @Test @Config(shadows=AlarmIntegrationTest.RejectingAlarmManager.class)
    public void aReplacementCountdownMustNotInheritItsPredecessorsBootRetry(){
        checkCountdownAtSharedRetry(true,true);
    }

    private void checkCountdownAtSharedRetry(boolean blockTimer,boolean replaceTimer){
        android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);
        long now=System.currentTimeMillis(),elapsed=android.os.SystemClock.elapsedRealtime();
        Alarm clock=weekly("independent-booking",now/60000*60000+7200000,127);Timetable.install(context,clock);
        Countdown original=Countdown.read(context);assertTrue(original.start(context,300000));
        SharedPreferences settings=context.createDeviceProtectedStorageContext().getSharedPreferences("countdown",0);
        settings.edit().putLong("deadline",elapsed+270000).putLong("wallDeadline",now+90000).commit();
        AlarmIntegrationTest.RejectingAlarmManager.refusedId=blockTimer?Countdown.ID:clock.id;
        try{new Reconcile().onReceive(context,new Intent(Intent.ACTION_BOOT_COMPLETED));}
        finally{AlarmIntegrationTest.RejectingAlarmManager.refusedId=null;}
        long token=original.generation;
        if(replaceTimer){
            Countdown replacement=Countdown.read(context);assertTrue(replacement.restart(context,90000));
            token=replacement.generation;
        }
        if(!blockTimer || replaceTimer){
            // This timer has a deadline on the current boot. Only its previous wall estimate is stale.
            settings.edit().putLong("wallDeadline",now+90000-3600000).commit();
        }
        new Reconcile().onReceive(context,consumeTimerReservation(context,"app.hiro.clocknext.RETRY_RESERVATIONS"));
        Countdown restored=Countdown.read(context);
        assertEquals("the shared retry must retain the current countdown",Countdown.RUNNING,restored.phase);
        assertEquals(token,restored.generation);
        assertTrue("the original boot conversion is applied once, or the replacement keeps its own deadline",
            Math.abs(restored.left()-90000)<1500);
        assertEquals(2,Shadows.shadowOf(context.getSystemService(AlarmManager.class)).getScheduledAlarms().size());
    }

    @Test @Config(shadows=AlarmIntegrationTest.RejectingAlarmManager.class)
    public void fourSameMinuteBookingsRemainIndependentAcrossEditsStopsAndRetries(){
        android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,7);
        String[] ids={"multi-Aa","multi-BB","multi-C","multi-D"};
        AlarmManager manager=context.getSystemService(AlarmManager.class);
        long slot=(System.currentTimeMillis()/60000+4)*60000;
        ZonedDateTime local=Instant.ofEpochMilli(slot).atZone(ZoneId.systemDefault());
        int day=1<<(local.getDayOfWeek().getValue()-1);
        int[] masks={0,127,day,day | (1<<(local.plusDays(2).getDayOfWeek().getValue()-1))};
        int traces=0;
        for(int removed=0;removed<4;removed++)for(int edited=0;edited<4;edited++){
            if(edited==removed)continue;
            for(boolean delete:new boolean[]{false,true}){
                Map<String,Long> expected=new HashMap<>();
                List<String> speakers=new ArrayList<>();
                for(int i=0;i<4;i++){
                    Alarm a=weekly(ids[i],slot,masks[i]);
                    assertTrue(Timetable.save(context,a));expected.put(a.id,slot);
                    if(i!=removed && i!=edited)speakers.add(a.id);
                }
                Map<String,android.app.PendingIntent> original=checkClockBookings(expected);
                Intent cancelled=Shadows.shadowOf(original.get(ids[removed])).getSavedIntent();
                Intent superseded=Shadows.shadowOf(original.get(ids[edited])).getSavedIntent();
                Alarm gone=Timetable.load(context,ids[removed]);
                if(delete)assertTrue(Timetable.delete(context,gone));
                else{gone.enabled=false;assertTrue(Timetable.save(context,gone));}
                expected.remove(gone.id);checkClockBookings(expected);
                Alarm changed=Timetable.load(context,ids[edited]);
                ZonedDateTime later=local.plusMinutes(3);
                changed.hour=later.getHour();changed.minute=later.getMinute();
                changed.days=127;
                assertTrue(Timetable.save(context,changed));expected.put(changed.id,slot+180000);
                checkClockBookings(expected);
                for(Intent stale:new Intent[]{cancelled,superseded})
                    assertFalse(Timetable.fire(context,stale.getStringExtra("id"),stale.getLongExtra("stamp",0),slot));
                if(delete)Collections.reverse(speakers);
                for(String id:speakers){
                    android.app.PendingIntent op=original.get(id);
                    manager.cancel(op);
                    Intent delivery=Shadows.shadowOf(op).getSavedIntent();
                    assertTrue(Timetable.fire(context,delivery.getStringExtra("id"),delivery.getLongExtra("stamp",0),slot));
                    expected.remove(id);checkClockBookings(expected);
                }
                String first=speakers.get(0),second=speakers.get(1);
                Alarm owner=Timetable.load(context,first),waiting=Timetable.load(context,second);
                assertEquals(Alarm.WAITING_FOR_SPEAKER,waiting.soundSince);
                AlarmIntegrationTest.RejectingAlarmManager.refusedId=first;
                try{assertTrue(Timetable.finish(context,first,owner.ringing,delete,slot));}
                finally{AlarmIntegrationTest.RejectingAlarmManager.refusedId=null;}
                assertEquals(waiting.encode(),Timetable.load(context,second).encode());
                checkClockBookings(expected);
                assertFalse(Timetable.finish(context,first,owner.ringing,!delete,slot));
                assertTrue(Timetable.finish(context,second,waiting.ringing,!delete,slot));
                expected.put(second,slot+300000);checkClockBookings(expected);
                new Reconcile().onReceive(context,consumeTimerReservation(context,"app.hiro.clocknext.RETRY_RESERVATIONS"));
                expected.put(first,slot+300000);checkClockBookings(expected);
                for(String id:speakers){
                    assertEquals(1,Timetable.load(context,id).snoozeNumber);
                    assertFalse(Timetable.fire(context,id,slot,slot+300000));
                }
                for(Alarm a:Timetable.all(context))assertTrue(Timetable.delete(context,a));
                assertTrue(Shadows.shadowOf(manager).getScheduledAlarms().isEmpty());
                traces++;
            }
        }
        assertEquals(24,traces);
    }

    private Map<String,android.app.PendingIntent> checkClockBookings(Map<String,Long> expected){
        Map<String,android.app.PendingIntent> actual=new HashMap<>();
        for(var row:Shadows.shadowOf(context.getSystemService(AlarmManager.class)).getScheduledAlarms()){
            Intent delivery=Shadows.shadowOf(row.operation).getSavedIntent();
            if(!Timetable.FIRE.equals(delivery.getAction()))continue;
            String id=delivery.getStringExtra("id");
            assertNull("duplicate booking for "+id,actual.put(id,row.operation));
            assertNotNull("unexpected clock booking "+id,expected.get(id));
            long time=expected.get(id);
            assertEquals(time,row.getTriggerAtMs());assertEquals(time,row.getAlarmClockInfo().getTriggerTime());
            assertEquals(time,delivery.getLongExtra("stamp",-1));
            Intent editor=Shadows.shadowOf(row.getAlarmClockInfo().getShowIntent()).getSavedIntent();
            assertEquals(id,editor.getStringExtra("id"));assertEquals(Editor.class.getName(),editor.getComponent().getClassName());
        }
        assertEquals(expected.keySet(),actual.keySet());
        return actual;
    }

    @Test @Config(shadows=AlarmIntegrationTest.RejectingAlarmManager.class)
    public void refusedCountdownRecordsItsBootConversionBeforeAnotherClockAdjustment(){
        android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);
        long now=System.currentTimeMillis(),elapsed=android.os.SystemClock.elapsedRealtime();
        Alarm clock=weekly("still-booked",now/60000*60000+7200000,127);Timetable.install(context,clock);
        Countdown original=Countdown.read(context);assertTrue(original.start(context,300000));
        SharedPreferences settings=context.createDeviceProtectedStorageContext().getSharedPreferences("countdown",0);
        settings.edit().putLong("deadline",elapsed+270000).putLong("wallDeadline",now+90000).commit();
        AlarmIntegrationTest.RejectingAlarmManager.refusedId=Countdown.ID;
        try{new Reconcile().onReceive(context,new Intent(Intent.ACTION_BOOT_COMPLETED));}
        finally{AlarmIntegrationTest.RejectingAlarmManager.refusedId=null;}
        assertTrue("rebased elapsed deadline must survive the system refusal",
            Math.abs(Countdown.read(context).left()-90000)<1500);
        // Simulate a wall-only jump while the other alarm remains installed.
        settings.edit().putLong("wallDeadline",now+90000-3600000).commit();
        new Reconcile().onReceive(context,consumeTimerReservation(context,"app.hiro.clocknext.RETRY_RESERVATIONS"));
        Countdown restored=Countdown.read(context);
        assertEquals(Countdown.RUNNING,restored.phase);
        assertTrue(Math.abs(restored.left()-90000)<1500);
        assertEquals(2,Shadows.shadowOf(context.getSystemService(AlarmManager.class)).getScheduledAlarms().size());
    }

    @Test public void onlyTheUnwrittenCountdownStateReplaysItsBootAfterStorageRecovers(){
        android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);
        long now=System.currentTimeMillis(),elapsed=android.os.SystemClock.elapsedRealtime();
        Alarm other=weekly("persisted-other-clock",now/60000*60000+7200000,127);Timetable.install(context,other);
        for(boolean visibleInMemory:new boolean[]{false,true}){
            Countdown timer=Countdown.read(context);assertTrue(timer.start(context,300000));
            SharedPreferences prefs=context.createDeviceProtectedStorageContext().getSharedPreferences("countdown",0);
            prefs.edit().putLong("deadline",elapsed+270000).putLong("wallDeadline",now+90000).commit();
            FailedTimerWrites storage=new FailedTimerWrites(context,2);storage.applyInMemory=visibleInMemory;
            new Reconcile().onReceive(storage,new Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED));
            assertEquals(0,storage.refused.get());
            if(visibleInMemory)prefs.edit().putLong("wallDeadline",now+90000-3600000).commit();
            new Reconcile().onReceive(context,consumeTimerReservation(context,"app.hiro.clocknext.RETRY_RESERVATIONS"));
            Countdown restored=Countdown.read(context);
            assertEquals(Countdown.RUNNING,restored.phase);
            assertTrue("saved or newly recovered elapsed time",Math.abs(restored.left()-90000)<1500);
            assertEquals(other.due,Timetable.load(context,other.id).due);
            assertTrue(restored.reset(context));
        }
    }


    @Test public void silentAlarmCanRaiseAndRestoreItsVolumeWhenTheVolumeFileRejectsTheBackup(){
        int stream=AudioManager.STREAM_ALARM;
        AudioManager audio=context.getSystemService(AudioManager.class);
        audio.setStreamVolume(stream,0,0);
        boolean originalMute=audio.isStreamMute(stream);
        AlarmVolume starting=new AlarmVolume(refuseNextWrite("ring_volume"));
        assertTrue("a writable secondary file can preserve the original volume",starting.maximum(stream));
        assertEquals(audio.getStreamMaxVolume(stream),audio.getStreamVolume(stream));
        assertFalse(audio.isStreamMute(stream));
        // Simulate a fresh service object recovering the original level from storage.
        new AlarmVolume(context).restore();
        assertEquals(0,audio.getStreamVolume(stream));assertEquals(originalMute,audio.isStreamMute(stream));
    }

    @Test public void unplayedOneShotSurvivesRebootAtTheSecondOccurrenceOfItsLocalTime(){
        for(String[] transition:new String[][]{
            {"America/New_York","2026-11-01T01:30"},
            {"Australia/Lord_Howe","2026-04-05T01:45"}}){
            TimeZone.setDefault(TimeZone.getTimeZone(transition[0]));
            ZoneId zone=ZoneId.systemDefault();
            ZonedDateTime earlier=LocalDateTime.parse(transition[1]).atZone(zone).withEarlierOffsetAtOverlap();
            long first=earlier.toInstant().toEpochMilli(),second=earlier.withLaterOffsetAtOverlap().toInstant().toEpochMilli();
            assertTrue(second-first>=1800000);
            for(String action:new String[]{Intent.ACTION_LOCKED_BOOT_COMPLETED,Intent.ACTION_BOOT_COMPLETED,null}){
                for(long offset:new long[]{-120000,0,Timetable.MAX_RING-1,Timetable.MAX_RING}){
                    Alarm a=weekly("once-in-overlap",first,0);Timetable.install(context,a);
                    long now=second+offset;
                    assertTrue(Timetable.reconcileAlarm(context,a,action,now));
                    Alarm saved=Timetable.load(context,a.id);
                    String at=transition[0]+" offset="+offset+" action="+action;
                    assertEquals(at,offset<Timetable.MAX_RING,saved.enabled);
                    assertEquals(at,offset<Timetable.MAX_RING?second:0,saved.due);
                    if(saved.enabled){
                        assertEquals(at,second,context.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
                        assertFalse(at,Timetable.fire(context,a.id,first,Math.max(now,second)));
                        Timetable.cancel(context,saved);
                        assertTrue(at,Timetable.fire(context,a.id,second,Math.max(now,second)));
                        assertFalse(at,Timetable.fire(context,a.id,second,Math.max(now,second)));
                    }
                    Timetable.delete(context,Timetable.load(context,a.id));
                }
            }
        }
    }

    @Test public void sameOffsetTimezoneBroadcastRecoversTodaysUnplayedRepeatAfterLongShutdown(){
        long recent=System.currentTimeMillis()/60000*60000;
        for(long offset:new long[]{0,2000,Timetable.MAX_RING-1,Timetable.MAX_RING}){
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));
            int weekday=1<<(Instant.ofEpochMilli(recent).atZone(ZoneId.systemDefault()).getDayOfWeek().getValue()-1);
            for(int days:new int[]{weekday,127}){
                Alarm a=weekly("same-offset-repeat",recent-7*86400000L,days);Timetable.install(context,a);
                TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"));
                if(offset==0){
                    new Reconcile().onReceive(context,new Intent(Intent.ACTION_TIMEZONE_CHANGED));
                    new Reconcile().onReceive(context,new Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED));
                }else assertTrue(Timetable.reconcileAlarm(context,a,Intent.ACTION_TIMEZONE_CHANGED,recent+offset));
                Alarm saved=Timetable.load(context,a.id);
                long expected=offset<Timetable.MAX_RING?recent:recent+(days==127?1:7)*86400000L;
                assertEquals("days="+days+" offset="+offset,expected,saved.due);
                assertEquals(expected,context.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
                assertFalse(Timetable.fire(context,a.id,recent-7*86400000L,recent+offset));
                if(offset<Timetable.MAX_RING){
                    Timetable.cancel(context,saved);
                    assertTrue(Timetable.fire(context,a.id,recent,recent+offset));
                    assertFalse(Timetable.fire(context,a.id,recent,recent+offset));
                }
                Timetable.delete(context,Timetable.load(context,a.id));
            }
        }
    }

    @Test public void unlockingAfterDirectBootDoesNotDiscardElapsedSnoozesOrCountdowns(){
        for(long clockJump:new long[]{3600000L,-3600000L})checkTwoBootBroadcasts(-1,clockJump);
    }

    @Test public void bootCountBecomingReadableOnUnlockPreservesDirectBootDeadlines(){
        for(long clockJump:new long[]{3600000L,-3600000L})checkTwoBootBroadcasts(12,clockJump);
    }

    private void checkTwoBootBroadcasts(int unlockedCount,long clockJump){
        android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);
        long now=System.currentTimeMillis(),elapsed=android.os.SystemClock.elapsedRealtime();
        Alarm snooze=new Alarm("direct-boot-snooze");
        snooze.snoozeNumber=4;snooze.snoozeBoot=11;snooze.snoozeDeadline=elapsed+210000;snooze.due=now+90000;
        Timetable.install(context,snooze);
        assertTrue(Countdown.read(context).start(context,300000));
        SharedPreferences settings=context.createDeviceProtectedStorageContext().getSharedPreferences("countdown",0);
        settings.edit().putLong("deadline",elapsed+250000).putLong("wallDeadline",now+90000).commit();
        new Reconcile().onReceive(context,new Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED));
        Alarm anchored=Timetable.load(context,snooze.id);
        assertTrue(Math.abs(anchored.snoozeDeadline-(elapsed+90000))<1500);
        Countdown timer=Countdown.read(context);
        assertTrue(Math.abs(timer.left()-90000)<1500);
        // Model a one-hour RTC adjustment without advancing the elapsed clock. Neither
        // raw booking has been revised yet when the user's first unlock arrives.
        Timetable.cancel(context,anchored);anchored.due-=clockJump;Timetable.install(context,anchored);
        settings.edit().putLong("wallDeadline",timer.wallDeadline-clockJump).commit();
        android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,unlockedCount);
        new Reconcile().onReceive(context,new Intent(Intent.ACTION_BOOT_COMPLETED));
        Alarm restored=Timetable.load(context,snooze.id);
        assertTrue("unlock canceled a snooze on this boot",restored.enabled);
        assertEquals(4,restored.snoozeNumber);
        assertEquals(anchored.snoozeDeadline,restored.snoozeDeadline);
        assertTrue(Math.abs(restored.due-(now+90000))<1500);
        Countdown after=Countdown.read(context);
        assertEquals(Countdown.RUNNING,after.phase);assertEquals(timer.deadline,after.deadline);
        assertEquals(2,Shadows.shadowOf(context.getSystemService(AlarmManager.class)).getScheduledAlarms().size());
        Timetable.delete(context,restored);assertTrue(after.reset(context));
    }

    @Test public void aLaterBootWithADifferentCounterStillRestoresFromWallTime(){
        android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,11);
        new Reconcile().onReceive(context,new Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED));
        android.provider.Settings.Global.putInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,12);
        long now=System.currentTimeMillis(),elapsed=android.os.SystemClock.elapsedRealtime();
        Alarm a=new Alarm("different-boot");
        a.snoozeNumber=2;a.snoozeBoot=-1;a.snoozeDeadline=elapsed+220000;a.due=now+45000;
        Timetable.install(context,a);
        new Reconcile().onReceive(context,new Intent(Intent.ACTION_BOOT_COMPLETED));
        Alarm restored=Timetable.load(context,a.id);
        assertTrue(Math.abs(restored.snoozeDeadline-(elapsed+45000))<1500);
        assertEquals(12,restored.snoozeBoot);
    }
    @Test public void editingOtherWeekdaysWhileTodayIsBeingDeliveredDoesNotLoseThisAlarm(){
        checkWeekdayEdit(0);
    }

    @Test public void editingOtherWeekdaysWhileRingingKeepsThePlayingOccurrence(){
        checkWeekdayEdit(1);
    }

    @Test @Config(instrumentedPackages={"app.hiro.clocknext.Timetable"})
    public void editingOtherWeekdaysKeepsThePendingSnooze(){
        checkWeekdayEdit(2);
    }

    private void checkWeekdayEdit(int phase){
        long now=System.currentTimeMillis(),slot=now/60000*60000-60000;
        ZonedDateTime local=Instant.ofEpochMilli(slot).atZone(ZoneId.systemDefault());
        if(phase==2)assertTrue(android.os.SystemClock.setCurrentTimeMillis(now));
        int today=1<<(local.getDayOfWeek().getValue()-1);
        int another=1<<(local.plusDays(2).getDayOfWeek().getValue()-1);
        Alarm a=weekly("day-change",slot,today);
        Timetable.install(context,a);
        if(phase>0){
            Timetable.cancel(context,a);
            assertTrue(Timetable.fire(context,a.id,slot,now));
            if(phase==2)assertTrue(Timetable.finish(context,a.id,Timetable.load(context,a.id).ringing,true,now));
        }
        Alarm before=Timetable.load(context,a.id);
        Alarm edit=Timetable.load(context,a.id);edit.days|=another;edit.vibrate=false;
        assertTrue(Timetable.save(context,edit));
        Alarm saved=Timetable.load(context,a.id);
        assertEquals(today|another,saved.days);assertFalse(saved.vibrate);
        assertEquals(before.ringing,saved.ringing);assertEquals(before.snoozeNumber,saved.snoozeNumber);
        assertEquals(before.due,saved.due);assertEquals(before.snoozeDeadline,saved.snoozeDeadline);
        if(phase!=1){
            AlarmManager manager=context.getSystemService(AlarmManager.class);
            assertEquals(before.due,manager.getNextAlarmClock().getTriggerTime());
            var bookings=Shadows.shadowOf(manager).getScheduledAlarms();
            assertEquals(1,bookings.size());
            Intent delivery=Shadows.shadowOf(bookings.get(0).operation).getSavedIntent();
            assertEquals(Timetable.FIRE,delivery.getAction());
            assertEquals(a.id,delivery.getStringExtra("id"));assertEquals(before.due,delivery.getLongExtra("stamp",0));
            if(phase==2)ShadowSystemClock.advanceBy(Duration.ofMillis(Alarm.SNOOZE_INTERVAL));
            assertTrue(Timetable.fire(context,a.id,before.due,phase==2?now+Alarm.SNOOZE_INTERVAL:now));
        }
    }

    @Test public void anExcludedWeekdayStillCancelsTheUnplayedRegularAlarm(){
        long now=System.currentTimeMillis(),slot=now/60000*60000-60000;
        ZonedDateTime local=Instant.ofEpochMilli(slot).atZone(ZoneId.systemDefault());
        Alarm a=weekly("remove-today",slot,127);Timetable.install(context,a);
        a.days=1<<(local.plusDays(1).getDayOfWeek().getValue()-1);
        assertTrue(Timetable.save(context,a));
        assertEquals(local.plusDays(1).toInstant().toEpochMilli(),Timetable.load(context,a.id).due);
        assertFalse(Timetable.fire(context,a.id,slot,now));
    }

    @Test public void crossingTheDateLineCanBringAnAlreadyBookedWeekendAlarmDueToday(){
        ZoneId before=ZoneId.of("Pacific/Pago_Pago"),after=ZoneId.of("Pacific/Apia");
        LocalDateTime local=LocalDateTime.of(2026,12,5,7,30);
        long old=local.atZone(before).toInstant().toEpochMilli(),target=local.atZone(after).toInstant().toEpochMilli();
        assertEquals(86400000L,old-target);
        for(String action:new String[]{Intent.ACTION_TIMEZONE_CHANGED,null}){
            TimeZone.setDefault(TimeZone.getTimeZone(before));
            Alarm a=weekly("weekend",old,96);Timetable.install(context,a);
            TimeZone.setDefault(TimeZone.getTimeZone(after));
            assertTrue(Timetable.reconcileAlarm(context,Timetable.load(context,a.id),action,target+2000));
            assertEquals(target,Timetable.load(context,a.id).due);
            assertEquals(target,context.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
            assertTrue(Timetable.fire(context,a.id,target,target+2000));
            assertFalse(Timetable.fire(context,a.id,old,target+2000));
            Timetable.cancel(context,weekly(a.id,target,96));
            Timetable.delete(context,Timetable.load(context,a.id));
        }
    }

    @Test public void anOldOneShotFireOnTheOtherSideOfTheDateLineWaitsForItsBookedDate(){
        ZoneId before=ZoneId.of("Pacific/Apia"),after=ZoneId.of("Pacific/Pago_Pago");
        LocalDateTime local=LocalDateTime.of(2026,12,5,7,30);
        long old=local.atZone(before).toInstant().toEpochMilli(),target=local.atZone(after).toInstant().toEpochMilli();
        TimeZone.setDefault(TimeZone.getTimeZone(before));
        Alarm a=weekly("dateline-one-shot",old,0);Timetable.install(context,a);
        TimeZone.setDefault(TimeZone.getTimeZone(after));
        Timetable.cancel(context,a);
        assertFalse(Timetable.fire(context,a.id,old,old+2000));
        assertEquals(target,Timetable.load(context,a.id).due);
        assertEquals(target,context.getSystemService(AlarmManager.class).getNextAlarmClock().getTriggerTime());
        assertTrue(Timetable.fire(context,a.id,target,target+2000));
    }

    @Test public void dateLineChangeBeforeYesterdaysLocalHourCannotMoveTomorrowToToday(){
        ZoneId before=ZoneId.of("Pacific/Apia"),after=ZoneId.of("Pacific/Pago_Pago");
        LocalDateTime local=LocalDateTime.of(2026,12,5,7,30);
        long old=local.atZone(before).toInstant().toEpochMilli(),target=local.atZone(after).toInstant().toEpochMilli();
        TimeZone.setDefault(TimeZone.getTimeZone(before));
        Alarm a=weekly("tomorrow-on-arrival",old,0);Timetable.install(context,a);
        TimeZone.setDefault(TimeZone.getTimeZone(after));
        assertTrue(Timetable.reconcileAlarm(context,Timetable.load(context,a.id),null,old-60000));
        assertEquals(target,Timetable.load(context,a.id).due);
        assertFalse(Timetable.fire(context,a.id,old,old+2000));
        assertTrue(Timetable.fire(context,a.id,target,target+2000));
    }
    private Countdown timerWaitingBehindAClock(){
        long now=System.currentTimeMillis();if(now%60_000==0)now--;
        Alarm owner=new Alarm("active");owner.due=now;Timetable.install(context,owner);
        assertTrue(Timetable.fire(context,owner.id,owner.due,now));
        Countdown timer=Countdown.read(context);assertTrue(timer.start(context,1000));
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1));
        assertTrue(timer.fire(context,timer.generation,now+1000));
        assertEquals(Alarm.WAITING_FOR_SPEAKER,timer.soundSince);
        return timer;
    }

    @Test public void timerQueueExtensionSurvivesOneRejectedWriteAndAColdRead(){
        Countdown timer=timerWaitingBehindAClock();
        long oldLimit=timer.soundDeadline;
        FailedTimerWrites storage=new FailedTimerWrites(context,1);
        Alarm inserted=new Alarm("earlier-delivered-late");
        long earlier=timer.wallDeadline-1;if(earlier%60_000==0)earlier--;
        inserted.due=earlier;Timetable.install(context,inserted);
        assertTrue(Timetable.fire(storage,inserted.id,earlier,System.currentTimeMillis()));
        Countdown restored=Countdown.read(context);
        assertTrue("the earlier alarm adds a complete turn",restored.soundDeadline>=oldLimit+Timetable.MAX_RING-1000);
        ShadowSystemClock.advanceBy(Duration.ofMillis(oldLimit-android.os.SystemClock.elapsedRealtime()+1));
        assertTrue(Timetable.canResumeSound(context,restored.ringingAlarm(),System.currentTimeMillis()));
    }

    @Test public void promotedTimerCannotRestartItsFullWaitAfterATransientWriteFailure(){
        Countdown timer=timerWaitingBehindAClock();
        FailedTimerWrites storage=new FailedTimerWrites(context,1);
        long now=System.currentTimeMillis();
        timer.beginQueuedSound(storage,now);
        Countdown restored=Countdown.read(context);
        assertEquals("a promoted timer must retain its real start",now,restored.soundSince);
        assertEquals(0,restored.waitUntil);assertEquals(0,restored.waitWindow);
        ShadowSystemClock.advanceBy(Duration.ofMillis(Timetable.MAX_RING));
        assertFalse(Timetable.canResumeSound(context,restored.ringingAlarm(),System.currentTimeMillis()));
    }
    @Test public void retryPersistsThePromotedTimerWindowWithoutExtendingIt(){
        Countdown timer=timerWaitingBehindAClock();
        FailedTimerWrites storage=new FailedTimerWrites(context,2);
        long started=System.currentTimeMillis();
        timer.beginQueuedSound(storage,started);
        long limit=timer.soundDeadline;
        Intent retry=consumeTimerReservation(context,"app.hiro.clocknext.RETRY_RESERVATIONS");
        ShadowSystemClock.advanceBy(Duration.ofSeconds(25));
        new Reconcile().onReceive(context,retry);
        Countdown saved=Countdown.read(context);
        assertEquals(timer.ringing,saved.ringing);
        assertTrue(saved.soundSince>0);assertEquals(limit,saved.soundDeadline);
        assertEquals(25_000,saved.ringingAlarm().soundAge(context,System.currentTimeMillis()));
        assertEquals(0,saved.waitUntil);
    }

    @Test public void deferredQueueWriteCannotReplaceTheNextCountdown(){
        Countdown timer=timerWaitingBehindAClock();
        timer.beginQueuedSound(new FailedTimerWrites(context,2),System.currentTimeMillis());
        Intent retry=consumeTimerReservation(context,"app.hiro.clocknext.RETRY_RESERVATIONS");
        assertTrue(Countdown.read(context).dismiss(context,timer.ringing));
        Countdown later=Countdown.read(context);assertTrue(later.start(context,120000));
        new Reconcile().onReceive(context,retry);
        Countdown saved=Countdown.read(context);
        assertEquals(Countdown.RUNNING,saved.phase);assertEquals(later.generation,saved.generation);
        assertEquals(later.deadline,saved.deadline);assertEquals(0,saved.ringing);
    }
}
