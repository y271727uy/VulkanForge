package com.mojang.blaze3d.probe;

import net.vulkanmod.integration.mixinrepair.LiveTest;

public class RenderProbe extends LiveTest.Mid {
    public static class Other {}
    public static class Fresh {
        public int renamed() { return 7; }
        public int mapped() { return Math.max(2, 3); }
    }
    public int mapped() { return Math.max(2, 3); }
    public int autoHook(long right, String extra, int second, int first) { return -2; }
    public static int oldStaticShadow(int n) { return n; }
    public static int newStaticShadow(int n) { return n + 40; }
    public int originalCall(int x, long y) { return -1; }
    public Integer updatedCall(long y, Integer x, int extra, int copy) { return (int)y + x + extra + copy; }
    public int originalHook(int amount, long time, double removed) { return -1; }
    public int updatedHook(long time, String tag, Integer amount) { return -2; }
    public int beforeExplicit(int x, int y, long extra) { return -1; }
    public int afterExplicit(int y, int x) { return -2; }
    public int number() { return 7; }
    public static Object anonymous() { return new Object() { public int captured; }; }
    public int typeCheck(Object o) {
        if (LiveTest.isText(o)) return 1;
        return 2;
    }
    public int equivalentCheck(Object o) {
        if (LiveTest.isText(o)) return 1;
        return 2;
    }
    public int directReturn() {
        int value = LiveTest.measure(6);
        return value;
    }
    public int expr() { LiveTest.boundary(); return LiveTest.measure(2); }
    public void conditional() { LiveTest.boundary(); LiveTest.emit(2); }
    public int returning(boolean early) { return LiveTest.measure(4); }
    public int wrapOld(int n) { return n; }
    public int wrapNew(int n) { return n * 2; }
    public int assigned() {
        int value = LiveTest.measure(5);
        return value;
    }
    private LiveTest.Legacy payload;
    private LiveTest.Legacy echo(LiveTest.Legacy n) { return n; }
    private int legacyInherited = 11;
    private int legacyDefault() { return 12; }
    private int oldCount = 2;
    private int previousLevel = 5;
    private int currentLevel = 8;
    private int previousQuery() { return 13; }
    private int currentQuery() { return 17; }
    private Integer count = 10;
    private int oldAdd(int n) { return oldCount + n; }
    private Integer add(Integer n) { return count + n; }
    public void updateVsync(boolean value) { LiveTest.oldInterval(value ? 1 : 0); }
    private void vulkanmod$applySwapInterval(boolean value) { LiveTest.newVsync(value); }
    public int cross(LiveTest.Modern r, int n) { return LiveTest.legacy(r).apply(n); }
    public int many(int n, long l) { return LiveTest.pack(n, l); }
    public int operation(int n, long l) { return LiveTest.pack(n, l); }
    public int operationInstance(LiveTest.Receiver r, int n, long l) { return r.combine(n, l); }
    public long readBox(LiveTest.Box b) { return b.value; }
    public void writeBox(LiveTest.Box b, long n) { b.value = n; }
    public long readGlobal() { return LiveTest.Box.global; }
    public static void writeGlobal(long n) { LiveTest.Box.global = n; }
    public LiveTest.Box makeBox(long n) { return new LiveTest.Box(n); }
    public int branchCall(int n) { return LiveTest.checked(n); }
    public int changedReceiver(LiveTest.Api a, LiveTest.Api b, int n, long l) { return a.combine(n, l); }
    public int virtualUpgrade(LiveTest.Receiver r, int n, long l) { return r.combine(n, l); }
    public int interfaceUpgrade(LiveTest.Api r, int n, long l) { return r.combine(n, l); }
    public int redirected(LiveTest.Receiver r) { return r.invoke(2L); }
    public void redirectedVoid() { LiveTest.recordValue(3); }
    public int ambiguousArg(int n) { return LiveTest.combine(n, 1L); }
    public int singleArg(int n) { return LiveTest.combine(n, 1L); }
    public int upgraded(int n, long l) { return LiveTest.combine(n, l); }
    public int wrappedResult() {
        int n = LiveTest.original();
        return n;
    }
    public void rejectA() {
        Object original = LiveTest.originalObject();
        LiveTest.anchor();
        LiveTest.observe(original);
    }

    public void rejectB() {
        Object original = LiveTest.originalObject();
        LiveTest.anchor();
        LiveTest.observe(original);
    }

    public void scopeA() {
        LiveTest.step(0);
        LiveTest.sliceStart();
        LiveTest.nextAnchor();
        LiveTest.step(2);
        LiveTest.sliceEnd();
        LiveTest.step(3);
    }

    public void scopeB() {
        LiveTest.step(0);
        LiveTest.sliceStart();
        LiveTest.nextAnchor();
        LiveTest.step(2);
        LiveTest.sliceEnd();
        LiveTest.step(3);
    }

