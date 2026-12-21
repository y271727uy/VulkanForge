package net.vulkanmod.integration.mixinrepair.analysis;

import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeMap;

/** Offline only. No game class loading or writes to the runtime rule set. */
public final class MixinConflictReport {
    private MixinConflictReport() {}

    public static void main(String[] args) throws IOException {
        var comparison = new DynamicPatches(Path.of(args[0]), Path.of(args[1]));
        var report = new TreeMap<String, List<DynamicPatches.Change>>();
        for (String name : args[3].split(",")) report.put(name.trim(), comparison.inspect(name.trim()));
        Path output = Path.of(args[2]).toAbsolutePath();
        Files.createDirectories(output.getParent());
        Files.writeString(output, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(report));
        System.out.println("Mixin comparison written to " + output);
    }
}
