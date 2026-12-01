package dev.codex.morerelicscompat.coremod;

import cpw.mods.modlauncher.api.ITransformer;
import cpw.mods.modlauncher.api.ITransformer.Target;
import cpw.mods.modlauncher.api.ITransformerVotingContext;
import cpw.mods.modlauncher.api.TargetType;
import cpw.mods.modlauncher.api.TransformerVoteResult;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforgespi.coremod.ICoreMod;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.ClassNode;

/** Redirects removed Relics types before More Relics classes reach Mixin or the JVM. */
public final class MoreRelicsCoreMod implements ICoreMod {
    private static final Map<String, String> TYPE_MAP = Map.ofEntries(
        Map.entry(
            "it/hurts/sskirillss/relics/components/AbilityComponent",
            "dev/codex/morerelicscompat/legacy/LegacyAbilityComponent"
        ),
        Map.entry(
            "it/hurts/sskirillss/relics/init/EffectRegistry",
            "dev/codex/morerelicscompat/legacy/LegacyEffectRegistry"
        ),
        Map.entry(
            "it/hurts/sskirillss/relics/items/relics/base/IRelicItem",
            "dev/codex/morerelicscompat/legacy/LegacyRelicItem"
        ),
        Map.entry(
            "it/hurts/sskirillss/relics/items/relics/base/data/RelicData",
            "dev/codex/morerelicscompat/legacy/data/RelicData"
        ),
        Map.entry(
            "it/hurts/sskirillss/relics/items/relics/base/data/leveling/AbilitiesData",
            "dev/codex/morerelicscompat/legacy/data/leveling/AbilitiesData"
        ),
        Map.entry(
            "it/hurts/sskirillss/relics/items/relics/base/data/leveling/AbilityData",
            "dev/codex/morerelicscompat/legacy/data/leveling/AbilityData"
        ),
        Map.entry(
            "it/hurts/sskirillss/relics/items/relics/base/data/leveling/StatData",
            "dev/codex/morerelicscompat/legacy/data/leveling/StatData"
        ),
        Map.entry(
            "it/hurts/sskirillss/relics/items/relics/base/data/leveling/LevelingData",
            "dev/codex/morerelicscompat/legacy/data/leveling/LevelingData"
        ),
        Map.entry(
            "it/hurts/sskirillss/relics/items/relics/base/data/leveling/LevelingSourceData",
            "dev/codex/morerelicscompat/legacy/data/leveling/LevelingSourceData"
        ),
        Map.entry(
            "it/hurts/sskirillss/relics/items/relics/base/data/leveling/LevelingSourcesData",
            "dev/codex/morerelicscompat/legacy/data/leveling/LevelingSourcesData"
        ),
        Map.entry(
            "it/hurts/sskirillss/relics/items/relics/base/data/leveling/misc/UpgradeOperation",
            "dev/codex/morerelicscompat/legacy/data/leveling/misc/UpgradeOperation"
        ),
        Map.entry(
            "it/hurts/sskirillss/relics/items/relics/base/data/loot/LootData",
            "dev/codex/morerelicscompat/legacy/data/loot/LootData"
        ),
        Map.entry(
            "it/hurts/sskirillss/relics/items/relics/base/data/cast/CastData",
            "dev/codex/morerelicscompat/legacy/data/cast/CastData"
        ),
        Map.entry(
            "it/hurts/sskirillss/relics/items/relics/base/data/cast/misc/CastType",
            "dev/codex/morerelicscompat/legacy/data/cast/misc/CastType"
        ),
        Map.entry(
            "it/hurts/sskirillss/relics/items/relics/base/data/cast/misc/PredicateType",
            "dev/codex/morerelicscompat/legacy/data/cast/misc/PredicateType"
        ),
        Map.entry(
            "it/hurts/sskirillss/relics/items/relics/base/data/cast/misc/CastStage",
            "dev/codex/morerelicscompat/legacy/data/cast/misc/CastStage"
        )
    );

    @Override
    public List<ITransformer<ClassNode>> getTransformers() {
        var modFile = LoadingModList.get().getModFileById("morerelics");
        if (modFile == null) {
            return List.of();
        }
        Path classes = modFile.getFile().findResource("/");
        try {
            Set<Target<ClassNode>> targets = new HashSet<>();
            for (String name : findTargets(classes)) {
                targets.add(Target.targetPreClass(name));
            }
            return List.of(new LegacyTransformer(Set.copyOf(targets)));
        } catch (IOException error) {
            throw new UncheckedIOException("Failed to scan More Relics classes", error);
        }
    }

    public static Set<String> findTargets(Path classes) throws IOException {
        Set<String> targets = new HashSet<>();
        try (var paths = Files.walk(classes)) {
            var classFiles = paths.filter(path -> Files.isRegularFile(path) && path.toString().endsWith(".class")).iterator();
            while (classFiles.hasNext()) {
                Path path = classFiles.next();
                try (var stream = Files.newInputStream(path)) {
                    ClassNode original = new ClassNode();
                    new ClassReader(stream).accept(original, 0);
                    if (remap(original) != original) {
                        targets.add(original.name);
                    }
                }
            }
        }
        return targets;
    }

    public static ClassNode remap(ClassNode source) {
        var remapper = new LegacyRemapper();
        var result = new ClassNode();
        source.accept(new ClassRemapper(result, remapper));
        return remapper.changed ? result : source;
    }

    private static final class LegacyRemapper extends Remapper {
        private boolean changed;

        @Override
        public String map(String name) {
            int nestedClass = name.indexOf('$');
            String owner = nestedClass == -1 ? name : name.substring(0, nestedClass);
            String replacement = TYPE_MAP.get(owner);
            if (replacement == null) {
                return name;
            }
            changed = true;
            return nestedClass == -1 ? replacement : replacement + name.substring(nestedClass);
        }
    }

    private record LegacyTransformer(Set<Target<ClassNode>> targets) implements ITransformer<ClassNode> {
        @Override
        public ClassNode transform(ClassNode input, ITransformerVotingContext context) {
            return remap(input);
        }

        @Override
        public TransformerVoteResult castVote(ITransformerVotingContext context) {
            return TransformerVoteResult.YES;
        }

        @Override
        public TargetType<ClassNode> getTargetType() {
            return TargetType.PRE_CLASS;
        }
    }
}
