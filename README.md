# LVideo-Compat

**Mod personnel qui ajoute la lecture de vidéos locales à [Liner](https://github.com/tryliner/desktop), sur Windows et Android.**

Ce dépôt ne contient que le mod : un patch, un écran Android et les scripts qui les appliquent. Liner n'est pas inclus.

[Fonctions](#fonctions) · [Windows](#windows) · [Android](#android) · [Fonctionnement](#fonctionnement) · [Licence](#licence-de-liner)

> [!IMPORTANT]
> Projet non officiel, sans lien avec l'équipe de Liner. La licence de Liner autorise la modification pour un usage personnel, mais interdit de diffuser une version modifiée. Ne publie ni l'installateur ni l'APK produits.

## Fonctions

| | Windows | Android |
|---|---|---|
| Version de Liner | 2.3.0 | 0.1.0 |
| Où sont les vidéos | Dans « Sur cet appareil » | Écran séparé, avec sa propre icône « Vidéos » |
| Formats | `mp4`, `m4v`, `mov`, `webm` | Ceux que le téléphone sait lire |
| Miniatures | Oui | Oui |
| Vidéo en fond, flou réglable | Oui | Non |
| Son écran éteint | Sans objet | Oui, avec contrôles dans la notification |
| État | Testé | **Pas encore testé sur un téléphone** |

Les vidéos sont copiées sur l'appareil, et les originaux ne sont pas modifiés. Certains codecs, comme HEVC, peuvent n'avoir que le son.

## Windows

Prérequis : Git Bash, Node.js 22 ou plus, pnpm.

```bash
desktop/build.sh
```

Le script télécharge Liner 2.3.0 depuis son dépôt officiel, applique le patch et crée l'installateur :

```text
desktop/build/liner/release/Liner-Setup-2.3.0.exe
```

Ferme Liner, puis lance l'installateur. Il remplace la version officielle et garde le compte et les fichiers importés. Les mises à jour automatiques sont coupées, car elles effaceraient le mod.

Pour régler le flou, passe la souris sur la vidéo : le curseur apparaît en bas à gauche.

## Android

Prérequis : Git Bash, un JDK 17, Python, et dans `%LOCALAPPDATA%\Android\Sdk` :

- `platforms;android-35` et `build-tools;35.0.0`
- le fichier `.jar` d'[apktool](https://github.com/iBotPeaches/Apktool/releases), dans un dossier `apktool`

```bash
android/build.sh chemin/vers/Liner.apk
```

Copie ensuite `android/build/Liner-Mod.apk` sur le téléphone et installe-le. « Liner Mod » s'ajoute à côté du Liner officiel, avec une seconde icône « Vidéos ».

> [!WARNING]
> La clé de signature est créée au premier lancement dans `android/.local/`, ignoré par git. Sauvegarde ce dossier : sans lui, il faut désinstaller Liner Mod, et perdre les vidéos importées, avant d'installer une nouvelle version.

## Fonctionnement

| Élément | Rôle |
|---|---|
| `desktop/liner-2.3.0.patch` | Import, miniatures, fond vidéo, curseur de flou, coupure des mises à jour |
| `desktop/build.sh` | Télécharge Liner, applique le patch, construit l'installateur |
| `android/src/` | Écran « Vidéos » et service de lecture, en Java |
| `android/patch_manifest.py` | Renomme l'app en `com.hkamori.liner.mod` et déclare l'écran |
| `android/build.sh` | Compile, assemble et signe l'APK |

Sur Android, le code de Liner n'est pas modifié : l'écran vidéo est ajouté dans un fichier séparé, `classes2.dex`. Le mod ne change ni la connexion au compte ni les échanges avec les serveurs de Liner.

Le patch vise précisément la version 2.3.0 : pour une autre version, il faudra sans doute l'adapter.

## Licence de Liner

Le patch contient des extraits du code de Liner, soumis à [sa licence](https://github.com/tryliner/desktop/blob/main/LICENSE). Garde ce dépôt privé.
