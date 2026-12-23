package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.Game;
import io.github.yanney.photostudio.model.Dyes;
import io.github.yanney.photostudio.model.ItemText;
import io.github.yanney.photostudio.model.Names;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Les réglages d'un objet porté : motif et matière d'une armure, teinture du cuir, arbalète chargée. */
final class Gear {
    static final String PATTERN = "pattern", MATERIAL = "material", DYE = "dye", LOADED = "loaded";
    private static final String TRIM = "trim", COLOR = "dyed_color", SHOT = "charged_projectiles";
    private static final List<String> SHOTS = List.of("", "arrow", "firework_rocket");

    private Gear() {}

    static List<Game.Trait> traits(ItemStack stack, String text) {
        List<Game.Trait> all = new ArrayList<>();
        ItemText item = new ItemText(text);
        if (stack.is(ItemTags.TRIMMABLE_ARMOR)) {
            String pattern = trim(item, PATTERN);
            all.add(new Game.Trait(PATTERN, pattern, ids(Registries.TRIM_PATTERN, true)));
            if (!pattern.isEmpty()) all.add(new Game.Trait(MATERIAL, trim(item, MATERIAL), ids(Registries.TRIM_MATERIAL, false)));
        }
        if (stack.is(ItemTags.DYEABLE)) {
            List<String> dyes = new ArrayList<>(List.of(""));
            for (int i = 0; i < Dyes.COUNT; i++) dyes.add(String.valueOf(Dyes.color(i)));
            all.add(new Game.Trait(DYE, find(item.get(COLOR), "(\\d+)"), dyes));
        }
        if (stack.getItem() instanceof CrossbowItem) all.add(new Game.Trait(LOADED, find(item.get(SHOT), "id\\s*:\\s*[\"']?(?:minecraft:)?([a-z0-9_:/]+)"), SHOTS));
        return all;
    }

    static String with(String text, String name, String value) {
        ItemText item = new ItemText(text);
        return (switch (name) {
            case PATTERN -> item.with(TRIM, value.isEmpty() ? "" : trim(value, or(trim(item, MATERIAL), "gold")));
            case MATERIAL -> item.with(TRIM, trim(trim(item, PATTERN), value));
            case DYE -> item.with(COLOR, value.isEmpty() ? "" : "{rgb:" + value + "}");
            case LOADED -> item.with(SHOT, value.isEmpty() ? "" : "[{id:\"" + value + "\"}]");
            default -> item;
        }).toString();
    }

    /** @return {@code null} pour un nom que le jeu ne connaît pas */
    static String name(String kind, String value) {
        return switch (kind) {
            case PATTERN -> bare(Registries.TRIM_PATTERN, value, p -> p.description());
            case MATERIAL -> bare(Registries.TRIM_MATERIAL, value, m -> m.description());
            case DYE -> {
                int rgb = Integer.parseInt(value), at = Dyes.index(rgb);
                yield at < 0 ? "#" + Dyes.hex(rgb) : Component.translatable(Dyes.key(at)).getString();
            }
            case LOADED -> PhotoStudioClient.stage.props.item(value).getHoverName().getString();
            default -> null;
        };
    }

    private static String trim(String pattern, String material) {
        return "{material:\"" + material + "\",pattern:\"" + pattern + "\"}";
    }

    private static String trim(ItemText item, String key) {
        return find(item.get(TRIM), key + "[\"']?\\s*:\\s*[\"']?(?:minecraft:)?([a-z0-9_:/.-]+)");
    }

    private static String or(String s, String other) {
        return s.isEmpty() ? other : s;
    }

    private static String find(String text, String pattern) {
        Matcher m = Pattern.compile(pattern).matcher(text);
        return m.find() ? m.group(1) : "";
    }

    private static <T> List<String> ids(ResourceKey<Registry<T>> registry, boolean none) {
        List<String> all = new ArrayList<>(none ? List.of("") : List.of());
        Minecraft.getInstance().level.registryAccess().registryOrThrow(registry).keySet().stream().sorted()
                .forEach(id -> all.add(id.getNamespace().equals("minecraft") ? id.getPath() : id.toString()));
        return all;
    }

    /** « Ornement d'armure sentinelle » : le début et la fin communs à tous les noms n'apprennent rien. */
    private static <T> String bare(ResourceKey<Registry<T>> registry, String id, Function<T, Component> description) {
        Registry<T> all = Minecraft.getInstance().level.registryAccess().registryOrThrow(registry);
        T one = all.get(ResourceLocation.tryParse(id));
        if (one == null) return null;
        return Names.bare(description.apply(one).getString(), all.stream().map(t -> description.apply(t).getString()).toList());
    }
}
