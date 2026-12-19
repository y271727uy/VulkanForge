package probe.mixins;

import com.mojang.blaze3d.probe.RenderProbe;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import net.vulkanmod.integration.mixincompat.LiveTest;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;

@Mixin(RenderProbe.class)
class Callbacks {
    private static final String TEST = "Lnet/vulkanmod/integration/mixincompat/LiveTest;";

    @Inject(method = {"rejectA", "rejectB"}, require = 2,
            at = @At(value = "INVOKE", target = TEST + "anchor()V"))
    private void differentSlots(CallbackInfo ci, @Local(index = 1) Object value) {
        LiveTest.rejected(value);
    }

    @Inject(method = {"scopeA", "scopeB"}, require = 2, cancellable = true,
            slice = @Slice(from = @At(value = "INVOKE", target = TEST + "sliceStart()V"),
                           to = @At(value = "INVOKE", target = TEST + "sliceEnd()V")),
            at = @At(value = "INVOKE", target = TEST + "step(I)V", ordinal = 0))
    private void stopInSlice(CallbackInfo ci) { ci.cancel(); }


    @Inject(method = {"firstPass(Z)I", "secondPass"}, require = 2, cancellable = true,
            locals = LocalCapture.CAPTURE_FAILHARD, slice = @Slice(id = "body",
            from = @At(value = "INVOKE", target = TEST + "sliceStart()V"),
            to = @At(value = "INVOKE", target = TEST + "sliceEnd()V")),
            at = @At(value = "INVOKE", target = TEST + "anchor()V", slice = "body", ordinal = 0))
    private void passProbe(boolean cancel, CallbackInfoReturnable<Integer> ci, Object value) {
        LiveTest.checkPass(value);
        if (cancel) ci.setReturnValue(87);
    }

    @Inject(method = "generic", cancellable = true, slice = @Slice(
            from = @At(value = "INVOKE", target = TEST + "sliceStart()V")),
            at = @At(value = "INVOKE", target = TEST + "anchor()V"))
    private void genericProbe(boolean cancel, CallbackInfo ci,
                              @Local(ordinal = 0) LocalRef<java.util.List<Integer>> numbers,
                              @Local(ordinal = 0) LocalRef<String[]> words) {
        LiveTest.checkPass(numbers.get().get(0) == 2 ? LiveTest.originalObject() : LiveTest.extraObject());
        numbers.set(java.util.List.of(9));
        words.set(new String[]{"edited"});
        if (cancel) ci.cancel();
    }

    @Inject(method = "exits", at = @At("RETURN"), require = 2, locals = LocalCapture.CAPTURE_FAILHARD)
    private void onExit(boolean early, CallbackInfo ci, Object value) { LiveTest.captured(value); }