    public int firstPass(boolean cancel) {
        LiveTest.anchor();
        Object original = LiveTest.originalObject();
        LiveTest.sliceStart();
        LiveTest.anchor();
        LiveTest.sliceEnd();
        LiveTest.observe(original);
        LiveTest.anchor();
        return 1;
    }

    public int secondPass(boolean cancel) {
        LiveTest.anchor();
        Object original = LiveTest.originalObject();
        LiveTest.sliceStart();
        LiveTest.anchor();
        LiveTest.sliceEnd();
        LiveTest.observe(original);
        LiveTest.anchor();
        return 2;
    }

    public void generic(boolean cancel) {
        LiveTest.anchor();
        java.util.List<Integer> original = LiveTest.originalList();
        String[] words = LiveTest.originalStrings();
        LiveTest.sliceStart();
        LiveTest.anchor();
        LiveTest.sliceEnd();
        LiveTest.genericResult(original, words, null, null);
    }

    public void exits(boolean early) {
        Object original = LiveTest.originalObject();
        if (early) return;
        LiveTest.observe(original);
    }

    public void repeated() {
        Object original = LiveTest.originalObject();
        LiveTest.anchor();
        LiveTest.anchor();
        LiveTest.observe(original);
    }

    public void conflict(boolean first) {
        if (first) {
            Object original = LiveTest.originalObject();
            LiveTest.anchor();
            LiveTest.observe(original);
        } else {
            Object original = LiveTest.originalObject();
            LiveTest.nextAnchor();
            LiveTest.observe(original);
        }
    }

    public void mixed() {
        Object original = LiveTest.originalObject();
        int number = LiveTest.original();
        LiveTest.anchor();
        LiveTest.nextAnchor();
        LiveTest.result(original, number, null, 0);
    }

    public void array() {
        Object[] values = LiveTest.originalArray();
        LiveTest.observe(values);
    }

    public void wide(long arg) {
        Object original = LiveTest.originalObject();
        long number = LiveTest.number();
        LiveTest.anchor();
        LiveTest.observe(original);
    }

    public void branch(boolean use) {
        Object original = LiveTest.originalObject();
        if (use) LiveTest.observe(original);
    }

    public void capture() {
        Object original = LiveTest.originalObject();
        LiveTest.anchor();
        LiveTest.observe(original);
    }

    public void sugar() {
        Object original = LiveTest.originalObject();
        LiveTest.anchor();
        LiveTest.observe(original);
    }

    public void object() {
        Object original = LiveTest.originalObject();
        LiveTest.anchor();
        LiveTest.observe(original);
    }

    public int dense(int key) {
        float level = switch (key) {
            case 1 -> LiveTest.rainLevel();
            case 2 -> LiveTest.otherLevel();
            case 3 -> 6.0F;
            default -> 7.0F;
        };
        return (int) level * 10 + 0;
    }

    public int sparse(int key) {
        float level = switch (key) {
            case 1 -> LiveTest.rainLevel();
            case 200 -> LiveTest.otherLevel();
            case 300 -> 6.0F;
            default -> 7.0F;
        };
        return (int) level * 10 + 0;
    }

    public int guarded(int key) {
        float level = LiveTest.rainLevel();
        try {
            if (key < 0) throw new IllegalArgumentException();
            return (int) level * 10 + 0;
        } catch (IllegalArgumentException ex) {
            return (int) level * 100 + 0;
        } finally {
            LiveTest.finished();
        }
    }

    public int reuse(int key) {
        int total = 0;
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

    public int rain(boolean stop, boolean fancy) {
        if (stop) return 0;
        float intensity = LiveTest.rainLevel() / (fancy ? 1.0F : 2.0F);
        int result = 0;
        if (intensity > 0.0F)
            for (int i = 0; i < 2; i++) result += (int) (intensity * intensity);
        return result;
    }

    public void load() {
        int original = LiveTest.original();
        LiveTest.draw(original);
    }

    public void loadAlt() {
        int original = LiveTest.original();
        LiveTest.draw(original);
    }

    public void store() {
        int original = LiveTest.original();
        LiveTest.draw(original);
    }

    public void modify() {
        LiveTest.begin();
        LiveTest.draw(2);
    }

    public void modifyAlt() {
        LiveTest.begin();
        LiveTest.draw(2);
    }

    public void wrap() {
        LiveTest.begin();
        LiveTest.draw(2);
    }

    public void wrapAlt() {
        LiveTest.begin();
        LiveTest.draw(2);
    }

    public void draw(boolean show) {
        LiveTest.begin();
        LiveTest.draw(2);
    }

    public void finish(boolean show) {
        LiveTest.end();
    }

    public void inherited(LiveTest.Child child) {
        ((LiveTest.Base) child).signal();
    }
}
