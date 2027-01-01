# Liner Mod pour Android

Ajoute un écran « Vidéos » à l'APK de Liner, sans toucher à son code ni à ses échanges avec les serveurs.
Usage personnel uniquement : ne pas publier l'APK.

## Fabriquer

Dans Git Bash, avec un JDK 17 et Python :

```bash
android/build.sh chemin/vers/Liner.apk   # -> android/build/Liner-Mod.apk
```

Outils attendus dans `%LOCALAPPDATA%\Android\Sdk` : `platforms;android-35`, `build-tools;35.0.0` et
[apktool](https://github.com/iBotPeaches/Apktool/releases) dans `apktool/`.

La clé de signature est créée au premier lancement dans `android/.local/` (ignorée par git).
Sauvegarde ce dossier : sans elle, il faut désinstaller le mod, et perdre ses vidéos, pour installer la version suivante.

## Ce que fait le script

1. Compile `src/` en un second fichier dex (`classes2.dex`).
2. Renomme l'application en `com.hkamori.liner.mod` : elle s'installe à côté de l'officielle.
3. Déclare l'écran et le service de lecture dans le manifeste, puis signe.

Les vidéos sont copiées dans le stockage privé de l'application. Désinstaller l’application les supprime.
