package app.zipper.knot;

import android.content.Context;

/** Post LINE's own chat-list refresh event after the user commits a new selection. */
final class TalkOrderRefresh {
    static void request() {
        try {
            Context ctx = SettingsStore.getContext();
            ClassLoader cl = ctx.getClassLoader();
            LineVersion.Config cfg = LineVersion.get();
            if (cfg == null || cfg.eventBus.busClass.isEmpty()) return;
            Object provider = Reflect.getStaticObjectField(Reflect.findClass(cfg.eventBus.busClass, cl), cfg.eventBus.providerField);
            Object bus = Reflect.callStaticMethod(Reflect.findClass(cfg.services.locatorClass, cl), cfg.services.methodLocate, ctx, provider);
            Object event = Reflect.getStaticObjectField(Reflect.findClass(cfg.permanentHideChat.updateViewEventClass, cl), cfg.permanentHideChat.updateViewEventChatList);
            Reflect.callMethod(bus, cfg.eventBus.methodPost, event);
        } catch (RuntimeException | LinkageError error) {
            Knot.log("Knot: Talk order will be applied on next list load", error);
        }
    }
}
