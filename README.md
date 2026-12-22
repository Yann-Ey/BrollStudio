# B-roll Studio

Des outils pour filmer des vidéos Minecraft et Cobblemon. Tout se passe côté joueur : rien à installer sur un serveur.

| Dossier | Contenu |
| --- | --- |
| `cobblemon/` | Le mod pour Minecraft 1.21.1 et Cobblemon 1.8.2 ou plus |
| `recent/` | Le mod pour Minecraft 26.3, sans Cobblemon |
| `common/` | Le moteur partagé par les deux : caméras, scènes, prises, tournage, menu |
| `obs/` | `temps-forts.lua`, le script OBS qui marque les bons moments pour Premiere |

## Le mod

Il faut Fabric API et [ffmpeg](https://ffmpeg.org) (`winget install ffmpeg`).

- **B** ouvre le studio, et arrête une prise ou un tournage.
- **Filmer** : un mouvement de caméra, un sujet, une durée, une vitesse. Chaque image est calculée une par une, donc la vidéo est fluide et le ralenti est un vrai ralenti, même si le jeu rame.
- **Scènes** : des séquences prêtes (boss, shiny, capture, duel, équipe, évolution, poursuite).
- **Prises** : jouez un rôle, un acteur rejoue vos gestes pendant que vous filmez.
- **Liste** : `brollstudio/liste-de-plans.txt`, une ligne par plan, tout est filmé à la suite.
- **Réglages** : jusqu'en 4K, sons dans un WAV à part, sauvages cachés, pseudos, marqueurs OBS.

Les vidéos vont dans `brollstudio/videos`.

### Acteurs

| Écrire | Résultat |
| --- | --- |
| `pokemon:charizard shiny=yes` | Un Pokémon, avec les options de Cobblemon |
| `mob:minecraft:warden` | Un mob |
| `player:Pseudo` | Un joueur avec le skin de ce pseudo |
| `player:Pseudo skin=fichier` | Ce pseudo avec `brollstudio/skins/fichier.png` (64x64) |

## Le script OBS

Outils > Scripts > +, puis choisir les touches dans Paramètres > Raccourcis clavier, en cherchant « Temps forts ».
À la fin de l'enregistrement, importer dans Premiere le fichier `… - temps forts.xml` posé à côté de la vidéo.

Le mod peut poser ces marqueurs tout seul (shiny, légendaire, capture, mort) : activer le serveur WebSocket d'OBS, puis « Marquer dans OBS » dans les réglages du mod.

## Compiler

```
cd cobblemon && ./gradlew build   # Java 21
cd recent && ./gradlew build      # Java 25
```
