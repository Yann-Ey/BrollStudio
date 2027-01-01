package io.github.yanney.brollstudio.client;

import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.actor.ActorType;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokeball.ThrownPokeballHitEvent;
import com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.aspect.AspectProvider;
import com.cobblemon.mod.common.api.scheduling.ClientTaskTracker;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ActiveClientBattlePokemon;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.battle.ClientBattleActor;
import com.cobblemon.mod.common.client.battle.ClientBattlePokemon;
import com.cobblemon.mod.common.client.battle.ClientBattleSide;
import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import io.github.yanney.brollstudio.moment.Fight;
import io.github.yanney.brollstudio.moment.Kind;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Tout ce que le mod demande à Cobblemon. À n'appeler que si {@link GamePlatform#COBBLEMON} : sans lui, cette classe ne se charge pas. */
final class Pokemons {
    private static final Balls balls = new Balls();
    private static final Rares rares = new Rares();
    private static final Evolutions evolutions = new Evolutions();

    private Pokemons() {}

    static void listen() {
        // Part du serveur : marche en solo et quand on héberge la partie.
        CobblemonEvents.POKEMON_CAPTURED.subscribe(Priority.LOWEST, (Consumer<PokemonCapturedEvent>) e -> {
            var who = e.getPlayer().getUUID();
            String name = name(e.getPokemon());
            var target = e.getPokeBallEntity().getCapturingPokemon();
            var star = target == null ? null : target.getUUID();
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.player != null && mc.player.getUUID().equals(who)) BrollStudioClient.studio.moments.starring(Kind.CAPTURE, star, name);
            });
        });
        // Le nom du Pokémon visé ne vient que du serveur, donc seulement en solo ou chez l'hôte.
        CobblemonEvents.THROWN_POKEBALL_HIT.subscribe(Priority.LOWEST, (Consumer<ThrownPokeballHitEvent>) e -> {
            var ball = e.getPokeBall().getUUID();
            String name = name(e.getPokemon().getPokemon());
            var target = e.getPokemon().getUUID();
            Minecraft.getInstance().execute(() -> {
                if (!balls.named(ball, name)) return;
                BrollStudioClient.studio.moments.hit(target);
                BrollStudioClient.game.star(target);
            });
        });
        ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof EmptyPokeBallEntity ball) balls.thrown(ball);
            if (entity instanceof PokemonEntity p && p.getId() > 0) rares.loaded(p);
        });
    }

    static void tick(Minecraft mc) {
        rares.tick(mc, BrollStudioClient.game);
        if (mc.player.tickCount % 5 == 0) evolutions.tick();
        balls.tick();
    }

    static void clear() {
        balls.clear();
        rares.clear();
        evolutions.clear();
    }

    static String name(Pokemon pokemon) {
        return pokemon.getSpecies().getTranslatedName().getString();
    }

    static boolean is(Entity e) {
        return e instanceof PokemonEntity;
    }

    /** @return faux si ce n'est pas un Pokémon */
    static boolean cry(Entity e) {
        if (!(e instanceof PokemonEntity p) || !(p.getDelegate() instanceof PokemonClientDelegate d)) return false;
        d.cry();
        return true;
    }

    /** Un tick des animations que Cobblemon ne fait avancer qu'à la fin d'une image. */
    static void catchUp() {
        ClientTaskTracker.INSTANCE.update(1 / 20f);
    }

    static Fight fight() {
        Minecraft mc = Minecraft.getInstance();
        ClientBattle b = CobblemonClient.INSTANCE.getBattle();
        if (b == null) return null;
        ClientBattleSide ours = null;
        for (ClientBattleSide s : b.getSides()) for (ClientBattleActor a : s.getActors()) if (a.getUuid().equals(mc.player.getUUID())) ours = s;
        // Un combat que le joueur regarde seulement n'est pas le sien.
        if (ours == null) return null;
        Set<UUID> team = new HashSet<>();
        for (ClientBattleActor a : ours.getActors()) team.add(a.getUuid());
        List<PokemonEntity> out = mc.level.getEntitiesOfClass(PokemonEntity.class, mc.player.getBoundingBox().inflate(48),
                p -> p.getEntityData().get(PokemonEntity.getBATTLE_ID()).equals(Optional.of(b.getBattleId())));
        String foe = "";
        boolean matters = false;
        List<Fight.Fighter> fighters = new ArrayList<>();
        for (ClientBattleSide s : b.getSides()) {
            boolean ally = s == ours;
            if (!ally) for (ClientBattleActor a : s.getActors()) {
                if (foe.isEmpty()) foe = a.getDisplayName().getString();
                matters |= a.getType() != ActorType.WILD;
            }
            for (ActiveClientBattlePokemon active : s.getActiveClientBattlePokemon()) {
                ClientBattlePokemon p = active.getBattlePokemon();
                if (p == null) continue;
                // Le jeu ne dit pas quelle entité est quel combattant : on la reconnaît à son camp et à son espèce.
                PokemonEntity body = null;
                for (PokemonEntity e : out) if (e.getPokemon().getSpecies() == p.getSpecies() && ally == (e.getOwnerUUID() != null && team.contains(e.getOwnerUUID()))) body = e;
                if (body != null) {
                    out.remove(body);
                    var pokemon = body.getPokemon();
                    if (!ally) matters |= pokemon.getShiny() || pokemon.isLegendary() || pokemon.isMythical() || pokemon.isUltraBeast();
                }
                double health = p.isHpFlat() ? p.getHpValue() / Math.max(1, p.getMaxHp()) : p.getHpValue();
                fighters.add(new Fight.Fighter(p.getUuid(), p.getDisplayName().getString(), ally, health, body == null ? null : GameActor.subject(body, 1)));
            }
        }
        return new Fight(b.getBattleId(), foe, matters, b.getMustChoose(), fighters);
    }

    static Entity spawn(String properties) {
        Minecraft mc = Minecraft.getInstance();
        PokemonProperties wanted = PokemonProperties.Companion.parse(properties);
        if (wanted.getSpecies() == null || PokemonSpecies.getByIdentifier(species(wanted.getSpecies())) == null) return null;
        var pokemon = wanted.create();
        PokemonEntity entity = new PokemonEntity(mc.level, pokemon, CobblemonEntities.POKEMON);
        // Le serveur calcule d'habitude ces données : sans elles, un shiny garde ses couleurs normales.
        Set<String> aspects = new HashSet<>(wanted.getAspects());
        for (AspectProvider provider : AspectProvider.Companion.getProviders()) aspects.addAll(provider.provide(pokemon));
        if (pokemon.getShiny()) aspects.add("shiny");
        entity.getEntityData().set(PokemonEntity.getSPECIES(), pokemon.getSpecies().getResourceIdentifier().toString());
        entity.getEntityData().set(PokemonEntity.getASPECTS(), aspects);
        entity.getEntityData().set(PokemonEntity.getHIDE_LABEL(), true);
        // À son apparition, Cobblemon tourne un Pokémon dans une direction au hasard pendant une seconde.
        entity.setTicksLived(20);
        return entity;
    }

    private static ResourceLocation species(String name) {
        return name.contains(":") ? ResourceLocation.parse(name) : ResourceLocation.fromNamespaceAndPath("cobblemon", name);
    }

    static void suggest(String name, List<String> found) {
        for (var s : PokemonSpecies.getSpecies()) {
            String id = s.getResourceIdentifier().getPath();
            // Le modèle manque pour une partie du Pokédex : ne proposer que ceux qui existent.
            if (s.getImplemented() && id.startsWith(name) && !id.equals(name)) found.add("pokemon:" + id);
            if (found.size() >= 6) break;
        }
    }
}
