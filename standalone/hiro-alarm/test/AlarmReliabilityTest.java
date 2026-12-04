package app.hiro.clock;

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
        Alarm rearmed=Timetable.load(context,alarm.id); rearmed.due=slot; Timetable.store(context,rearmed);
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

}
