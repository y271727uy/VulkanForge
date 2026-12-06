package net.vulkanmod.integration.opengl;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Development diagnostics; the counters are cheap when the provider is installed. */
public final class GlProviderDiagnostics {
    private final AtomicLong addressRequests = new AtomicLong();
    private final AtomicLong advertisedHits = new AtomicLong();
    private final AtomicLong missingRequests = new AtomicLong();
    private final AtomicLong callbackCalls = new AtomicLong();
    private final AtomicLong wrongThreadCalls = new AtomicLong();
    private final AtomicLong callbackFaults = new AtomicLong();
    private final Set<String> reportedMissing = ConcurrentHashMap.newKeySet();
    private final Set<String> reportedFaults = ConcurrentHashMap.newKeySet();
    private final ThreadLocal<Integer> threadError = ThreadLocal.withInitial(() -> GlCompatErrors.GL_NO_ERROR);

    void addressRequest() { addressRequests.incrementAndGet(); }
    void advertisedHit() { advertisedHits.incrementAndGet(); }
    boolean missingRequest(String name) {
        missingRequests.incrementAndGet();
        return reportedMissing.add(name);
    }
    void callbackCall() { callbackCalls.incrementAndGet(); }
    void wrongThreadCall() { wrongThreadCalls.incrementAndGet(); }
    boolean callbackFault(String name) {
        callbackFaults.incrementAndGet();
        return reportedFaults.add(name);
    }

    void recordThreadError(int error) {
        if (threadError.get() == GlCompatErrors.GL_NO_ERROR) threadError.set(error);
    }

    int consumeThreadError() {
        int error = threadError.get();
        threadError.set(GlCompatErrors.GL_NO_ERROR);
        return error;
    }

    public long addressRequests() { return addressRequests.get(); }
    public long advertisedHits() { return advertisedHits.get(); }
    public long missingRequests() { return missingRequests.get(); }
    public long callbackCalls() { return callbackCalls.get(); }
    public long wrongThreadCalls() { return wrongThreadCalls.get(); }
    public long callbackFaults() { return callbackFaults.get(); }
    public Set<String> reportedMissing() { return Collections.unmodifiableSet(reportedMissing); }
    public Set<String> reportedFaults() { return Collections.unmodifiableSet(reportedFaults); }
}
