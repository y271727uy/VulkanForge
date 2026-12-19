package probe.types;

import java.util.List;
import java.util.function.IntUnaryOperator;

public class BinaryClient {
    public interface Defaults {
        default Integer echo(Integer n) { return n; }
    }
    public static class Parent implements Defaults {
        public Integer current;
    }
    public static class Api extends Parent {
        public int legacy;
        public static long oldStatic;
        public static Long newStatic;
        public int original(int n) { throw new AssertionError("legacy method"); }
        public Integer replacement(Integer n) { return current + n; }
        public Integer migrated;
    }
    public static class OldToken {}
    public static class NewToken {}
    public List<OldToken[]> tokens;
    public static OldToken create(boolean empty) {
        OldToken token = empty ? null : new OldToken();
        return token;
    }
    public static int exercise(Api api) {
        api.legacy = 7;
        Api.oldStatic = 11L;
        IntUnaryOperator reference = api::original;
        return reference.applyAsInt(3) + api.original(2) + api.legacy + (int) Api.oldStatic;
    }
    public static int unchangedName(Api api) {
        api.legacy = 6;
        return api.original(api.legacy);
    }
}
