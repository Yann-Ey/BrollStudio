# B-roll Studio

Des outils pour filmer des vidéos Minecraft et Cobblemon. Tout se passe côté joueur : rien à installer sur un serveur.

| Dossier | Contenu |
| --- | --- |
| `cobblemon/` | Le mod pour Minecraft 1.21.1 et Cobblemon 1.7.3 ou plus |
| `recent/` | Le mod pour Minecraft 26.3, sans Cobblemon |
| `common/` | Le moteur partagé par les deux : caméras, scènes, prises, tournage, menu |
| `photo/` | Studio photo, un mod à part pour les miniatures, Minecraft 1.21.1 et Cobblemon 1.7.3 ou plus |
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

Pendant une partie, le mod marque tout seul les moments importants : shiny ou légendaire **vu par le joueur**, capture, combat important et chaque K.O. de ce combat, mort, chute de plus de 10 blocs, Ball ratée, monde neuf (« Nouvel essai »), dimension, succès, premier objet fabriqué, plateforme agrandie (9, 25, 50, 100 blocs puis tous les 100). Chacun se coupe dans l'onglet **Repères**. Rien ne s'affiche à l'écran.

Le même repère, avec le même nom, est posé à deux endroits :

- **OBS**, si le script ci-dessous est installé. Le mod écrit chaque moment dans `%APPDATA%\brollstudio\reperes.txt`, que le script relit : rien à activer dans OBS. Au lancement du jeu, les repères des parties précédentes sont rangés dans `anciens-reperes`.
- **[Flashback](https://modrinth.com/mod/flashback)**, si une partie est en cours d'enregistrement (essayé avec 0.39.10 et 0.50.0).

| Touche | Dans la vidéo (OBS) | Dans le replay (Flashback) |
| --- | --- | --- |
| F8 | Garder 30 s avant et 30 s après | Repère « Temps fort » et plan extérieur |
| F9, puis F9 | Garder ce passage | Repères début et fin, et plan extérieur |
| F10, puis F10 | Jeter ce passage | Repères début et fin |

### Plans extérieurs

Pour chaque grand moment, le mod note pendant la partie la place libre autour du joueur. À l'ouverture du replay, chaque plan est déjà là : une scène Flashback par moment, avec ses points de caméra à déplacer, supprimer ou exporter. La caméra montre le joueur et ce qu'il regarde, sans traverser les murs. Un plan effacé ne revient pas.

L'onglet **Plans** choisit un ou deux préréglages par sorte de moment : suivi, orbite, approche, recul, épaule, visage, profil, plongée, tour de l'île, timelapse, combat. Chacun se règle (trajet, distance, hauteur, angle de vue, durée avant et après, vitesse, calme) et se copie sous un autre nom. Dans un replay, **Refaire** ajoute les plans avec les réglages actuels, sans toucher aux anciens.

- **Combat** : la caméra se place derrière l'épaule pendant le choix de l'attaque, se rapproche sur les gros coups et sur les K.O., et reste toujours du même côté des deux Pokémon. Un combat compte s'il oppose un dresseur ou un Pokémon rare, ou si un Pokémon du joueur tombe K.O.
- **Heure** : chaque plan peut avoir la sienne, par exemple un coucher de soleil, sans toucher au reste du replay.
- **Tout exporter** : dans un replay, tous ses plans sortent à la suite, en 4K à 60 images par seconde, dans un même dossier. Le fichier `plans.txt` donne l'heure réelle de chacun, et le fichier de repères d'OBS celle du début de la vidéo : de quoi poser chaque plan en face du rush.
- **Export automatique** : au menu du jeu, après 3 minutes sans toucher la souris, le mod ouvre chaque partie pas encore exportée (version 0.5.0 ou plus) et sort ses plans, puis revient au menu. Maintenir Échap l'arrête jusqu'au prochain lancement. Il s'arrête aussi sous 20 Go libres. Cela se coupe dans **Réglages**.

Flashback ne connaît pas les Pokémon : dans un export, ils restaient invisibles à leur sortie de Ball, tournaient parfois le dos ou apparaissaient en double après un retour en arrière. Le mod corrige les trois. La direction n'est juste que dans les replays enregistrés avec la version 0.4.0 ou plus.

Flashback enregistre tout seul de l'entrée dans un monde jusqu'à la sortie. Cela se coupe dans **Réglages**.

### Brancher Claude

Le mod contient un petit serveur [MCP](https://modelcontextprotocol.io), pour que Claude Code prépare et exporte les plans : ouvrir un replay, lire ses moments, créer un plan, en regarder des images, l'exporter en aperçu ou en 4K à 60 images par seconde, changer de shader.

1. Dans **Réglages**, cocher **Connexion Claude**, puis cliquer sur **Brancher Claude** : la commande à lancer une seule fois est dans le fichier qui s'ouvre.
2. Laisser Minecraft ouvert, au menu principal ou dans un replay, et demander les plans à Claude.

Le serveur est éteint par défaut. Il n'écoute que cet ordinateur (port 47815), demande une clé, et n'ouvre que les replays de Flashback. Il ne quitte jamais une partie en cours. Les exports sont sans son, sauf si la case des **Réglages** est cochée.

## Studio photo

**F6** arrête le jeu autour de vous et ouvre le studio : la scène à gauche, les réglages à droite, l'image au milieu. L'onglet **Options** liste les gestes et les touches. Il faut Fabric API et Cobblemon ; Iris est facultatif, pour les rendus avec shader.

- **Ajouter** : joueurs (pseudo et skin au choix), Pokémon, mobs, blocs, objets, particules, constructions, images, modèles Blockbench.
- **Placer** : des flèches pour bouger, des anneaux pour tourner, un carré pour agrandir (touche **G** pour changer), sur les axes du monde ou du personnage, avec ou sans crans.
- **Poser** : chaque membre se tire à la souris, coudes et genoux compris, et sa largeur, sa longueur et son épaisseur se règlent. Il y a des poses prêtes et des poses gardées. Un Pokémon peut être figé à n'importe quel instant d'une attaque ou d'un cri.
- **Skin par lien** (onglet Qui) : collez un pseudo, l'adresse d'une image de skin, ou la page d'un skin sur NameMC. The Skindex refuse les téléchargements : prenez-y le fichier, puis glissez-le sur la fenêtre du jeu pendant que l'onglet Qui est ouvert. Le skin est gardé dans le dossier `skins`.
- **Vos objets** : une image `.png` ou un modèle Blockbench rangé dans le dossier `objets` se tient en main, se porte sur la tête ou se pose dans la scène. Une image prend l'épaisseur des objets du jeu ; un modèle au format Java garde les réglages de l'onglet Display de Blockbench. Une retouche du fichier se voit tout de suite.
- **Attitude d'un Pokémon** (onglet Poser) : marche, vol ou sommeil, et toutes les poses de son modèle, comme sa garde de combat.
- **Qui** : pseudo, skin, cape et vent dans la cape, élytres ouvertes, équipement avec ornements et teintures, arc plus ou moins tendu. N'importe quel personnage ou bloc peut changer de couleur, devenir transparent ou se réduire à une silhouette.
- **Foule** : une ligne, une grille, un cercle ou un groupe dispersé, qui mélange les personnages choisis. Skins, poses, tailles et regards au hasard ; chacun se pose sur le sol, jamais dans un mur, et seulement sur les blocs voulus. Tout reste réglable après coup.
- **Vues** : cadrages gardés, angle de vue, et les caméras dessinées dans la scène, qu'on déplace à la souris. Un moniteur dans le coin de l'écran montre une autre vue pendant qu'on arrange les personnages, et un écran posé dans le monde peut en montrer une autre, jusque dans la photo.
- **Monde** : heure, météo, direction du soleil et des ombres (aussi avec Complementary et les shaders du même genre), forme de la lune, nuages, étoiles, brouillard.
- **Règles du monde** (onglet Monde) : heure, météo, apparitions, feu, blocs cassés, inventaire. Un bouton les règle pour les photos, un autre remet celles d'avant. Seulement dans un monde ouvert par vous ; la question est posée une fois par monde.
- **Objets lâchés au sol** (onglet Monde) : sans flottement, sans rotation, impossibles à ramasser, sans gravité. Ces réglages restent actifs quand le studio est fermé.
- **Blocs fissurés** : un bloc ajouté (onglet Qui) ou le bloc visé dans le monde (onglet Monde), de 0 à 10. Le monde lui-même n'est jamais modifié.
- **Dossiers** : une pose ou une scène nommée `combat/coup de poing` se range dans le dossier `combat`.
- **Options** : toutes les touches du studio, la taille du menu, la couleur des boutons et celles des repères de sélection.
- **Photo** : jusqu'en 4K, une série pour chaque vue, heure et rendu cochés. Chaque série contient l'image entière, le décor seul, le sujet détouré, et au choix chaque personnage à part, la profondeur ou l'image sans ciel.
- **Clip sur fond transparent** (onglet Photo) : la scène s'anime pendant quelques secondes, avec ou sans tour complet, et sort en `.mov` ProRes 4444 à poser directement sur un montage. Il faut ffmpeg, sinon le clip sort en suite d'images PNG.
- **Reprendre ce moment** (onglet Scènes) : les joueurs, Pokémon et mobs autour de la caméra deviennent la scène, en pleine partie ou dans un replay Flashback en pause.
- **Aperçu taille YouTube** (onglet Vues) : la vue aux tailles où elle sera vue, sur l'accueil et dans les suggestions.

### Éclairer dans Blockbench

**Envoyer vers Blockbench**, dans l'onglet **Photo**, écrit la scène dans un fichier `.bbmodel` et l'ouvre : personnages dans leur pose, avec leurs images, et le décor autour jusqu'à la distance choisie. Chaque personnage est un groupe, chaque sorte de bloc une forme à part.

Avec l'extension gratuite [Lightflow](https://github.com/MidFord/lightflow-blockbench) (essayé avec la 0.2.0), le fichier contient aussi le soleil à l'heure de la scène, une lampe pour chacune des huit sources de lumière les plus proches, et les cadrages : celui de la photo et les vues gardées. Installer Lightflow avant d'ouvrir le fichier : sans elle, Blockbench change les lampes en petits cubes et ignore les cadrages.

### Dossiers

Tout est dans le dossier `photostudio` du jeu :

| Dossier | Contenu |
| --- | --- |
| `photos` | Les photos, un dossier par série |
| `clips` | Les clips sur fond transparent |
| `blockbench` | Les scènes envoyées à Blockbench |
| `scenes`, `personnages` | Ce que le studio garde |
| `modeles` | `.bbmodel`, ou `.geo.json` avec sa texture `.png` du même nom |
| `objets` | Objets à tenir ou à porter : `.png`, `.bbmodel`, ou `.geo.json` avec sa texture |
| `constructions` | `.schem`, `.litematic`, `.nbt` |
| `skins`, `capes` | Skins en 64x64 et capes en 64x32, au format `.png` |
| `images`, `guides` | Images à poser dans la scène, et gabarits de cadrage |

Un modèle, une construction ou une image se glisse aussi directement dans la fenêtre. Pendant que la fenêtre d'ajout montre les objets, le fichier lâché devient un objet.

## Le script OBS

Outils > Scripts > +, puis choisir les touches dans Paramètres > Raccourcis clavier, en cherchant « Temps forts ».
À la fin de l'enregistrement, deux fichiers sont à côté de la vidéo, qui n'est jamais coupée :

- `… - repères.xml` : à importer dans Premiere, la vidéo entière avec ses repères en couleur ;
- `… - repères.txt` : la même liste en texte, à lire ou à donner à une IA avec les rushs.

## Compiler

```
cd cobblemon && ./gradlew build   # Java 21
cd recent && ./gradlew build      # Java 25
cd photo && ./gradlew build       # Java 21
```

GitHub fait ces trois compilations et leurs tests à chaque envoi. Rien n'est fusionné tant que le contrôle `build` est rouge ou absent. Un passage qui échoue en moins de 30 secondes vient presque toujours du workflow lui-même : le réparer avant d'envoyer autre chose.
