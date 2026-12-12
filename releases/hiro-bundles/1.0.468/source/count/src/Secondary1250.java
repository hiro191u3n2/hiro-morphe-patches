package app.hiro.newxui.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.*;

/** Independent native counters which bypass the shared X count formatter. */
final class Secondary1250 {
    enum Site {
        CREATOR(6, "Lcom/x/creator/subscriptions/j1;", "d", "2609612d309d5ea5358c7a08c4daddd435cc07d70d754307f803935eb5475503",0,4,0,"J"),
        PROMOTION_REACH(7, "Lcom/x/quickpromote/c0;", "o", "9b91c51bf9e40461eba96510f87dbe25fad3cfe86708d90ca4a73a45906496c1",0,6,0,"I"),
        PROMOTION_TOTAL(6, "Lcom/x/quickpromote/z1;", "a", "76ba5c2be3443dec6d40f4c434225c4ee99a770d721522173965ea9371ea45c5",0,4,0,"J"),
        SPORTS(4, "Lcom/google/android/gms/internal/mlkit_vision_common/k8;", "a", "28b80f60119fb0e0448b5ce8f2ba6e91eb5b09e71cea768b60758a3bbefe4369",0,2,0,"J"),
        SPACE(12, "Lcom/x/spaces/notification/d;", "b", "d76c27af861e44f385c2d277a56183637f3040d70d89c2570224120088e7a0bd",132,3,1,"I"),
        CAMERA(54, "Lcom/x/camera/capture/g4;", "f", "a9c43349041b999f89ae9da7e75ed2a775f00d03c0d7ba29523460f02569a365",599,9,11,"J"),
        STOCK_CARD(12, "Lai/x/grok/cards/o6;", "a", "212519737de12225d6b14f74b968081100d189a31cf00c97f88b2b4f5a530990",6,0,2,"D");

        final String type,name,fingerprint,parameter;
        final int registers,insert,raw,temp;
        Site(int registers,String type,String name,String fingerprint,int insert,int raw,int temp,String parameter) {
            this.registers=registers;this.type=type;this.name=name;this.fingerprint=fingerprint;this.insert=insert;
            this.raw=raw;this.temp=temp;this.parameter=parameter;
        }

        Method find(ClassDef cls) {
            for (Method m:cls.getMethods()) {
                if (name.equals(m.getName()) && m.getImplementation()!=null
                        && m.getImplementation().getRegisterCount()==registers
                        && fingerprint.equals(ChatRecommendationsHook.fingerprint(ChatRecommendationsHook.code(m)))) return m;
            }
            throw new IllegalStateException("Xの件数表示を確認できません: "+type+"->"+name);
        }

        void apply(MutableMethodImplementation body) {
            int pos=insert;
            if (this==STOCK_CARD) {
                // Use the native unscaled double branch, retaining the currency, sign and decimals.
                Label unscaled=body.newLabelForIndex(30);
                body.addInstruction(pos++,new BuilderInstruction35c(Opcode.INVOKE_STATIC,0,0,0,0,0,0,
                        new ImmutableMethodReference(FullCountsPatch.OPTIONS,"enabled",Collections.emptyList(),"Z")));
                body.addInstruction(pos++,new BuilderInstruction11x(Opcode.MOVE_RESULT,temp));
                body.addInstruction(pos,new BuilderInstruction21t(Opcode.IF_NEZ,temp,unscaled));
                return;
            }

            Label original=body.newLabelForIndex(insert);
            Label resume=this==SPACE ? body.newLabelForIndex(161) : this==CAMERA ? body.newLabelForIndex(651) : null;
            boolean wide="J".equals(parameter);
            body.addInstruction(pos++,new BuilderInstruction35c(Opcode.INVOKE_STATIC,wide?2:1,raw,wide?raw+1:0,0,0,0,
                    new ImmutableMethodReference(FullCountsPatch.OPTIONS,"groupIfEnabled",Collections.singletonList(parameter),"Ljava/lang/String;")));
            body.addInstruction(pos++,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,temp));
            body.addInstruction(pos++,new BuilderInstruction21t(Opcode.IF_EQZ,temp,original));
            if (resume==null) {
                body.addInstruction(pos,new BuilderInstruction11x(Opcode.RETURN_OBJECT,temp));
            } else {
                body.addInstruction(pos++,new BuilderInstruction12x(Opcode.MOVE_OBJECT,this==SPACE?9:6,temp));
                body.addInstruction(pos,new BuilderInstruction30t(Opcode.GOTO_32,resume));
            }
        }
    }

    static void apply(BytecodePatchContext context) {
        // Check every independent formatter before making any changes to this APK.
        Map<Site,MutableMethod> methods = new EnumMap<>(Site.class);
        for (Site site:Site.values()) {
            methods.put(site, (MutableMethod)site.find(context.mutableClassDefBy(site.type)));
        }
        FullCount1250.apply(context.mutableClassDefBy(FullCount1250.TYPE));
        for (Map.Entry<Site,MutableMethod> entry : methods.entrySet()) {
            entry.getKey().apply(entry.getValue().getImplementation());
        }
    }
}
