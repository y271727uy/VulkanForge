package net.vulkanmod.integration.mixincompat.analysis;

import com.y271727uy.computatio.api.multisetindex.MultisetIndex;
import net.vulkanmod.integration.mixincompat.analysis.MethodCallAnalyzer.Site;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The two inputs must use the same namespace. Never guess which overload a bare name denotes. */
record MethodContext(String owner, MethodNode original, MethodNode transformed, ClassLookup hierarchy) {
    static MethodNode resolve(ClassNode owner, String selector) {
        if (owner == null) return null;
        MethodNode match = null;
        for (var method : owner.methods) {
            if (!selector.equals(method.name) && !selector.equals(method.name + method.desc)) continue;
            if (match != null) return null;
            match = method;
        }
        return match;
    }

    static final class Index {
        final List<Site> sites;
        private final Map<String, List<Site>> groups;
        private final MultisetIndex<Site> index;

        Index(MethodNode node) {
            sites = MethodCallAnalyzer.analyze(node);
            groups = sites.stream().collect(Collectors.groupingBy(Site::target));
            index = MultisetIndex.build(sites, site -> site.context().features());
        }

        List<Site> group(String target) {
            return groups.getOrDefault(target, List.of());
        }

        List<Site> candidates(Site source) {
            return index.findAll(source.context().features(), site ->
                    source.opcode() == site.opcode() && source.context().matches(site.context()));
        }
    }
}
