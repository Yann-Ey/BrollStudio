package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.model.Reel;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.fabricmc.fabric.impl.registry.sync.RegistrySyncManager;
import net.fabricmc.fabric.impl.registry.sync.RemapException;
import net.fabricmc.fabric.impl.registry.sync.RemappableRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Un replay ne garde pas le nom des objets, des blocs et des êtres vivants, seulement leur numéro. Ces numéros suivent l'ordre où les
 * mods les ont ajoutés : avec un mod de plus qu'au tournage, un objet en remplace un autre. Le temps du replay, chacun reprend donc le
 * numéro qu'il avait. Fabric fait la même chose quand on rejoint un serveur, et remet tout en place quand on en sort.
 */
final class Order {
    /** Ce qui est là sans aucun mod. */
    private static final Set<String> GAME = Set.of("minecraft", "brigadier");
    private static Reel.Installed installed;

    private Order() {}

    /** Les mods de ce profil, et les registres du jeu où ils ont ajouté quelque chose. */
    static Reel.Installed installed() {
        if (installed != null) return installed;
        Map<String, String> mods = new LinkedHashMap<>();
        FabricLoader.getInstance().getAllMods().forEach(m -> mods.put(m.getMetadata().getId(), m.getMetadata().getVersion().getFriendlyString()));
        Map<String, Set<String>> content = new LinkedHashMap<>();
        for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
            Set<String> names = new LinkedHashSet<>();
            for (ResourceLocation id : registry.keySet()) if (!GAME.contains(id.getNamespace())) names.add(id.getNamespace());
            if (!names.isEmpty()) content.put(registry.key().location().toString(), names);
        }
        return installed = new Reel.Installed(mods, content);
    }

    /** Remet les numéros comme ils étaient pendant cette partie. À faire une fois sorti du monde d'avant : en sortir les remet comme ici. */
    static void restore(Path replay) {
        Map<String, Set<String>> then = Reel.content(replay);
        Map<ResourceLocation, Object2IntMap<ResourceLocation>> now = then.isEmpty() ? null : RegistrySyncManager.createAndPopulateRegistryMap();
        if (now == null) return;
        Map<ResourceLocation, Object2IntMap<ResourceLocation>> wanted = new LinkedHashMap<>();
        for (var e : now.entrySet()) {
            Set<String> mods = then.getOrDefault(e.getKey().toString(), Set.of());
            List<ResourceLocation> ids = e.getValue().object2IntEntrySet().stream().sorted(Comparator.comparingInt(Object2IntMap.Entry::getIntValue)).map(Map.Entry::getKey).toList();
            Object2IntMap<ResourceLocation> numbers = new Object2IntLinkedOpenHashMap<>();
            for (ResourceLocation id : ids) if (GAME.contains(id.getNamespace()) || mods.contains(id.getNamespace())) numbers.put(id, numbers.size());
            // Personne de plus qu'au tournage : ils sont déjà dans l'ordre. Ceux d'un mod en plus iront à la fin.
            if (numbers.size() < ids.size()) wanted.put(e.getKey(), numbers);
        }
        if (wanted.isEmpty()) return;
        try {
            RegistrySyncManager.apply(wanted, RemappableRegistry.RemapMode.REMOTE);
            System.getLogger("photostudio").log(System.Logger.Level.INFO, "Numéros du tournage remis pour " + wanted.keySet());
        } catch (RemapException e) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Numéros du tournage impossibles à remettre", e);
        }
    }
}
