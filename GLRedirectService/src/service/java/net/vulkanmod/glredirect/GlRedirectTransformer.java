package net.vulkanmod.glredirect;

import cpw.mods.modlauncher.api.ITransformer;
import cpw.mods.modlauncher.api.ITransformerVotingContext;
import cpw.mods.modlauncher.api.TransformerVoteResult;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.tree.ClassNode;

import java.util.Set;
import java.util.stream.Collectors;

/** Applies the shared rewrite contract to the scanned candidate classes, behind the cold-switch backend gates. */
final class GlRedirectTransformer implements ITransformer<ClassNode> {
    private static final Logger LOGGER = LogManager.getLogger("VulkanModGLRedirect");
    private static final String PREFIX = "vulkanmod.glRedirect.";

    private final GlRedirectRules rules;
    private final GlCallRewriter rewriter;
    private final Set<Target> targets;
    private final Set<String> glClasses;
    private final Set<String> typeClasses;
    private final MigrationRules migration;

    GlRedirectTransformer(GlRedirectRules rules, Set<String> candidates) {
        this(rules, candidates, null, Set.of());
    }

    GlRedirectTransformer(GlRedirectRules rules, Set<String> candidates, MigrationRules migration, Set<String> types) {
        this.glClasses = Set.copyOf(candidates);
        this.typeClasses = Set.copyOf(types);
        this.migration = migration;
        this.rules = rules;
        this.rewriter = new GlCallRewriter(rules);
        this.targets = java.util.stream.Stream.concat(candidates.stream(), types.stream()).map(Target::targetClass).collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public ClassNode transform(ClassNode input, ITransformerVotingContext context) {
        String className = input.name;
        String reason = gate(className);
        if (reason != null) {
            LOGGER.info("VULKANMOD_GL_REDIRECT class={} reason={} source=service", className, reason);
            GlRedirectStats.skipped(reason);
            return input;
        }
        String dotted = className.replace('/', '.');
        if (migration != null && typeClasses.contains(dotted)) {
            try {
                input = ClassMigration.rewrite(migration, input);
            } catch (RuntimeException e) {
                LOGGER.warn("VULKANMOD_TYPE_MIGRATION skipped class={}", className, e);
            }
        }
        if (!glClasses.contains(dotted)) return input;
        GlCallRewriter.Result result = rewriter.rewrite(input);
        switch (result.outcome()) {
            case NO_GL -> LOGGER.debug("VULKANMOD_GL_REDIRECT class={} reason=no-gl source=service", className);
            case REWRITTEN -> {
                LOGGER.info("VULKANMOD_GL_REDIRECT class={} reason=processed direct={} ldc={} indy={} capabilities={} source=service",
                        className, result.direct(), result.ldc(), result.indy(), result.capabilities());
                GlRedirectStats.processed(result.direct() + result.ldc() + result.indy(), result.capabilities());
            }
            case INCOMPLETE -> {
                GlRedirectStats.incomplete(result.unmapped());
                LOGGER.info("VULKANMOD_GL_REDIRECT class={} reason=incomplete unmapped={} unsupported_constant={} source=service",
                        className, result.unmapped(), result.unsupported());
                // The compatibility backlog: implementing these signatures lets this class convert automatically.
                LOGGER.info("VULKANMOD_GL_REDIRECT_MISSING class={} signatures={}", className, result.missing());
            }
        }
        return input;
    }

    private String gate(String internalName) {
        if (!Boolean.getBoolean(PREFIX + "resolved")) return "backend-unresolved";
        if (!Boolean.getBoolean(PREFIX + "client")) return "non-client";
        if (!Boolean.getBoolean(PREFIX + "vulkanBackend")) return "backend-opengl";
        // Defensive: candidates were already filtered, but exclusions are the contract.
        if (rules.exclusionFor(internalName.replace('/', '.')) != null) return "excluded";
        return null;
    }

    @Override
    public TransformerVoteResult castVote(ITransformerVotingContext context) {
        return TransformerVoteResult.YES;
    }

    @Override
    public Set<Target> targets() {
        return targets;
    }

    @Override
    public String[] labels() {
        return new String[]{"vulkanmod_gl_redirect"};
    }
}
