package app.hiro.knot.patches;
import java.util.*;
import app.morphe.patcher.patch.BytecodePatchContext;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import static com.android.tools.smali.dexlib2.Opcode.*;
import static app.hiro.knot.patches.RecallInjection.*;
import app.morphe.patcher.patch.AppTarget;
/** Keep every earlier version in its original patch. No wildcard support. */
public final class Knot340 {
 public static final String BETA="3.4.0-beta1";
 public static List<AppTarget> targets(List<AppTarget> current){
  ArrayList<AppTarget> out=new ArrayList<>();
  out.add(new AppTarget(BETA, Collections.emptyMap(),false,null,null));
  out.addAll(current);return out;
 }
 public static boolean matches(String a,Object b){
  return a.equals(b)||("3.3.1".equals(a)&&BETA.equals(b))||(BETA.equals(a)&&"3.3.1".equals(b));
 }

 static void require(boolean ok,String name){if(!ok)throw new IllegalStateException("Knot 3.4.0-beta1 "+name);}
 // 3.4.0-beta1 resolves new symbols for groups and scheduled messages. Preserve
 // the identity check for the lazy hooks but let Knot read its own complete cache.
 public static void nativeBetaMapping(BytecodePatchContext ctx){
  if(!BETA.equals(ctx.getPackageMetadata().getVersionName()))return;
  for(var m:ctx.mutableClassDefBy(K+"ColdStartHost331;").getMethods()){
   if(!m.getName().equals("direct"))continue;
   var body=m.getImplementation();
   require(body.getRegisterCount()==10,"direct");
   var ins=body.getInstructions();
   int n=-1;
   for(int j=0;j<ins.size();j++)if(ins.get(j) instanceof ReferenceInstruction &&
     ((ReferenceInstruction)ins.get(j)).getReference().toString().matches("Lapp/zipper/knot/VerifiedTable[0-9]*;->create\\(\\)Lapp/zipper/knot/LineVersion[$]Config;"))n=j;
   for(int i=0;i<ins.size();i++)if(i>68 || ins.get(i) instanceof ReferenceInstruction && ((ReferenceInstruction)ins.get(i)).getReference().toString().contains("Table")) System.out.println("Cold340 "+i+" "+ins.get(i).getOpcode()+" "+(ins.get(i) instanceof ReferenceInstruction?((ReferenceInstruction)ins.get(i)).getReference():""));
   require(n>0&&ins.get(n+1).getOpcode()==MOVE_RESULT_OBJECT&&ins.get(n+2).getOpcode()==IF_EQZ&&ins.get(n+3).getOpcode()==CONST_4&&ins.get(n+4).getOpcode()==SPUT_BOOLEAN&&ins.get(n+5).getOpcode()==RETURN_OBJECT,"beta mapping gate");
   // v2 is the existing null fallback. v3 marks a verified LINE installation only.
   require(((OneRegisterInstruction)ins.get(n+4)).getRegisterA()==3&&ins.get(2).getOpcode()==CONST_4&&((OneRegisterInstruction)ins.get(2)).getRegisterA()==2&&((NarrowLiteralInstruction)ins.get(2)).getNarrowLiteral()==0,"mapping registers");
   for(int j=n;j<n+3;j++)body.replaceInstruction(j,new BuilderInstruction10x(NOP));
   body.replaceInstruction(n+5,new BuilderInstruction11x(RETURN_OBJECT,2));
   return;
  }
  throw new IllegalStateException("Missing startup");
 }
 public static void apply(BytecodePatchContext ctx){
  if(!BETA.equals(ctx.getPackageMetadata().getVersionName())){RecallInjection.apply(ctx);return;}
  var chain=method(ctx,"lambda$hookSingleHandlerClass$0",4);
  int resume=anchor(chain,34,INVOKE_INTERFACE,CHAIN+"->proceed()");
  int check=anchor(chain,12,IF_EQZ,null);
  require(((OffsetInstruction)chain.getInstructions().get(check)).getCodeOffset()==22,"handler");
  chain.replaceInstruction(resume,call("RecallPolicy","resume",OBJ,new int[]{3},CHAIN));
  var destroy=method(ctx,"handleDestroyHandler",7);
  anchor(destroy,9,INVOKE_STATIC,U+"->getMessageId");
  guard(destroy,anchor(destroy,13,CONST_STRING,"handler"),call("RecallPolicy","nativeOperation","Z",new int[]{4,5,2},OBJ,CFG,STR),3,new BuilderInstruction11x(RETURN_OBJECT,1));
  var conv=method(ctx,"handleIncomingMessageConversion",9);
  guard(conv,anchor(conv,70,INVOKE_VIRTUAL,OBJ+"->toString"),call("RecallPolicy","nativeType","Z",new int[]{6,0,4},OBJ,STR,OBJ),5,new BuilderInstruction10x(RETURN_VOID));
  guard(conv,anchor(conv,37,INVOKE_INTERFACE,MAP+"->containsKey"),call("RecallPolicy","nativeMap","Z",new int[]{6,0,1},OBJ,STR,MAP),4,new BuilderInstruction10x(RETURN_VOID));
  var hook=method(ctx,"lambda$hookViewHolderBinding$0",4);
  anchor(hook,0,INVOKE_INTERFACE,CHAIN+"->proceed()");
  hook.addInstruction(0,new BuilderInstruction35c(INVOKE_INTERFACE,1,3,0,0,0,0,new ImmutableMethodReference(CHAIN,"getThisObject",Collections.emptyList(),OBJ)));
  hook.addInstruction(1,new BuilderInstruction11x(MOVE_RESULT_OBJECT,0));
  hook.addInstruction(2,call("RecallRows","before","V",new int[]{0},OBJ));
  var bind=method(ctx,"handleViewHolderBinding",9);
  anchor(bind,75,INVOKE_INTERFACE,CHAIN+"->getThisObject");
  int pos=anchor(bind,79,IGET_OBJECT,CFG+"->unsend");
  int row=anchor(bind,89,CHECK_CAST,VIEW);
  require(((OneRegisterInstruction)bind.getInstructions().get(row)).getRegisterA()==8&&((OneRegisterInstruction)bind.getInstructions().get(pos-1)).getRegisterA()==8,"holder registers");
  // v7 is dead after the child-id loop. v8 is overwritten by the root View.
  bind.addInstruction(row+1,call("RecallRows","bind","V",new int[]{7,8},OBJ,VIEW));
  bind.addInstruction(pos,new BuilderInstruction12x(MOVE_OBJECT,7,8));
  var indicator=method(ctx,"applyUnsendIndicator",6);
  anchor(indicator,31,INVOKE_VIRTUAL,TXT+"->post(");
  indicator.addInstruction(0,call("RecallRows","show","Z",new int[]{3,5},TXT,STR));
  var deferred=method(ctx,"lambda$applyUnsendIndicator$0",5);
  anchor(deferred,0,INVOKE_STATIC,U+"->isBoundTo(");
  int start=anchor(deferred,7,INVOKE_STATIC,U+"->events()");
  anchor(deferred,46,INVOKE_STATIC,K+"utils/TimestampBadges;->set(");
  // Recheck on the UI thread only after isBoundTo. Preserve both timestamp
  // actions in their own slots. Never replace a scheduled message's clock.
  deferred.addInstruction(start,call("RecallRows","show","Z",new int[]{2,3},TXT,STR));
  // The existing branch lands on the original events() rather than an insert.
  deferred.replaceInstruction(2,new BuilderInstruction21t(IF_NEZ,0,deferred.newLabelForIndex(start)));
  var cell=method(ctx,"setBadge",5);
  int gate=anchor(cell,21,IF_NEZ,null);
  anchor(cell,17,INVOKE_INTERFACE,MAP+"->containsKey");
  cell.addInstruction(gate,call("RecallRows","nativeBadge","Z",new int[]{2,3,4},"Z",FRAME,OBJ));
  cell.addInstruction(gate+1,new BuilderInstruction11x(MOVE_RESULT,2));
  cell.addInstruction(0,call("RecallRows","clearCell","V",new int[]{3},FRAME));
 }
}
