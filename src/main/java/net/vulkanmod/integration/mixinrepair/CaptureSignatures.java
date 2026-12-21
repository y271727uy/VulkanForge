package net.vulkanmod.integration.mixinrepair;

import org.objectweb.asm.Type;
import org.objectweb.asm.signature.SignatureReader;
import org.objectweb.asm.signature.SignatureVisitor;
import org.objectweb.asm.signature.SignatureWriter;

import java.util.*;

import static org.objectweb.asm.Opcodes.ASM9;

/** Resolve LocalRef's actual JVM type without defining any game classes. */
final class CaptureSignatures extends SignatureVisitor {
    private static final String REF = "Lcom/llamalad7/mixinextras/sugar/ref/LocalRef";
    private final Map<String, String> bounds = new HashMap<>();
    private final List<SignatureWriter> parameters = new ArrayList<>();
    private String formal;

    private CaptureSignatures() { super(ASM9); }

    @Override public void visitFormalTypeParameter(String name) { formal = name; }
    @Override public SignatureVisitor visitClassBound() { return bound(); }
    @Override public SignatureVisitor visitInterfaceBound() { return bound(); }
    private SignatureVisitor bound() {
        String name = formal;
        return new Erasure() {
            @Override void resolved(String desc) { bounds.putIfAbsent(name, desc); }
        };
    }

    @Override public SignatureVisitor visitParameterType() {
        var writer = new SignatureWriter();
        parameters.add(writer);
        return writer;
    }

    private abstract class Erasure extends SignatureVisitor {
        private final SignatureVisitor ignore = new SignatureVisitor(ASM9) {};
        private String internal;
        private int dimensions;
        Erasure() { super(ASM9); }
        abstract void resolved(String desc);
        @Override public SignatureVisitor visitArrayType() { dimensions++; return this; }
        @Override public void visitBaseType(char type) { resolved("[".repeat(dimensions) + type); }
        @Override public void visitClassType(String name) { internal = name; }
        @Override public void visitInnerClassType(String name) { internal += "$" + name; }
        @Override public SignatureVisitor visitTypeArgument(char wildcard) { return ignore; }
        @Override public void visitTypeVariable(String name) {
            String desc = bounds.get(name);
            if (desc != null && !desc.equals("Ljava/lang/Object;")) resolved("[".repeat(dimensions) + desc);
        }
        @Override public void visitEnd() { resolved("[".repeat(dimensions) + "L" + internal + ";"); }
    }

    private String reference(String signature) {
        if (!signature.startsWith(REF + "<")) return null;
        String[] result = {null};
        new SignatureReader(signature).acceptType(new SignatureVisitor(ASM9) {
            @Override public SignatureVisitor visitTypeArgument(char variance) {
                if (variance == SUPER) return new SignatureVisitor(ASM9) {};
                return new Erasure() {
                    @Override void resolved(String desc) { result[0] = REF + "<" + desc + ">;"; }
                };
            }
        });
        return result[0];
    }

    static List<String> parse(String signature, Type[] types) {
        var parser = new CaptureSignatures();
        if (!signature.isEmpty()) {
            new SignatureReader(signature).accept(parser);
            if (parser.parameters.size() != types.length) return null;
        }
        var parts = new ArrayList<String>();
        for (int i = 0; i < types.length; i++) {
            String desc = types[i].getDescriptor();
            String part = signature.isEmpty() ? desc : parser.parameters.get(i).toString();
            if (desc.equals(REF + ";")) {
                part = parser.reference(part);
                if (part == null) return null;
            }
            parts.add(part);
        }
        return parts;
    }
}
