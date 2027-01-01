# B-roll Studio

Des outils pour filmer des vidéos Minecraft et Cobblemon. Tout se passe côté joueur : rien à installer sur un serveur.

| Dossier | Contenu |
| --- | --- |
| `cobblemon/` | Le mod pour Minecraft 1.21.1, avec Cobblemon 1.7.3 ou plus, ou sans Cobblemon |
| `recent/` | Le mod pour Minecraft 26.3, sans Cobblemon |
| `common/` | Le moteur partagé par les deux : caméras, scènes, prises, tournage, menu |
| `photo/` | Studio photo, un mod à part pour les miniatures, Minecraft 1.21.1 et Cobblemon 1.7.3 ou plus |
| `obs/` | `temps-forts.lua`, le script OBS qui pose des repères nommés pour Premiere |

## Le mod

Il faut Fabric API et [ffmpeg](https://ffmpeg.org) (`winget install ffmpeg`).

- **B** ouvre le studio, et arrête une prise ou un tournage.
- **Avant de tourner** : ce qui manque pour filmer, d'un coup d'œil.
- **Parties** : le [résumé](#le-résumé-dune-partie) de chaque partie et ses plans à trier.
- **Tri** : [garder ou jeter](#trier-les-plans) les plans extérieurs, un par un.
- **Filmer** : un mouvement de caméra, un sujet, une durée, une vitesse. Chaque image est calculée une par une, donc la vidéo est fluide et le ralenti est un vrai ralenti, même si le jeu rame.
- **Scènes** : des séquences prêtes (boss, shiny, capture, duel, équipe, évolution, poursuite).
- **Prises** : jouez un rôle, un acteur rejoue vos gestes pendant que vous filmez.
- **Liste** : `brollstudio/liste-de-plans.txt`, une ligne par plan, tout est filmé à la suite.
- **Réglages** : jusqu'en 4K, sons dans un WAV à part, sauvages cachés, pseudos. C'est aussi là que se choisissent les repères et les plans.

Filmer, Scènes, Prises et Liste demandent d'être dans un monde. Le reste s'ouvre aussi depuis le menu principal.

Les vidéos vont dans `brollstudio/videos`.

### Acteurs

| Écrire | Résultat |
| --- | --- |
| `pokemon:charizard shiny=yes` | Un Pokémon, avec les options de Cobblemon |
| `mob:minecraft:warden` | Un mob |
| `player:Pseudo` | Un joueur avec le skin de ce pseudo |
| `player:Pseudo skin=fichier` | Ce pseudo avec `brollstudio/skins/fichier.png` (64x64) |

## Les repères

Pendant une partie, le mod marque tout seul les moments importants : shiny ou légendaire **vu par le joueur**, le même battu ou disparu sous ses yeux (« Perdu »), capture, évolution d'un Pokémon de l'équipe, combat important et chaque K.O. de ce combat, mort, chute de plus de 10 blocs, Ball ratée, monde neuf (« Nouvel essai »), dimension, succès, premier objet fabriqué, plateforme agrandie (9, 25, 50, 100 blocs puis tous les 100). Les [autres mods](#pour-les-autres-mods) peuvent annoncer les leurs. Chacun se coupe dans **Réglages**, **Repères**. Rien ne s'affiche à l'écran.

Le même repère, avec le même nom, est posé à deux endroits :

- **OBS**, si le script ci-dessous est installé. Le mod écrit chaque moment dans `%APPDATA%\brollstudio\reperes.txt`, que le script relit : rien à activer dans OBS. Au lancement du jeu, les repères des parties précédentes sont rangés dans `anciens-reperes`.
- **[Flashback](https://modrinth.com/mod/flashback)**, si une partie est en cours d'enregistrement (essayé avec 0.39.10 et 0.50.0).

| Touche | Dans la vidéo (OBS) | Dans le replay (Flashback) |
| --- | --- | --- |
| F8 | Garder 30 s avant et 30 s après | Repère « Temps fort » et plan extérieur |
| F9, puis F9 | Garder ce passage | Repères début et fin, et plan extérieur |
| F10, puis F10 | Jeter ce passage | Repères début et fin |

### Pour les autres mods

Un mod peut annoncer ses propres moments, par exemple une porte ouverte ou un gros gain, sans dépendre de celui-ci. Côté client, au moment où le joueur le voit :

```java
if (FabricLoader.getInstance().getObjectShare().get("brollstudio:moment") instanceof BiConsumer<?, ?> moment) {
    ((BiConsumer<String, Boolean>) moment).accept("Portail ouvert", true);
}
```

Le premier paramètre est le nom du repère, dans la langue du joueur. Le second vaut `true` pour un grand moment, qui a aussi ses plans extérieurs, et `false` pour un simple repère. Sans ce mod, il ne se passe rien. Rien n'est marqué dans un replay. Seulement dans la version 1.21.1.

### Les manches de jeu de meurtre

Avec [Wathe](https://modrinth.com/mod/wathe), le jeu de The Last Voyage of the Harpy Express, le mod marque aussi ce qui se passe dans chaque manche, pour tous les joueurs :

- le départ, avec le rôle de chacun, et la fin, avec le camp gagnant et les survivants ;
- chaque mort à sa seconde, même loin de la caméra, avec le rôle de la victime ;
- vos kills et votre mort, avec un plan extérieur ;
- les corps que vous trouvez, les tirs et les grenades qui n'ont tué personne, les coupures de courant, les joueurs en mode psychopathe, ceux qui changent de rôle ou reviennent à la vie.

**Rien ne se voit avant la fin de la manche**, car ces noms donneraient le coupable. Les repères attendent, le menu reste fermé, puis chacun est posé à l'heure où il s'est passé, dans OBS comme dans Flashback.

Le tueur et l'arme sont toujours donnés quand vous hébergez la partie. Invité chez quelqu'un d'autre, ils le sont seulement quand c'est sûr, par exemple un coup de feu près de vous ; sinon le repère dit seulement qui est mort. Les rôles ajoutés par d'autres mods sont reconnus, avec le nom que leur mod leur donne. Essayé avec Wathe 1.4.1.

Pendant un enregistrement, Flashback et la bibliothèque Cardinal Components lisaient le même message en même temps : le rôle, l'argent ou l'état de la manche pouvaient ne pas arriver jusqu'à l'écran. Le mod le corrige.

### Plans extérieurs

Pour chaque grand moment, le mod note pendant la partie la place libre autour du joueur. À l'ouverture du replay, chaque plan est déjà là : une scène Flashback par moment, avec ses points de caméra à déplacer, supprimer ou exporter. La caméra montre le joueur et ce qu'il regarde, sans traverser les murs. Elle se tourne vers un Pokémon juste avant qu'il apparaisse, pour qu'il soit en plein cadre dès la première image. Un plan effacé ne revient pas.

Un plan dure 6 secondes : 2 avant le moment, 4 après. Un combat est filmé en entier, et **F8** garde ses 30 secondes de chaque côté. Pour un shiny, un légendaire, une capture ou une évolution, un des deux plans tourne autour du Pokémon, en gros. Une capture se filme quand la Ball touche le Pokémon, pas quand elle a fini de remuer. Pour une chute, elle tombe avec le joueur, du bord jusqu'à l'impact.

**Réglages**, **Plans** choisit un ou deux préréglages par sorte de moment : suivi, orbite, approche, recul, épaule, visage, profil, plongée, tour de l'île, timelapse, combat, chute, chute vue d'oiseau. Chacun se règle (trajet, distance, hauteur, angle de vue, durée avant et après, vitesse, calme) et se copie sous un autre nom. Dans un replay, **Refaire** ajoute les plans avec les réglages actuels, sans toucher aux anciens.

- **Combat** : la caméra se place derrière l'épaule pendant le choix de l'attaque, se rapproche sur les gros coups et sur les K.O., et reste toujours du même côté des deux Pokémon. Un combat compte s'il oppose un dresseur ou un Pokémon rare, ou si un Pokémon du joueur tombe K.O.
- **Heure** : chaque plan peut avoir la sienne, par exemple un coucher de soleil, sans toucher au reste du replay.
- **Tout exporter** : dans un replay, tous ses plans sortent à la suite, en 4K à 60 images par seconde, dans un même dossier. Le fichier `plans.txt` donne l'heure réelle de chacun. Maintenir Échap arrête l'export et ceux qui attendent ; ce qui était déjà fait est gardé, sous un nom qui finit par `(coupe)`.
- **Shader des exports** : Complementary est mis juste avant un export en 4K, s'il est dans le dossier `shaderpacks`, puis le jeu retrouve son réglage, même après une coupure. On joue donc sans shader. **Réglages** permet d'en choisir un autre, ou « comme en jeu ». Il faut Iris.
- **Fichier Premiere** : une fois les plans exportés, `… - montage.xml` apparaît à côté de la vidéo d'OBS. Voir [Le script OBS](#le-script-obs).

Flashback ne connaît pas les Pokémon : dans un export, ils restaient invisibles à leur sortie de Ball, tournaient parfois le dos ou apparaissaient en double après un retour en arrière. Le mod corrige les trois. La direction n'est juste que dans les replays enregistrés avec la version 0.4.0 ou plus.

Pendant l'enregistrement, Flashback et Cobblemon lisaient le même Pokémon en même temps quand il rejoignait l'équipe ou le PC : il pouvait manquer dans l'équipe, et son évolution coupait alors la partie. Le mod le corrige aussi.

Flashback enregistre tout seul de l'entrée dans un monde jusqu'à la sortie. Cela se coupe dans **Réglages**.

### Avant de tourner

La page **Avant de tourner** vérifie que Flashback enregistrera la partie, qu'OBS est ouvert et enregistre, que le micro n'est pas coupé et a sa propre piste, et qu'il reste de la place pour la vidéo et pour les replays. L'état d'OBS et du micro vient du [script OBS](#le-script-obs), qui lit les réglages sans jamais les changer. Rien ne s'affiche pendant le jeu.

### Le résumé d'une partie

**Parties** liste les parties enregistrées, au menu principal ou dans le jeu, sans rien dire de ce qui s'y est passé. **Résumé** ouvre tous les moments dans l'ordre, ratés compris, avec l'heure de la vidéo d'OBS quand il y en a une, sinon celle du replay. Une étoile marque les plus gros : un clic la met ou la retire. Un clic sur un moment montre ses plans dans le tri.

Le même résumé, en texte, s'ajoute à la fin du fichier `… - repères.txt` à côté de la vidéo, et suit les étoiles pendant une semaine.

**Réactions** : si OBS enregistre le micro seul sur une piste, le mod l'écoute une fois la vidéo finie, au menu principal, et cherche les cris et les rires. Chacun est comparé à la voix habituelle de cet enregistrement. Ils entrent dans le résumé et dans le fichier de repères pour Premiere. Tout se passe sur l'ordinateur, et cela se coupe dans **Repères**. Sans piste à part, rien n'est cherché : le son du jeu passerait pour des cris.

### Trier les plans

L'onglet **Tri** montre les plans un par un, en boucle et en grand, avec le shader des exports. Seuls les « oui » sortent en 4K. Il s'ouvre aussi depuis le menu principal, avec la touche du mod ou le bouton « Trier mes plans ».

| Touche | Effet |
| --- | --- |
| Flèche droite | Oui |
| Flèche gauche | Non |
| Flèche bas | Plus tard : il revient à la fin |
| Flèche haut | Autre angle |
| Retour arrière | Annuler le dernier choix |

- **Aperçus** : au menu principal, après 3 minutes sans toucher la souris, le mod ouvre chaque partie pas encore préparée, enregistre une petite version de ses plans, puis revient au menu. **Tout préparer** le fait tout de suite, et **Préparer**, dans **Parties**, pour une seule. Dans un replay, le bouton commence par ce replay ; dans un monde, il attend le retour au menu. Maintenir Échap arrête tout jusqu'au prochain lancement. Rien ne sort en 4K sans être demandé.
- **Ratés** : un plan est mis de côté tout seul si son sujet est trop petit, coupé au bord ou caché, si le décor clignote en noir ou si l'image est noire. **Ratés** les montre avec la raison, et un « oui » récupère le plan. **Refusés** fait pareil pour les « non ».
- **Autre angle** : le même moment avec un autre préréglage. Les demandes s'accumulent pendant le tri, puis **Refaire les plans** rouvre la partie, les filme toutes et les montre à côté des premiers.
- **Trop sombre** : le plan est signalé, pas mis de côté. **Refaire de jour** demande le même, à la même place, en plein jour.
- **Goûts** : quand un moment a plusieurs plans, le genre que vous gardez le plus souvent passe en premier, et **Autre angle** le propose d'abord.
- **Exporter en 4K** : ouvre chaque partie l'une après l'autre et range ses vidéos dans `brollstudio/videos/<nom du replay>`. Il faut 20 Go libres.
- **Format** : 16:9, vertical (2160x3840, pour TikTok et Shorts) ou les deux. Le vertical n'est pas un recadrage : la caméra est placée de nouveau pour ce format. Il va dans le dossier `Vertical`, sans entrer dans le fichier Premiere.
- **Chrono** : le temps passé à préparer, trier et exporter s'affiche dans l'onglet, et reste dans `temps.txt` à côté des vidéos. Après un premier export, le mod estime la durée du suivant.

Les aperçus d'une partie triée s'effacent au bout d'une semaine, les choix restent.

### Brancher Claude

Le mod contient un petit serveur [MCP](https://modelcontextprotocol.io), pour que Claude Code prépare et exporte les plans : ouvrir un replay, lire ses moments, créer un plan, en regarder des images, l'exporter en aperçu ou en 4K à 60 images par seconde, changer de shader.

1. Dans **Réglages**, cocher **Connexion Claude**, puis cliquer sur **Brancher Claude** : la commande à lancer une seule fois est dans le fichier qui s'ouvre.
2. Laisser Minecraft ouvert, au menu principal ou dans un replay, et demander les plans à Claude.

Le serveur est éteint par défaut. Il n'écoute que cet ordinateur (port 47815), demande une clé, et n'ouvre que les replays de Flashback. Il ne quitte jamais une partie en cours. Les exports sont sans son, sauf si la case des **Réglages** est cochée.

## Studio photo

**F6** arrête le jeu autour de vous et ouvre le studio. Il faut Fabric API et Cobblemon ; Iris est facultatif, pour les rendus avec shader.

- **À gauche**, cinq onglets : Perso, Pose, Gardés, Monde, Caméra. Chaque rubrique se plie d'un clic.
- **Au milieu**, la scène : clic pour choisir, double clic pour poser, clic droit pour regarder autour.
- **À droite**, les versions de la scène (A, B, C…) et tous les personnages. En bas, les outils et le bouton **Photo**.
- **La roue dentée** ouvre les réglages : gestes, touches, taille et couleurs du menu.

### Perso

- **Qui** : joueurs (pseudo et skin au choix), Pokémon, mobs, blocs, objets, attaques, effets, Poké Balls, particules, constructions, images, modèles Blockbench. Un Pokémon a son sexe, sa forme et ses variantes ; il peut être figé à n'importe quel instant d'une attaque ou d'un cri. Ce que Cobblemon tire au sort d'habitude (taille, sexe, motif) reste fixe : une scène rouverte montre le même Pokémon, niveau 50 si rien n'est précisé. Une forme Méga ne se voit qu'avec un mod qui en apporte le modèle, comme Mega Showdown.
- **Skin** : collez un pseudo, l'adresse d'une image de skin, ou la page d'un skin sur NameMC. The Skindex refuse les téléchargements : prenez-y le fichier, puis glissez-le sur la fenêtre du jeu. Pour un Pokémon ou un mob, **Copier pour repeindre** range son image dans un dossier : chaque retouche se voit tout de suite.
- **Visage** d'un joueur : content, mort de rire, surpris, choqué, en colère, triste, apeuré, malin, ébahi, blasé ou taquin, chaque expression montrée sur son propre skin. Ensuite tout se règle un par un : forme et couleur des yeux, regard, qui peut suivre la caméra, paupières, clin d'œil, sourcils, bouche, dents, langue, larmes, joues rouges. Le dessin se place où sont les yeux et la bouche du skin, avec ses couleurs, sans modifier son fichier. **Trait fin** ou **Gros pixels**, et **Devant les cheveux, le masque** si la deuxième couche du skin cache les yeux.
- **Attaques** : celles de Cobblemon, avec ses vraies particules. Avec un ou deux personnages choisis, **+** puis **Attaques** en fait partir une du premier vers le second ; un joueur ou un mob peut en lancer aussi. **Au plus fort** l'arrête à l'instant où il y a le plus à voir ; l'instant, le hasard, la couleur, la transparence et la taille se règlent. Elle peut viser un personnage, la caméra ou un point libre. En photo, elle a son image à part, entière. Dans le fichier Photoshop, un masque cache ce qui passe derrière un personnage ; Maj + clic sur ce masque l'éteint, pour déplacer l'attaque ou le personnage.
- **Effets** : l'éclat d'un shiny, une sortie de Ball, une capture, un soin, une évolution, des confettis et dix autres, avec les vraies particules de Cobblemon, autour d'un personnage ou posés seuls. Un effet s'arrête à l'instant voulu et se règle comme une attaque. **Quantité** en met plus ou moins, pour les deux.
- **Poké Balls** : toutes celles de Cobblemon, fermées, ouvertes, lancées ou en plein mouvement, figées à l'instant voulu.
- **Compositions** : duel, trois choix, réaction devant un géant, face au géant, combat de dresseurs, course-poursuite, lancer de Ball, toute l'équipe. **+** puis **Compositions** en monte une devant vous, avec les personnages que vous aviez choisis s'il y en a, et place la caméra. Essayez-en plusieurs à la suite : chacune prend la place de la précédente. Les personnages que vous aviez déjà réglés sont cachés, pas effacés : un clic droit sur leur icône, à droite, les remontre. Sans **Cacher les autres persos**, tout le monde reste à l'image. Les joueurs gardent le visage de leur skin ; **Avec les expressions** leur donne celle qui va avec la scène. **Garder sa taille si je le remplace** donne au nouveau personnage la place de l'ancien : un petit Pokémon grandit, un géant rétrécit.
- **Équipement** : armure avec ornements et teintures, objets en main, élytres, cape, arc plus ou moins tendu. Tout se met aussi sur un Pokémon : le studio choisit les membres, et vous pouvez en désigner d'autres. Chaque pièce se déplace et s'agrandit dans l'onglet Pose. Un Pokémon sans pattes n'a pas de bottes.
- **Placer** : position, direction, taille, largeur, hauteur et épaisseur. Des flèches pour bouger, des anneaux pour tourner, un carré pour agrandir (touche **G** pour changer), avec ou sans crans. Avec plusieurs personnages choisis, **Se regarder** les tourne les uns vers les autres, en entier ou juste la tête.
- **Apparence** : contour lumineux, couleur, transparence, silhouette, reflet d'objet enchanté, feu, ombre, nom affiché.
- **Foule** : une ligne, une grille, un cercle ou un groupe dispersé, qui mélange les personnages choisis. Chacun se pose sur le sol, jamais dans un mur. Tout reste réglable après coup.

### Pose

Chaque membre se tire à la souris, coudes et genoux compris, se tourne, se déplace, s'agrandit ou se cache. Il y a des poses prêtes et des poses gardées ; une pose nommée `combat/coup de poing` se range dans le dossier `combat`.

**Toute la chaîne** : tirez le bout d'une queue, d'un cou ou d'un serpent, et tout ce qui le porte plie avec lui. Les barres et les anneaux de rotation le courbent alors en entier. Maj en tirant fait la même chose sans cocher la case. Le nombre de membres qui plient se règle.

### Gardés

Les personnages, les scènes, les temps forts de vos parties filmées et les photos, chacun avec son image.

- **Temps forts** : une scène prête par moment fort filmé avec Flashback. Le mod B-roll les note tout seul (shiny, légendaire, capture, Ball ratée, combat, K.O., mort, chute, changement de dimension) et les repères posés à la main dans Flashback comptent aussi. Un clic ouvre le replay à cet instant : ceux qui comptent sont déjà des personnages réglables, dans leur pose, avec leur équipement, et la caméra les cadre de face. **1 s avant** et **1 s après** changent l'instant, **Autre angle** essaie une autre vue, **Montrer aussi les autres** ajoute ceux qui passaient par là. Ce que vous changez est gardé avec le temps fort ; **Repartir du replay** refait la scène comme elle a été filmée, et Annuler ramène la vôtre.
  - Chacun est remis à la place et dans le sens que Flashback a notés en filmant : après un saut, un replay en laisse certains là où ils sont apparus. Une capture s'ouvre quand la Ball arrive sur le Pokémon ; cette Ball est dans la scène, lancée, ouverte ou en train de remuer selon l'instant.
  - La liste s'ouvre aussi depuis le menu principal, avec **F6**, sans entrer dans un monde.
  - Elle réunit les parties de tous vos profils Modrinth et Lunar. Une partie ne s'ouvre que dans un profil qui a les mêmes mods de contenu : sinon, la liste dit ce qui manque.
  - Si ce profil a des mods en plus de ceux du tournage, comme Axiom ou Easy NPC, le studio remet les objets et les blocs à leur place le temps du replay. Sans cela, un objet en remplacerait un autre.
- **Scènes** : un clic en remonte une, avec son cadrage et sa lumière. **Reprendre ce moment** transforme les joueurs, Pokémon et mobs autour de la caméra en scène, en pleine partie ou dans un replay Flashback en pause.
- **Photos** : toutes celles déjà prises, la dernière en premier. Un clic en ouvre une en grand, avec chacune de ses images. **Reprendre la scène** la remonte telle qu'elle était au moment de la photo, pour changer un détail et la refaire ; **La remonter ici** la pose devant vous, ailleurs dans le monde. **Ouvrir dans Photoshop** ouvre son fichier `.psd`.
- **Comparer** : jusqu'à six images côte à côte, à la taille exacte où YouTube les montre, sur l'accueil et dans les suggestions, avec la durée dans le coin, le titre de la vidéo et le fond clair ou sombre du site. Dans l'album, le petit carré en haut d'une photo la met dans la comparaison.
- **Rien à enregistrer** : la scène en cours est gardée toute seule, toutes les dix secondes et avant chaque photo. Si le jeu se ferme d'un coup, le studio propose de la remonter à la prochaine ouverture. En attendant votre réponse, elle est rangée avec les scènes gardées.

### Monde

- **Ciel et lumière** : heure, météo, pluie inclinée, direction du soleil et des ombres (aussi avec Complementary et les shaders du même genre), taille du soleil et de la lune, nuages, étoiles, brouillard. Un shader garde souvent son propre soleil et ses propres nuages. Distant Horizons a aussi les siens : dès que vous réglez les nuages, ceux du jeu les remplacent, le temps du studio.
- **La lumière vient de** : derrière, à gauche, à droite ou devant, vu de la photo, au coucher, le matin, à midi ou la nuit. **Suit la caméra** garde cet éclairage quand la vue change. Les ombres au sol ne bougent qu'avec un shader.
- **Règles du monde** : un bouton les règle pour les photos, un autre remet celles d'avant. Seulement dans un monde ouvert par vous.
- **Objets lâchés au sol** : sans flottement, sans rotation, impossibles à ramasser. Ces réglages restent actifs quand le studio est fermé.
- **Blocs du monde** : fissures de 0 à 10, copie d'un morceau du décor. Le monde lui-même n'est jamais modifié.

### Caméra

- **Toute la photo à côté du menu** (touche **U**, ou le bouton en bas) : la photo se montre entière entre les panneaux, exactement comme elle sortira. Tout s'y attrape à la souris comme avant. **Tab** cache le menu et la rend à toute la fenêtre.
- **Cadrer** (touche **F**) : la caméra se place pour que les personnages choisis remplissent la photo, de face, de profil, de dos ou de trois quarts, d'en bas ou d'en haut. Sa place (gauche, milieu, droite) et la marge autour se règlent, et un bouton revient à la vue d'avant.
- **Vues gardées** sur les touches 1 à 9, angle de vue, règle des tiers, aperçu à la taille où YouTube affichera la miniature. Un moniteur montre une autre vue dans un coin, et un écran posé dans le monde peut en montrer une, jusque dans la photo.
- **Photo** : jusqu'en 4K. **Série de photos** en prend une par vue, version, heure, lumière et rendu cochés, avec l'image entière, le décor seul, le sujet détouré, et au choix chaque personnage à part, son **ombre au sol** sur fond transparent, la **lueur des attaques**, la profondeur ou l'image sans ciel. Une image vide n'est pas gardée : personnage hors du cadre, ou ombre cachée par l'herbe. Sans personnage, la photo est celle du ciel ou du décor. Le rendu est celui de l'écran, shader compris ; on peut en cocher d'autres, avec ou sans shader. Le dossier porte la date et le nom de la scène ; la **dernière photo** reste affichée en bas de l'onglet.
- **Fichier Photoshop** : en plus des images PNG, ou à leur place, chaque photo donne un fichier `.psd` où tout est déjà empilé : le décor, les ombres, puis chaque personnage, le plus proche au-dessus. Les images qui feraient double emploi y sont aussi, mais éteintes. Avec un shader, la lumière que les attaques répandent autour d'elles est un calque à part, tout en haut, qui s'ajoute au reste : son opacité la baisse.
- **Lumières** : la même photo, sans que rien ne bouge, avec le soleil devant, à gauche, à droite ou derrière. Dans le fichier Photoshop, chaque élément devient un dossier avec un calque par lumière. Seule la première est allumée ; allumer l'œil d'une autre l'ajoute, comme une lampe, et un masque la garde là où on la veut. Avec un shader, au coucher du soleil, on garde ainsi des visages éclairés devant un ciel en contre-jour.
- **Clip sur fond transparent** : la scène s'anime pendant quelques secondes, avec ou sans tour complet, et sort en `.mov` ProRes 4444 à poser directement sur un montage. Il faut ffmpeg, sinon le clip sort en suite d'images PNG.

### Versions

**+** en haut à droite copie la scène dans une version B, avec ses propres réglages. Le cadrage reste le même d'une version à l'autre, pour les comparer ; décocher **Le cadrage** dans la fenêtre des versions donne le sien à chacune.

**Comparer les versions**, dans la même fenêtre, les photographie en petit et les met côte à côte à la taille de YouTube. **Garder celle-ci** ouvre la version choisie.

### Éclairer dans Blockbench

**Envoyer vers Blockbench**, dans l'onglet **Caméra**, écrit la scène dans un fichier `.bbmodel` et l'ouvre : personnages dans leur pose, avec leurs images, et le décor autour jusqu'à la distance choisie. Chaque personnage est un groupe, chaque sorte de bloc une forme à part.

Avec l'extension gratuite [Lightflow](https://github.com/MidFord/lightflow-blockbench) (essayé avec la 0.2.0), le fichier contient aussi le soleil à l'heure de la scène, une lampe pour chacune des huit sources de lumière les plus proches, et les cadrages : celui de la photo et les vues gardées. Installer Lightflow avant d'ouvrir le fichier : sans elle, Blockbench change les lampes en petits cubes et ignore les cadrages.

### Dossiers

Tout est dans le dossier `photostudio` du jeu :

| Dossier | Contenu |
| --- | --- |
| `photos` | Les photos, un dossier par série |
| `clips` | Les clips sur fond transparent |
| `blockbench` | Les scènes envoyées à Blockbench |
| `scenes`, `personnages` | Ce que le studio garde |
| `apercus` | Les petites images des listes ; effacées, le studio les refait |
| `modeles` | `.bbmodel`, ou `.geo.json` avec sa texture `.png` du même nom |
| `objets` | Objets à tenir ou à porter : `.png`, `.bbmodel`, ou `.geo.json` avec sa texture |
| `constructions` | `.schem`, `.litematic`, `.nbt` |
| `skins`, `capes` | Skins en 64x64 et capes en 64x32, au format `.png` |
| `textures` | Images de Pokémon et de mobs à repeindre |
| `images`, `guides` | Images à poser dans la scène, et gabarits de cadrage |

Un modèle, une construction ou une image se glisse aussi directement dans la fenêtre. Pendant que la fenêtre d'ajout montre les objets, le fichier lâché devient un objet.

## Le script OBS

Outils > Scripts > +, puis choisir les touches dans Paramètres > Raccourcis clavier, en cherchant « Temps forts ».
À la fin de l'enregistrement, deux fichiers sont à côté de la vidéo, qui n'est jamais coupée :

- `… - repères.xml` : à importer dans Premiere, la vidéo entière avec ses repères en couleur ;
- `… - repères.txt` : la même liste en texte, à lire ou à donner à une IA avec les rushs.

Avec le mod B-roll, un troisième fichier arrive quand les plans du replay sont exportés :

- `… - montage.xml` : à importer dans Premiere à la place du premier (Fichier > Importer). Les vidéos sont rangées dans deux dossiers, **Rushs** et **Plans**. Le rush entier est sur la piste 1 avec ses repères, et chaque plan est déjà posé au-dessus, sur la piste 2, à la seconde où il s'est passé. Deux plans du même moment se mettent l'un au-dessus de l'autre.

Pour les [réactions](#le-résumé-dune-partie), le micro doit être seul sur une piste enregistrée : dans **Propriétés audio avancées**, une piste cochée pour le micro et pour aucune autre source, puis la même piste cochée dans Paramètres > Sortie > Enregistrement.

Rien n'est choisi à votre place : un plan qui ne plaît pas se supprime, et le rush entier est dessous. Les pauses d'OBS et du jeu sont prises en compte : un plan qui en traverse une est posé en plusieurs morceaux, chacun à son heure. Il faut le script de cette version et une partie enregistrée avec lui, au moins un repère dans la vidéo, et des plans sortis par **Tout exporter**, l'export automatique ou Claude : un export lancé à la main dans Flashback n'est pas repris.

## Compiler

```
cd cobblemon && ./gradlew build   # Java 21
cd recent && ./gradlew build      # Java 25
cd photo && ./gradlew build       # Java 21
```

GitHub fait ces trois compilations et leurs tests à chaque envoi. Pour les deux mods Cobblemon, il vérifie aussi que la plus ancienne version acceptée, la 1.7.3, contient tout ce qu'ils appellent : une méthode absente fermerait le jeu en pleine partie. Rien n'est fusionné tant que le contrôle `build` est rouge ou absent. Un passage qui échoue en moins de 30 secondes vient presque toujours du workflow lui-même : le réparer avant d'envoyer autre chose.
