package app.zipper.knot;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.WeakHashMap;

final class RoomControls {
    private final ClassLoader loader;
    private final RoomBindings b;
    RoomControls(ClassLoader loader, RoomBindings bindings) { this.loader = loader; this.b = bindings; }
    private Class<?> type(String name) throws ClassNotFoundException { return Class.forName(name, false, loader); }

    void hookAssist() throws ReflectiveOperationException {
        Knot.module.hook(type(b.assist).getDeclaredConstructor(Context.class)).intercept(chain -> {
            Object result = chain.proceed();
            View row = (View) chain.getThisObject();
            row.setVisibility(View.GONE);
            row.setImportantForAccessibility(4); // IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            row.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                public void onViewAttachedToWindow(View v) {
                    ViewGroup.LayoutParams lp = v.getLayoutParams();
                    if (lp != null && lp.height != 0) { lp.height = 0; v.setLayoutParams(lp); }
                }
                public void onViewDetachedFromWindow(View v) {}
            });
            return result;
        });
    }
    void hookCalendar() throws ReflectiveOperationException {
        Class<?> owner = type(b.header), slot = type(b.slot), action = type(b.action);
        Field helper = owner.getDeclaredField(b.helper);
        helper.setAccessible(true);
        Method getButton = helper.getType().getDeclaredMethod(b.getButton, slot);
        getButton.setAccessible(true);
        Method visibility = getButton.getReturnType().getMethod("setButtonVisibility", int.class);
        Method render = owner.getDeclaredMethod(b.bindButton, slot, action, int.class, int.class);
        Knot.module.hook(render).intercept(chain -> {
            Object result = chain.proceed();
            if ("CALENDAR_BUTTON".equals(((Enum<?>) chain.getArg(1)).name())) {
                Object button = getButton.invoke(helper.get(chain.getThisObject()), chain.getArg(0));
                if (button != null) visibility.invoke(button, View.GONE);
            }
            return result;
        });
    }
    void hookMicrophone() throws ReflectiveOperationException {
        Class<?> owner = type(b.input), record = type(b.record);
        Field icon = owner.getDeclaredField(b.icon);
        icon.setAccessible(true);
        Method bind = owner.getDeclaredMethod(b.bindInput, type(b.state));
        WeakHashMap<View, Integer> previous = new WeakHashMap<>();
        Knot.module.hook(bind).intercept(chain -> {
            View button = (View) icon.get(chain.getThisObject());
            boolean microphone = record.isInstance(chain.getArg(0));
            if (button != null && !microphone) {
                Integer old = previous.remove(button);
                if (old != null && button.getVisibility() == View.GONE) button.setVisibility(old);
            }
            Object result = chain.proceed();
            if (button != null && microphone && button.getVisibility() != View.GONE) {
                previous.put(button, button.getVisibility());
                button.setVisibility(View.GONE);
            }
            return result;
        });
    }
}
