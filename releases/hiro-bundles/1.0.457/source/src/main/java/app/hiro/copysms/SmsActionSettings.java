package app.hiro.copysms;

/** Implemented by the stock listener using its current, in-memory settings. */
public interface SmsActionSettings {
    int READ = 1;
    int DISMISS = 2;

    int smsActionFlags();

}
