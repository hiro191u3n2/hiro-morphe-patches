package app.hiro.yahoorefresh.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.List;
import java.util.Set;

final class LiveStatusHook {
    static void install(BytecodePatchContext ctx) {
        String setup = "Ljp/co/yahoo/android/weather/feature/widget/ui/setup/WidgetSetupActivity;";
        var activity = ctx.mutableClassDefBy(setup);
        String menu = "Landroid/view/Menu;";
        if (!"Lzt;".equals(activity.getSuperclass()) || activity.getMethods().stream().anyMatch(m -> m.getName().equals("onCreateOptionsMenu")))
            throw new IllegalStateException("現在の天気のウィジェット設定画面が一致しません");
        // Keep every stock item and add the status action only for the chosen live widget.
        var code = new ImmutableMethodImplementation(3, List.of(
                new BuilderInstruction35c(Opcode.INVOKE_SUPER, 2, 1, 2, 0, 0, 0,
                        new ImmutableMethodReference(activity.getSuperclass(), "onCreateOptionsMenu", List.of(menu), "Z")),
                new BuilderInstruction11x(Opcode.MOVE_RESULT, 0),
                new BuilderInstruction35c(Opcode.INVOKE_STATIC, 3, 1, 2, 0, 0, 0,
                        new ImmutableMethodReference("LHiroWidgetStatus;", "menu", List.of("Landroid/app/Activity;", menu, "Z"), "Z")),
                new BuilderInstruction11x(Opcode.MOVE_RESULT, 0),
                new BuilderInstruction11x(Opcode.RETURN, 0)), List.of(), List.of());
        activity.getMethods().add(new MutableMethod(new ImmutableMethod(setup, "onCreateOptionsMenu",
                List.of(new ImmutableMethodParameter(menu, Set.of(), null)), "Z", 1, Set.of(), Set.of(), code)));

        String context = "Landroid/content/Context;", manager = "Landroid/appwidget/AppWidgetManager;", views = "Landroid/widget/RemoteViews;";
        var session = ctx.mutableClassDefBy("Lxy;");
        var render = session.getMethods().stream().filter(m -> m.getName().equals("b") &&
                m.getParameterTypes().equals(List.of("Lxy;", context, "La23;", "Lcu1;"))).findFirst().orElseThrow().getImplementation();
        if (render == null || render.getRegisterCount() != 25) throw new IllegalStateException("Glance session signature");
        int position = -1;
        var instructions = render.getInstructions();
        for (int i = 2; i < instructions.size(); i++) {
            var op = instructions.get(i);
            if (!(op instanceof ReferenceInstruction) || !((ReferenceInstruction) op).getReference().toString().equals(manager + "->updateAppWidget(I" + views + ")V")) continue;
            FiveRegisterInstruction invoke = (FiveRegisterInstruction) op;
            if (position >= 0 || op.getOpcode() != Opcode.INVOKE_VIRTUAL || invoke.getRegisterCount() != 3 ||
                    invoke.getRegisterC() != 1 || invoke.getRegisterD() != 4 || invoke.getRegisterE() != 0 ||
                    !(instructions.get(i-1) instanceof ReferenceInstruction) || !((ReferenceInstruction)instructions.get(i-1)).getReference().toString().equals("Lny;->a:I")
                    || instructions.get(i-2).getOpcode() != Opcode.IF_EQZ) throw new IllegalStateException("Glance delivery operands");
            position = i;
        }
        if (position < 0) throw new IllegalStateException("Glance delivery not found");
        render.replaceInstruction(position, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 5, 1, 4, 0, 14, 2,
                new ImmutableMethodReference("LHiroWidgetDelivery;", "send", List.of(manager, "I", views, context, "Lxy;"), "V")));
    }
}
