package net.vulkanmod.integration.mixinrepair.analysis;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;

import java.util.List;

/** Local variables live at one unique pre-injection anchor. Slots count wide values twice. */
public record CaptureLayout(String descriptor, boolean isStatic, Point before, Point after) {
    public record Local(int slot, Type type, int block, List<AbstractInsnNode> expression) {
        boolean sameSource(Local other) {
            if (!type.equals(other.type) || block != other.block || expression.size() != other.expression.size())
                return false;
            for (int i = 0; i < expression.size(); i++) {
                if (!InsnComparator.instructionsEqual(expression.get(i), other.expression.get(i)) ||
                        !LocalFlowGraph.sameTargets(expression, other.expression, i)) return false;
            }
            return true;
        }
    }

    public record Point(int block, int args, List<Local> locals) {
        public List<Local> captured() {
            return locals.stream().filter(l -> l.slot >= args).toList();
        }

        public List<Local> matching(Type type) {
            return locals.stream().filter(l -> l.type.equals(type)).toList();
        }

        boolean agrees(Point other) {
            if (block != other.block || args != other.args || locals.size() != other.locals.size()) return false;
            for (int i = 0; i < locals.size(); i++)
                if (!locals.get(i).sameSource(other.locals.get(i))) return false;
            return true;
        }
    }

    public static CaptureLayout compare(ClassNode clean, ClassNode dirty, String selector, String call) {
        var sites = compareAll(clean, dirty, selector, call, -1);
        return sites != null && sites.size() == 1 ? sites.get(0) : null;
    }

    public record Bounds(int first, int last) {}
    @FunctionalInterface
    public interface Slice {
        Slice FULL = method -> new Bounds(0, method.instructions.size() - 1);
        Bounds resolve(org.objectweb.asm.tree.MethodNode method);
    }

    public static List<CaptureLayout> compareAll(ClassNode clean, ClassNode dirty, String selector,
                                                  String call, int ordinal) {
        return compareAll(clean, dirty, selector, call, ordinal, Slice.FULL);
    }

    public static List<CaptureLayout> compareAll(ClassNode clean, ClassNode dirty, String selector,
                                                  String call, int ordinal, Slice slice) {
        return LocalFlow.captures(clean, dirty, selector, call, ordinal, slice);
    }

    public Local map(Local source) {
        if (source.slot < before.args || source.expression.isEmpty() ||
                before.locals.stream().filter(source::sameSource).count() != 1) return null;
        var candidates = after.locals.stream().filter(source::sameSource).toList();
        return candidates.size() == 1 ? candidates.get(0) : null;
    }
}