    @Inject(method = "repeated", require = 2, at = @At(value = "INVOKE",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest;anchor()V"))
    private void repeatedProbe(CallbackInfo ci, @Local(index = 1) Object value) { LiveTest.captured(value); }

    @Inject(method = "repeated", require = 1, locals = LocalCapture.CAPTURE_FAILHARD,
            at = @At(value = "INVOKE", ordinal = 1,
                    target = "Lnet/vulkanmod/integration/mixincompat/LiveTest;anchor()V"))
    private void selectedProbe(CallbackInfo ci, Object value) { LiveTest.captured(value); }

    @Inject(method = "conflict", require = 2, at = {
            @At(value = "INVOKE", target = "Lnet/vulkanmod/integration/mixincompat/LiveTest;anchor()V"),
            @At(value = "INVOKE", target = "Lnet/vulkanmod/integration/mixincompat/LiveTest;nextAnchor()V")})
    private void conflictProbe(boolean first, CallbackInfo ci, @Local(index = 2) Object value) {
        LiveTest.captured(value);
    }

    @Inject(method = "mixed", locals = LocalCapture.CAPTURE_FAILHARD, require = 2, at = {
            @At(value = "INVOKE", target = "Lnet/vulkanmod/integration/mixincompat/LiveTest;anchor()V"),
            @At(value = "INVOKE", target = "Lnet/vulkanmod/integration/mixincompat/LiveTest;nextAnchor()V")})
    private void mixedProbe(CallbackInfo ci, Object captured, @Local(ordinal = 0) LocalRef<Object> value,
                            @Local(index = 2) LocalIntRef number, @Local(index = 2) int readOnly,
                            @Share("calls") LocalIntRef calls) {
        if (number.get() != readOnly) throw new AssertionError("read-only local");
        LiveTest.checkShared(calls.get());
        calls.set(calls.get() + 1);
        LiveTest.recordMixed(captured, value.get(), number.get());
        value.set(LiveTest.changed());
        number.set(number.get() + 10);
    }

    @ModifyVariable(method = "array", at = @At("LOAD"), ordinal = 0)
    private Object[] arrayProbe(Object[] values) { LiveTest.captured(values[0]); return values; }

    @Inject(method = "wide", locals = LocalCapture.CAPTURE_FAILHARD, at = @At("RETURN"))
    private void wideProbe(long arg, CallbackInfo ci, Object value, long number) {
        LiveTest.captured(value);
        LiveTest.checkWide(arg, number);
    }

    @Inject(method = "wide", at = @At(value = "INVOKE",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest;anchor()V"))
    private void localPair(CallbackInfo ci, @Local(index = 3) Object value, @Local(index = 4) long number) {
        LiveTest.captured(value);
        LiveTest.checkWide(9, number);
    }

    @ModifyVariable(method = "branch", at = @At("LOAD"), index = 2)
    private Object branchProbe(Object value) { LiveTest.captured(value); return value; }

    @Inject(method = "capture", locals = LocalCapture.CAPTURE_FAILHARD,
            at = @At(value = "INVOKE", target = "Lnet/vulkanmod/integration/mixincompat/LiveTest;anchor()V"))
    private void captureProbe(CallbackInfo ci, Object value) { LiveTest.captured(value); }

    @Inject(method = "sugar", at = @At(value = "INVOKE",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest;anchor()V"))
    private void sugarProbe(CallbackInfo ci, @Local(ordinal = 0) Object value) { LiveTest.captured(value); }

    @ModifyVariable(method = "object", at = @At("STORE"), ordinal = 0)
    private Object objectProbe(Object value) { LiveTest.captured(value); return value; }

    @ModifyVariable(method = "dense", at = @At("STORE"), ordinal = 0)
    private float adjustDense(float value) { return value * 2.0F; }

    @ModifyVariable(method = "sparse", at = @At("LOAD"), index = 2)
    private float adjustSparse(float value) { return value * 2.0F; }

    @ModifyVariable(method = "guarded", at = @At("LOAD"), ordinal = 0)
    private float adjustGuarded(float value) { return value * 2.0F; }

    @ModifyVariable(method = "reuse", at = @At("STORE"), ordinal = 0)
    private float adjustReuse(float value) { return value * 2.0F; }

    @ModifyVariable(method = "rain", at = @At("STORE"), ordinal = 0)
    private float changeDensity(float value) { return value * 2.0F; }

    @ModifyArg(method = "ambiguousArg", at = @At(value = "INVOKE", target = TEST + "combine(IJ)I"), index = 0, require = 0)
    private int ambiguousArgProbe(int n) { throw new AssertionError("ambiguous parameter selected"); }

    @ModifyArg(method = "singleArg", at = @At(value = "INVOKE", target = TEST + "combine(IJ)I", ordinal = 0), index = 0, require = 0)
    private int singleArgProbe(int n) { return n * 2; }

    @ModifyArg(method = "changedReceiver", at = @At(value = "INVOKE",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest$Api;combine(IJ)I"), index = 0, require = 0)
    private int wrongReceiver(int n) { throw new AssertionError("receiver changed"); }

    @ModifyArg(method = "virtualUpgrade", at = @At(value = "INVOKE",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest$Receiver;combine(IJ)I"), index = 0, require = 0)
    private int modifyVirtual(int n, long l) { return n + (int) l; }

    @ModifyArg(method = "interfaceUpgrade", at = @At(value = "INVOKE",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest$Api;combine(IJ)I"), index = 0, require = 0)
    private int modifyInterface(int n) { return n + 9; }

    @org.spongepowered.asm.mixin.injection.Redirect(method = "redirected", at = @At(value = "INVOKE",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest$Receiver;invoke(J)I"))
    private int redirectVirtual(LiveTest.Receiver r, long n) {
        long value = LiveTest.increment(n);
        return r.invoke(value) + 5;
    }

    @org.spongepowered.asm.mixin.injection.Redirect(method = "redirectedVoid", at = @At(value = "INVOKE",
            target = TEST + "recordValue(I)V"))
    private void redirectStatic(int n) { LiveTest.recordValue(n * 2); }

    @org.spongepowered.asm.mixin.injection.ModifyArgs(method = "many", require = 0,
            at = @At(value = "INVOKE", target = TEST + "pack(IJ)I"))
    private void modifyMany(org.spongepowered.asm.mixin.injection.invoke.arg.Args args) {
        if (args.size() != 2) throw new AssertionError("Args size");
        int n = args.get(0);
        long l = args.get(1);
        args.setAll(n + 1, l + 2);
        args.set(args.size() - 1, args.<Long>get(1) + 1);
    }

    @WrapOperation(method = "operation", require = 0, at = @At(value = "INVOKE", target = TEST + "pack(IJ)I"))
    private int changeOperation(int n, long l, Operation<Integer> op) {
        return op.call(n + 1, l) + op.call(n, l + 1);
    }

    @WrapOperation(method = "operationInstance", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest$Receiver;combine(IJ)I"))
    private int changeOperationInstance(LiveTest.Receiver r, int n, long l, Operation<Integer> op) {
        return op.call(r, n + (int) l, l);
    }

    @org.spongepowered.asm.mixin.injection.Redirect(method = "readBox", at = @At(value = "FIELD",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest$Box;value:J", opcode = org.objectweb.asm.Opcodes.GETFIELD))
    private long redirectreadBox(LiveTest.Box b) { return b.value + 1; }

    @org.spongepowered.asm.mixin.injection.Redirect(method = "writeBox", at = @At(value = "FIELD",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest$Box;value:J", opcode = org.objectweb.asm.Opcodes.PUTFIELD))
    private void redirectwriteBox(LiveTest.Box b, long n) { b.value = n + 2; }

    @org.spongepowered.asm.mixin.injection.Redirect(method = "readGlobal", at = @At(value = "FIELD",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest$Box;global:J", opcode = org.objectweb.asm.Opcodes.GETSTATIC))
    private long redirectreadGlobal() { return LiveTest.Box.global + 3; }

    @org.spongepowered.asm.mixin.injection.Redirect(method = "writeGlobal", at = @At(value = "FIELD",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest$Box;global:J", opcode = org.objectweb.asm.Opcodes.PUTSTATIC))
    private static void redirectwriteGlobal(long n) { LiveTest.Box.global = n + 4; }

    @org.spongepowered.asm.mixin.injection.Redirect(method = "makeBox", at = @At(value = "NEW", target = "(J)Lnet/vulkanmod/integration/mixincompat/LiveTest$Box;"))
    private LiveTest.Box redirectBox(long n) {
        if (n < 0) return null;
        return new LiveTest.Box(n + 5);
    }

    @org.spongepowered.asm.mixin.injection.Redirect(method = "branchCall", at = @At(value = "INVOKE", target = TEST + "checked(I)I"))
    private int redirectBranch(int n) {
        int local = n + 1;
        try {
            switch (n) {
                case 0: return 42;
                case 1: return LiveTest.checked(local);
                case 2: return LiveTest.checked(local + 1);
                default: return LiveTest.checked(n);
            }
        } catch (IllegalArgumentException ignored) {
            return -100;
        } finally {
            LiveTest.branchFinished();
        }
    }

    @WrapOperation(method = "redirected", at = @At(value = "INVOKE",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest$Receiver;invoke(J)I"))
    private int chained(LiveTest.Receiver r, long n, Operation<Integer> original) {
        return original.call(r, n) * 2;
    }

    @ModifyVariable(method = "wrappedResult", at = @At("RETURN"), index = 1)
    private int modifyResult(int n) { return n + 7; }

    @ModifyArg(method = "upgraded", at = @At(value = "INVOKE", target = TEST + "combine(IJ)I"), index = 0, require = 0)
    private int modifyAll(int n, long l) { return n + (int) l; }

    @ModifyVariable(method = {"load", "loadAlt"}, at = @At("LOAD"), index = 1)
    private int onLoad(int value) { return value + 2; }

    @ModifyVariable(method = "store", at = @At("STORE"), ordinal = 0)
    private int onStore(int value) { return value + 4; }

    @ModifyArg(method = {"modify", "modifyAlt"}, at = @At(value = "INVOKE",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest;draw(I)V", ordinal = 0))
    private int modifyValue(int value) { return value + 2; }

    @WrapOperation(method = {"wrap", "wrapAlt"}, at = @At(value = "INVOKE",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest;draw(I)V", ordinal = 0))
    private void wrapValue(int value, Operation<Void> original) { original.call(value + 4); }

    @Inject(method = "draw", at = @At(value = "INVOKE",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest;draw(I)V", ordinal = 0))
    private void mark(boolean show, CallbackInfo ci) { LiveTest.mark(); }

    @Inject(method = "finish", at = @At(value = "RETURN", ordinal = 0))
    private void leave(boolean show, CallbackInfo ci) { LiveTest.mark(); }

    @Inject(method = "inherited", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/vulkanmod/integration/mixincompat/LiveTest$Base;signal()V"))
    private void signal(LiveTest.Child child, CallbackInfo ci) { LiveTest.mark(); }
}

@Mixin(value = RenderProbe.class, priority = 500)
class NewRenderer {
    @Overwrite public void rejectA() {
        Object added = LiveTest.extraObject();
        Object original = LiveTest.originalObject();
        LiveTest.anchor();
        LiveTest.observe(original);
    }

    @Overwrite public void rejectB() {
        Object added = LiveTest.extraObject();
        Object padding = new Object();
        Object original = LiveTest.originalObject();
        LiveTest.anchor();
        LiveTest.observe(original);
    }

    @Overwrite public int changedReceiver(LiveTest.Api a, LiveTest.Api b, int n, long l) { return b.combine(l, 3.0, n); }
    @Overwrite public int virtualUpgrade(LiveTest.Receiver r, int n, long l) { return r.combine(l, 3.0, n); }
    @Overwrite public int interfaceUpgrade(LiveTest.Api r, int n, long l) { return r.combine(l, 3.0, n); }
    @Overwrite public int ambiguousArg(int n) { return LiveTest.combine(n, n); }
    @Overwrite public int singleArg(int n) { return LiveTest.combine(2, n); }
    @Overwrite public int upgraded(int n, long l) { return LiveTest.combine(l, 3.0, n); }
    @Overwrite public int many(int n, long l) { return LiveTest.pack(l, 3.0, n); }
    @Overwrite public int operation(int n, long l) { return LiveTest.pack(l, 3.0, n); }
    @Overwrite public int operationInstance(LiveTest.Receiver r, int n, long l) { return r.combine(l, 3.0, n); }
    @Overwrite public int wrappedResult() {
        int n = LiveTest.original();
        return LiveTest.timesTen(n);
    }

    @Overwrite public void scopeA() {
        LiveTest.step(0);
        LiveTest.sliceStart();
        LiveTest.step(1);
        LiveTest.nextAnchor();
        LiveTest.step(2);
        LiveTest.sliceEnd();
        LiveTest.step(3);
    }

    @Overwrite public void scopeB() {
        LiveTest.step(0);
        LiveTest.sliceStart();
        LiveTest.step(1);
        LiveTest.nextAnchor();
        LiveTest.step(2);
        LiveTest.sliceEnd();
        LiveTest.step(3);
    }

    @Overwrite public int firstPass(boolean cancel) {
        LiveTest.anchor();
        Object extra = LiveTest.extraObject();
        Object original = LiveTest.originalObject();
        LiveTest.sliceStart();
        LiveTest.anchor();
        LiveTest.sliceEnd();
        LiveTest.observe(original);
        LiveTest.anchor();
        return 1;
    }

    @Overwrite public int secondPass(boolean cancel) {
        LiveTest.anchor();
        Object extra = LiveTest.extraObject();
        Object original = LiveTest.originalObject();
        LiveTest.sliceStart();
        LiveTest.anchor();
        LiveTest.sliceEnd();
        LiveTest.observe(original);
        LiveTest.anchor();
        return 2;
    }

    @Overwrite public void generic(boolean cancel) {
        LiveTest.anchor();
        java.util.List<Integer> extra = LiveTest.extraList();
        String[] padding = LiveTest.extraStrings();
        java.util.List<Integer> original = LiveTest.originalList();
        String[] words = LiveTest.originalStrings();
        LiveTest.sliceStart();
        LiveTest.anchor();
        LiveTest.sliceEnd();
        LiveTest.genericResult(original, words, extra, padding);
    }

    @Overwrite public void exits(boolean early) {
        Object extra = LiveTest.extraObject();
        Object original = LiveTest.originalObject();
        if (early) return;
        LiveTest.observe(original);
    }

    @Overwrite public void repeated() {
        Object extra = LiveTest.extraObject();
        Object original = LiveTest.originalObject();
        LiveTest.anchor();
        LiveTest.anchor();
        LiveTest.observe(original);
    }

    @Overwrite public void conflict(boolean first) {
        if (first) {
            Object extra = LiveTest.extraObject();
            Object original = LiveTest.originalObject();
            LiveTest.anchor();
            LiveTest.observe(original);
        } else {
            Object original = LiveTest.originalObject();
            LiveTest.nextAnchor();
            LiveTest.observe(original);
        }
    }

    @Overwrite public void mixed() {
        Object extra = LiveTest.extraObject();
        int padding = LiveTest.extra();
        Object original = LiveTest.originalObject();
        int number = LiveTest.original();
        LiveTest.anchor();
        LiveTest.nextAnchor();
        LiveTest.result(original, number, extra, padding);
    }

    @Overwrite public void array() {
        Object other = LiveTest.extraObject();
        Object[] extra = LiveTest.extraArray();
        Object[] values = LiveTest.originalArray();
        LiveTest.observe(values);
        LiveTest.observe(other);
        LiveTest.observe(extra);
    }

    @Overwrite public void wide(long arg) {
        Object extra = LiveTest.extraObject();
        long padding = LiveTest.padding();
        Object original = LiveTest.originalObject();
        long number = LiveTest.number();
        LiveTest.anchor();
        LiveTest.observe(original);
    }

    @Overwrite public void branch(boolean use) {
        Object extra = LiveTest.extraObject();
        Object original = LiveTest.originalObject();
        if (use) LiveTest.observe(original);
        LiveTest.observe(extra);
    }

    @Overwrite public void capture() {
        Object extra = LiveTest.extraObject();
        Object original = LiveTest.originalObject();
        LiveTest.anchor();
        LiveTest.observe(original);
        LiveTest.observe(extra);
    }

    @Overwrite public void sugar() {
        Object extra = LiveTest.extraObject();
        Object original = LiveTest.originalObject();
        LiveTest.anchor();
        LiveTest.observe(original);
        LiveTest.observe(extra);
    }

    @Overwrite public void object() {
        Object extra = LiveTest.extraObject();
        Object original = LiveTest.originalObject();
        LiveTest.anchor();
        LiveTest.observe(original);
        LiveTest.observe(extra);
    }

    @Overwrite public int dense(int key) {
        float extra = 3.0F;
        float level = switch (key) {
            case 1 -> LiveTest.rainLevel();
            case 2 -> LiveTest.otherLevel();
            case 3 -> 6.0F;
            default -> 7.0F;
        };
        return (int) level * 10 + (int) extra;
    }

    @Overwrite public int sparse(int key) {
        float extra = 3.0F;
        float level = switch (key) {
            case 1 -> LiveTest.rainLevel();
            case 200 -> LiveTest.otherLevel();
            case 300 -> 6.0F;
            default -> 7.0F;
        };
        return (int) level * 10 + (int) extra;
    }

    @Overwrite public int guarded(int key) {
        float extra = 3.0F;
        float level = LiveTest.rainLevel();
        try {
            if (key < 0) throw new IllegalArgumentException();
            return (int) level * 10 + (int) extra;
        } catch (IllegalArgumentException ex) {
            return (int) level * 100 + (int) extra;
        } finally {
            LiveTest.finished();
        }
    }

    @Overwrite public int reuse(int key) {
        float extra = 3.0F;
        int total = (int) extra;
        {
            float first = LiveTest.rainLevel();
            total += (int) first * 10;
        }
        {
            float second = LiveTest.otherLevel();
            total += (int) second;
        }
        return total;
    }

    @Overwrite public int rain(boolean stop, boolean fancy) {
        float extra = 3.0F;
        if (stop) return 0;
        float intensity = LiveTest.rainLevel() / (fancy ? 1.0F : 2.0F);
        int result = (int) extra;
        if (intensity > 0.0F)
            for (int i = 0; i < 2; i++) result += (int) (intensity * intensity);
        return result;
    }

    @Overwrite public void load() {
        int extra = LiveTest.extra();
        int original = LiveTest.original();
        LiveTest.draw(extra);
        LiveTest.draw(original);
    }

    @Overwrite public void loadAlt() {
        int extra = LiveTest.extra();
        int original = LiveTest.original();
        LiveTest.draw(extra);
        LiveTest.draw(original);
    }

    @Overwrite public void store() {
        int extra = LiveTest.extra();
        int original = LiveTest.original();
        LiveTest.draw(extra);
        LiveTest.draw(original);
    }

    @Overwrite public void modify() {
        LiveTest.draw(1);
        LiveTest.begin();
        LiveTest.draw(2);
    }

    @Overwrite public void modifyAlt() {
        LiveTest.draw(1);
        LiveTest.begin();
        LiveTest.draw(2);
    }

    @Overwrite public void wrap() {
        LiveTest.draw(1);
        LiveTest.begin();
        LiveTest.draw(2);
    }

    @Overwrite public void wrapAlt() {
        LiveTest.draw(1);
        LiveTest.begin();
        LiveTest.draw(2);
    }

    @Overwrite public void draw(boolean show) {
        LiveTest.draw(1);
        LiveTest.begin();
        LiveTest.draw(2);
    }

    @Overwrite public void finish(boolean show) {
        if (!show) {
            LiveTest.skip();
            return;
        }
        LiveTest.end();
    }

    @Overwrite public void inherited(LiveTest.Child child) {
        child.signal();
    }
}
