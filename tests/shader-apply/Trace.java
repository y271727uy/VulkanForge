package test.shaderapply;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** Observations written only by dependency fixtures, never by copies of production behavior. */
public final class Trace {
    public static final List<String> events = new ArrayList<>();
    public static ByteBuffer lastIndices;
    private Trace() {}
}
