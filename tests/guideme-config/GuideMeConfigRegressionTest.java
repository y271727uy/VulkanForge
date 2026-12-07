package test.guideme;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ConfigTracker;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.coremod.api.ASMAPI;
import net.vulkanmod.integration.guideme.GuideMeConfigBridge;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.CheckClassAdapter;
import org.openjdk.nashorn.api.scripting.*;
import javax.script.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.ZipFile;

/** Real production helper and JS; native/game APIs are not used. */
public final class GuideMeConfigRegressionTest implements Opcodes {
    private static final String TARGET="guideme/internal/GuideMEClient";
    private static final String VALUE="net/minecraftforge/common/ForgeConfigSpec$BooleanValue";
    private static final String BRIDGE="net/vulkanmod/integration/guideme/GuideMeConfigBridge";
    private static final String[] GETTERS={"isIgnoreTranslatedGuides","isHideMissingRecipeErrors","isAdaptiveScalingEnabled","isFullWidthLayout","isShowDebugGuiOverlays"};
    private static final boolean[] DEFAULTS={false,false,true,true,false};
    private static Path root;private static ClassFilter filter;private static int checks;
    public static void main(String[] args)throws Exception {
        root=Path.of(args[0]);filter=forgeFilter(Path.of(args[1]));
        helper();execution();boundaries();gates();
        System.out.println("PASS GuideME real helper/JS/JVM: "+checks+" assertions");
    }
    private static ForgeConfigSpec register(boolean loaded) {
        ConfigTracker.INSTANCE.fileMap().clear();
        var spec=new ForgeConfigSpec(loaded);
        ConfigTracker.INSTANCE.fileMap().put("guideme.toml",new ModConfig("guideme",ModConfig.Type.CLIENT,spec));
        return spec;
    }
    private static Map<String,Long> counters() {return GuideMeConfigBridge.diagnostics();}
    private static void helper() {
        var spec=register(false);var before=counters();
        for(boolean def:DEFAULTS) {
            var value=new ForgeConfigSpec.BooleanValue(spec,def);
            equal(def,GuideMeConfigBridge.read(value),"unloaded defaults");equal(0,value.gets,"early get forbidden");equal(1,value.defaults,"default invoked once");
            spec.setLoaded(true);equal(!def,GuideMeConfigBridge.read(value),"loaded user opposite default");
            value.current=def;equal(def,GuideMeConfigBridge.read(value),"user changes not cached");
            spec.setLoaded(false);equal(def,GuideMeConfigBridge.read(value),"unload rechecks default");
        }
        var after=counters();delta(before,after,"reads",20);delta(before,after,"defaultReads",10);delta(before,after,"loadedReads",10);
        expect(()->GuideMeConfigBridge.read(null),"null explicit error");
        var value=new ForgeConfigSpec.BooleanValue(spec,false);
        ConfigTracker.INSTANCE.fileMap().clear();expect(()->GuideMeConfigBridge.read(value),"missing registration");
        ConfigTracker.INSTANCE.fileMap().put("wrong-side",new ModConfig("guideme",ModConfig.Type.COMMON,spec));
        ConfigTracker.INSTANCE.fileMap().put("other-mod",new ModConfig("other",ModConfig.Type.CLIENT,spec));
        expect(()->GuideMeConfigBridge.read(value),"other type/mod excluded");
        register(false);ConfigTracker.INSTANCE.fileMap().put("duplicate",new ModConfig("guideme",ModConfig.Type.CLIENT,new ForgeConfigSpec(false)));
        expect(()->GuideMeConfigBridge.read(value),"duplicate registration rejected");
        ConfigTracker.INSTANCE.fileMap().clear();ConfigTracker.INSTANCE.fileMap().put("wrong-spec",new ModConfig("guideme",ModConfig.Type.CLIENT,new Object()));
        expect(()->GuideMeConfigBridge.read(value),"wrong spec type rejected");
        var same=register(true);var actual=new ForgeConfigSpec.BooleanValue(same,false);
        ConfigTracker.INSTANCE.fileMap().put("same-spec-alias",new ModConfig("guideme",ModConfig.Type.CLIENT,same));
        equal(true,GuideMeConfigBridge.read(actual),"same spec indexed twice is not ambiguous");
        var failure=new IllegalArgumentException("original configured getter failure");actual.getFailure=failure;
        var beforeFailure=counters();
        try {GuideMeConfigBridge.read(actual);throw new AssertionError("loaded original failure hidden");}
        catch(IllegalArgumentException original) {check(original==failure,"loaded original exception identity retained");}
        equal(beforeFailure,counters(),"failed reads do not masquerade as completed defaults/loaded reads");
    }
    private static void execution()throws Exception {
        var harness=new Harness();var node=fixture(TARGET);harness.transform(node);
        equal(5,rewrites(node),"five real getters rewritten");
        byte[] bytes=bytes(node);harness.transform(node);check(Arrays.equals(bytes,bytes(node)),"idempotent bytes");
        StringWriter errors=new StringWriter();CheckClassAdapter.verify(new ClassReader(bytes),GuideMeConfigRegressionTest.class.getClassLoader(),false,new PrintWriter(errors));
        check(errors.toString().isBlank(),"ASM verifies transformed class: "+errors);
        Class<?> type=new Loader().define(bytes);Object instance=type.getConstructor().newInstance();var spec=register(false);
        var values=new ArrayList<ForgeConfigSpec.BooleanValue>();
        for(int i=0;i<5;i++){var value=new ForgeConfigSpec.BooleanValue(spec,DEFAULTS[i]);values.add(value);type.getField("v"+i).set(instance,value);}
        for(int i=0;i<5;i++)equal(DEFAULTS[i],type.getMethod(GETTERS[i]).invoke(instance),"actual getter default "+i);
        equal(5,type.getField("receiverEvaluations").get(instance),"receiver evaluated once/getter");
        spec.setLoaded(true);
        for(int i=0;i<5;i++)equal(!DEFAULTS[i],type.getMethod(GETTERS[i]).invoke(instance),"actual getter loaded "+i);
        equal(10,type.getField("receiverEvaluations").get(instance),"receiver preserved loaded");
        for(var value:values){equal(1,value.gets,"actual get once");equal(1,value.defaults,"actual default once");}
    }
    private static void boundaries()throws Exception {
        var h=new Harness();var other=fixture("othermod/GuideMEClient");h.transform(other);equal(0,rewrites(other),"non GuideME class unchanged");
        other=fixture("com/lowdragmc/lowdraglib/client/shader/management/Shader");h.transform(other);equal(0,rewrites(other),"other admitted profile class does not gain GuideME virtual rule");
        var node=fixture(TARGET);
        MethodNode extra=new MethodNode(ACC_PUBLIC,"unrelated","()Z",null,null);
        extra.instructions.add(new MethodInsnNode(INVOKEVIRTUAL,VALUE,"get","()Ljava/lang/Object;",false));node.methods.add(extra);
        MethodNode badOwner=new MethodNode(ACC_PUBLIC,GETTERS[0],"(I)Z",null,null);
        badOwner.instructions.add(new MethodInsnNode(INVOKEVIRTUAL,VALUE,"get","()Ljava/lang/Object;",false));node.methods.add(badOwner);
        MethodNode cases=new MethodNode(ACC_PUBLIC,GETTERS[1],"()Z",null,null);
        List<MethodInsnNode> negative=List.of(new MethodInsnNode(INVOKEVIRTUAL,"net/minecraftforge/common/ForgeConfigSpec$ConfigValue","get","()Ljava/lang/Object;",false),new MethodInsnNode(INVOKEVIRTUAL,VALUE,"getDefault","()Ljava/lang/Object;",false),new MethodInsnNode(INVOKESTATIC,VALUE,"get","()Ljava/lang/Object;",false),new MethodInsnNode(INVOKEVIRTUAL,VALUE,"get","()Ljava/lang/Boolean;",false),new MethodInsnNode(INVOKEVIRTUAL,VALUE,"get","()Ljava/lang/Object;",true));
        for(var call:negative)cases.instructions.add(call);node.methods.add(cases);h.transform(node);
        equal(5,rewrites(node),"only exact getter/owner/name/descriptor/opcode/interface matches");
        for(var call:negative)check(!call.owner.equals(BRIDGE),"negative call unchanged");
        check(((MethodInsnNode)extra.instructions.getFirst()).owner.equals(VALUE),"unrelated method unchanged");
        check(((MethodInsnNode)badOwner.instructions.getFirst()).owner.equals(VALUE),"wrong getter descriptor unchanged");
        // Negative ASM trees intentionally are not executable classfiles.
    }
    private static void gates()throws Exception {
        for(String flag:List.of("resolved","client","vulkanBackend")) {
            var h=new Harness();System.setProperty("vulkanmod.glRedirect."+flag,"false");var node=fixture(TARGET);h.transform(node);equal(0,rewrites(node),"gate fails closed "+flag);
        }
        var h=new Harness();System.clearProperty("vulkanmod.glRedirect.resolved");var node=fixture(TARGET);h.transform(node);equal(0,rewrites(node),"absent state closed");
        h=new Harness();System.setProperty("vulkanmod.glRedirect.nativeBridge","true");node=fixture(TARGET);h.transform(node);equal(5,rewrites(node),"MUI native bridge does not exclude GuideME");
        h=new Harness(true);check(!h.registered(),"manual disabled switch");
    }
    private static ClassNode fixture(String name) {
        var node=new ClassNode();node.version=V17;node.access=ACC_PUBLIC;node.name=name;node.superName="java/lang/Object";
        node.fields.add(new FieldNode(ACC_PUBLIC,"receiverEvaluations","I",null,null));
        MethodNode ctor=new MethodNode(ACC_PUBLIC,"<init>","()V",null,null);ctor.instructions.add(new VarInsnNode(ALOAD,0));ctor.instructions.add(new MethodInsnNode(INVOKESPECIAL,"java/lang/Object","<init>","()V",false));ctor.instructions.add(new InsnNode(RETURN));node.methods.add(ctor);
        for(int i=0;i<5;i++) {
            node.fields.add(new FieldNode(ACC_PUBLIC,"v"+i,"L"+VALUE+";",null,null));
            MethodNode provider=new MethodNode(ACC_PUBLIC,"value"+i,"()L"+VALUE+";",null,null);
            provider.instructions.add(new VarInsnNode(ALOAD,0));provider.instructions.add(new InsnNode(DUP));provider.instructions.add(new FieldInsnNode(GETFIELD,name,"receiverEvaluations","I"));provider.instructions.add(new InsnNode(ICONST_1));provider.instructions.add(new InsnNode(IADD));provider.instructions.add(new FieldInsnNode(PUTFIELD,name,"receiverEvaluations","I"));provider.instructions.add(new VarInsnNode(ALOAD,0));provider.instructions.add(new FieldInsnNode(GETFIELD,name,"v"+i,"L"+VALUE+";"));provider.instructions.add(new InsnNode(ARETURN));node.methods.add(provider);
            MethodNode getter=new MethodNode(ACC_PUBLIC,GETTERS[i],"()Z",null,null);getter.instructions.add(new VarInsnNode(ALOAD,0));getter.instructions.add(new MethodInsnNode(INVOKEVIRTUAL,name,"value"+i,"()L"+VALUE+";",false));getter.instructions.add(new MethodInsnNode(INVOKEVIRTUAL,VALUE,"get","()Ljava/lang/Object;",false));getter.instructions.add(new TypeInsnNode(CHECKCAST,"java/lang/Boolean"));getter.instructions.add(new MethodInsnNode(INVOKEVIRTUAL,"java/lang/Boolean","booleanValue","()Z",false));getter.instructions.add(new InsnNode(IRETURN));node.methods.add(getter);
        }
        return node;
    }
    private static int rewrites(ClassNode node) {int n=0;for(var method:node.methods)for(var insn:method.instructions)if(insn instanceof MethodInsnNode call&&call.owner.equals(BRIDGE)){check(call.getOpcode()==INVOKESTATIC&&!call.itf&&call.name.equals("read")&&call.desc.equals("(L"+VALUE+";)Ljava/lang/Object;"),"bridge descriptor includes receiver");n++;}return n;}
    private static byte[] bytes(ClassNode node){ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);node.accept(w);return w.toByteArray();}
    private static final class Loader extends ClassLoader {Loader(){super(GuideMeConfigRegressionTest.class.getClassLoader());}Class<?> define(byte[] bytes){return defineClass(null,bytes,0,bytes.length);}}
    private static final class Harness {
        final ScriptEngine engine;final ScriptObjectMirror registration;
        Harness()throws Exception{this(false);}
        Harness(boolean disabled)throws Exception {
            ASMAPI.DATA.clear();ASMAPI.LOGS.clear();ASMAPI.EVENTS.clear();
            for(String flag:List.of("disabled","resolved","client","vulkanBackend","nativeBridge","diagnostics")){System.clearProperty("coremod.vulkanmod.glRedirect."+flag);System.setProperty("vulkanmod.glRedirect."+flag,(flag.equals("disabled")?disabled:!flag.equals("nativeBridge")&&!flag.equals("diagnostics"))?"true":"false");}
            engine=new NashornScriptEngineFactory().getScriptEngine(filter);
            for(String resource:List.of("vulkanmod_gl_redirect_profiles.json","vulkanmod_gl_redirect_mappings.json")) {engine.put("__json",Files.readString(root.resolve("GLRedirectService/src/main/resources/coremods/"+resource)));ASMAPI.DATA.put("coremods/"+resource,engine.eval("JSON.parse(__json)"));}
            engine.eval(Files.readString(root.resolve("GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect.js")));
            registration=(ScriptObjectMirror)((Invocable)engine).invokeFunction("initializeCoreMod");
        }
        boolean registered(){return !registration.isEmpty();}
        void transform(ClassNode node)throws Exception{check(registered(),"real profiles registered");check(((Invocable)engine).invokeFunction("redirectGlCalls",node)==node,"node identity preserved");}
    }
    private static ClassFilter forgeFilter(Path source)throws Exception {
        String text;try(var zip=new ZipFile(source.toFile());var in=zip.getInputStream(zip.getEntry("net/minecraftforge/coremod/CoreModEngine.java"))){text=new String(in.readAllBytes(),StandardCharsets.UTF_8);}
        Set<String> packages=allowed(text,"ALLOWED_PACKAGES"),classes=allowed(text,"ALLOWED_CLASSES");
        check(!classes.contains("java.lang.System"),"real Forge filter denies System");
        return name->classes.contains(name)||(name.lastIndexOf('.')!=-1&&packages.contains(name.substring(0,name.lastIndexOf('.'))));
    }
    private static Set<String> allowed(String source,String name){var m=Pattern.compile("static\\s+final\\s+Set<String>\\s+"+name+"\\s*=\\s*Set\\.of\\((.*?)\\);",Pattern.DOTALL).matcher(source);if(!m.find())throw new AssertionError("Unknown Forge ClassFilter source");Set<String> set=new HashSet<>();var s=Pattern.compile("\"([^\"]+)\"").matcher(m.group(1));while(s.find())set.add(s.group(1));return set;}
    private static void delta(Map<String,Long> before,Map<String,Long> after,String key,long expected){equal(expected,after.getOrDefault(key,0L)-before.getOrDefault(key,0L),"counter delta "+key);}
    private static void expect(Runnable call,String why){try{call.run();}catch(RuntimeException expected){checks++;return;}throw new AssertionError("Expected failure: "+why);}
    private static void equal(Object a,Object b,String why){check(Objects.equals(a,b),why+" expected="+a+" actual="+b);}
    private static void check(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
}
