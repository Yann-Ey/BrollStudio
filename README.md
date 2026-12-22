# B-roll Studio

Des outils pour filmer des vidéos Minecraft et Cobblemon. Tout se passe côté joueur : rien à installer sur un serveur.

| Dossier | Contenu |
| --- | --- |
| `cobblemon/` | Le mod pour Minecraft 1.21.1 et Cobblemon 1.8.2 ou plus |
| `recent/` | Le mod pour Minecraft 26.3, sans Cobblemon |
| `common/` | Le moteur partagé par les deux : caméras, scènes, prises, tournage, menu |
| `obs/` | `temps-forts.lua`, le script OBS qui pose des repères nommés pour Premiere |

## Le mod

Il faut Fabric API et [ffmpeg](https://ffmpeg.org) (`winget install ffmpeg`).

- **B** ouvre le studio, et arrête une prise ou un tournage.
- **Filmer** : un mouvement de caméra, un sujet, une durée, une vitesse. Chaque image est calculée une par une, donc la vidéo est fluide et le ralenti est un vrai ralenti, même si le jeu rame.
- **Scènes** : des séquences prêtes (boss, shiny, capture, duel, équipe, évolution, poursuite).
- **Prises** : jouez un rôle, un acteur rejoue vos gestes pendant que vous filmez.
- **Liste** : `brollstudio/liste-de-plans.txt`, une ligne par plan, tout est filmé à la suite.
- **Réglages** : jusqu'en 4K, sons dans un WAV à part, sauvages cachés, pseudos.

Les vidéos vont dans `brollstudio/videos`.

### Acteurs

| Écrire | Résultat |
| --- | --- |
| `pokemon:charizard shiny=yes` | Un Pokémon, avec les options de Cobblemon |
| `mob:minecraft:warden` | Un mob |
| `player:Pseudo` | Un joueur avec le skin de ce pseudo |
| `player:Pseudo skin=fichier` | Ce pseudo avec `brollstudio/skins/fichier.png` (64x64) |

## Les repères

Pendant une partie, le mod marque tout seul les moments importants : shiny ou légendaire **vu par le joueur**, capture, mort, dimension, succès, premier objet fabriqué, plateforme agrandie (9, 25, 50, 100 blocs puis tous les 100). Chacun se coupe dans l'onglet **Repères**. Rien ne s'affiche à l'écran.

Le même repère, avec le même nom, est posé à deux endroits :

- **OBS**, si le script ci-dessous est installé. Le mod écrit chaque moment dans `%APPDATA%\brollstudio\reperes.txt`, que le script relit : rien à activer dans OBS.
- **[Flashback](https://modrinth.com/mod/flashback)**, si une partie est en cours d'enregistrement (essayé avec 0.39.10 et 0.50.0).

| Touche | Dans la vidéo (OBS) | Dans le replay (Flashback) |
| --- | --- | --- |
| F8 | Garder 30 s avant et 30 s après | Repère « Temps fort » et plan extérieur |
| F9, puis F9 | Garder ce passage | Repères début et fin, et plan extérieur |
| F10, puis F10 | Jeter ce passage | Repères début et fin |

### Plans extérieurs

Pour chaque grand moment, le mod calcule pendant la partie une caméra extérieure qui montre le joueur et ce qu'il regarde, sans traverser les murs. À l'ouverture du replay, chaque plan est déjà là : une scène Flashback par moment, avec ses points de caméra à déplacer, supprimer ou exporter. Un plan effacé ne revient pas.

## Le script OBS

Outils > Scripts > +, puis choisir les touches dans Paramètres > Raccourcis clavier, en cherchant « Temps forts ».
À la fin de l'enregistrement, deux fichiers sont à côté de la vidéo, qui n'est jamais coupée :

- `… - repères.xml` : à importer dans Premiere, la vidéo entière avec ses repères en couleur ;
- `… - repères.txt` : la même liste en texte, à lire ou à donner à une IA avec les rushs.

## Compiler

```
cd cobblemon && ./gradlew build   # Java 21
cd recent && ./gradlew build      # Java 25
```
