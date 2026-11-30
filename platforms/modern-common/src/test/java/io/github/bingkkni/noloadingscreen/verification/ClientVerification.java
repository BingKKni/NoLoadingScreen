package io.github.bingkkni.noloadingscreen.verification;

import com.google.gson.JsonParser;
import io.github.bingkkni.noloadingscreen.compat.CompatibilityMixinPlugin;
import io.github.bingkkni.noloadingscreen.compat.EntityCullingCompatibility;
import io.github.bingkkni.noloadingscreen.compat.SodiumCompatibility;
import io.github.bingkkni.noloadingscreen.core.platform.LoaderServices;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;

/** Runs inside the loader's CLIENT transformer, never on an untransformed game classpath. */
public final class ClientVerification {
    public static void run() throws Exception {
        ClassLoader loader = ClientVerification.class.getClassLoader();
        String configName = System.getProperty("nls.mixinConfig", "noloadingscreen.neoforge.mixins.json");
        Set<String> targets = new LinkedHashSet<>();
        int mixins = collectTargets(loader, configName, null, targets);
        int compatMixins = collectTargets(loader, "noloadingscreen.compat.mixins.json", new CompatibilityMixinPlugin(), targets);
        if (mixins < 30 || targets.isEmpty()) throw new AssertionError("Incomplete Mixin inventory: " + mixins);
        for (String target : targets) {
            Class<?> transformed = Class.forName(target, false, loader);
            boolean hook = java.util.Arrays.stream(transformed.getDeclaredMethods()).anyMatch(method -> method.getName().contains("nls$"));
            if (!hook) throw new AssertionError("No transformed hook in " + target);
            System.out.println("Verified CLIENT target: " + target);
        }
        net.minecraft.SharedConstants.tryDetectVersion();
        ReleaseArtifactVerification.run();
        net.minecraft.server.Bootstrap.bootStrap();
        OptionalModVerification.run();
        PlaceholderMovementTest.main(new String[0]);
        SharedVerification.run();
        System.out.println("Modern CLIENT verification PASSED: " + mixins + " core Mixins, " + compatMixins + " active compat Mixins, "
            + targets.size() + " targets"
            + (SodiumCompatibility.enabled() ? ", Sodium " + LoaderServices.modVersion(SodiumCompatibility.MOD_ID).orElse("?") : "")
            + (EntityCullingCompatibility.enabled() ? ", EntityCulling " + LoaderServices.modVersion(EntityCullingCompatibility.MOD_ID).orElse("?") : ""));
    }

    private static int collectTargets(
        ClassLoader loader, String configName, CompatibilityMixinPlugin plugin, Set<String> targets
    ) throws Exception {
        int count = 0;
        try (var resource = loader.getResourceAsStream(configName)) {
            if (resource == null) throw new AssertionError("Missing " + configName);
            var config = JsonParser.parseReader(new InputStreamReader(resource, StandardCharsets.UTF_8)).getAsJsonObject();
            String pkg = config.get("package").getAsString();
            for (var item : config.getAsJsonArray("client")) {
                String name = item.getAsString();
                String fqcn = pkg + "." + name;
                if (plugin != null && !plugin.shouldApplyMixin("", fqcn)) continue;
                String path = pkg.replace('.', '/') + '/' + name + ".class";
                ClassNode node = new ClassNode();
                try (var bytes = loader.getResourceAsStream(path)) {
                    if (bytes == null) throw new AssertionError("Missing mixin " + path);
                    new ClassReader(bytes).accept(node, ClassReader.SKIP_CODE);
                }
                boolean found = false;
                for (AnnotationNode annotation : node.invisibleAnnotations == null ? List.<AnnotationNode>of() : node.invisibleAnnotations) {
                    if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")) continue;
                    found = true;
                    for (int i = 0; i < annotation.values.size(); i += 2) {
                        String key = (String) annotation.values.get(i);
                        if (key.equals("value")) {
                            for (Object target : (List<?>) annotation.values.get(i + 1)) targets.add(((Type) target).getClassName());
                        } else if (key.equals("targets")) {
                            for (Object target : (List<?>) annotation.values.get(i + 1)) targets.add((String) target);
                        }
                    }
                }
                if (!found) throw new AssertionError("No @Mixin target on " + path);
                count++;
            }
        }
        return count;
    }
}
