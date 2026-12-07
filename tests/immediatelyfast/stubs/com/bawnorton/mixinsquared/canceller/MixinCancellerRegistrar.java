package com.bawnorton.mixinsquared.canceller;

import com.bawnorton.mixinsquared.api.MixinCanceller;
import java.util.ArrayList;
import java.util.List;

public final class MixinCancellerRegistrar {
    private static final List<MixinCanceller> CANCELLERS = new ArrayList<>();

    public static void register(MixinCanceller canceller) {
        CANCELLERS.add(canceller);
    }

    public static boolean shouldCancel(String mixin) {
        return CANCELLERS.stream().anyMatch(canceller -> canceller.shouldCancel(List.of("test.Target"), mixin));
    }
}
