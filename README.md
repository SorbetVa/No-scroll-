# NoScroll

**[⬇ Télécharger pour Android (bêta)](https://github.com/SorbetVa/No-scroll-/releases/download/beta/NoScroll.apk)** · [☕ Offrir un café](https://paypal.me/SorbetVa3)

Bloque les flux de vidéos courtes d'Instagram, TikTok, YouTube et Facebook (Android). Gratuit, sans pub, sans collecte de données.

| | Android | iPhone |
|---|---|---|
| Reels / Shorts / flux TikTok dans l'appli | oui, par un voile sur la vidéo | impossible (Apple) |
| Vidéos reçues en message (Instagram, TikTok) | au choix | au choix, dans Safari |
| Reels / Shorts / TikTok sur le web | non | oui, extension Safari |
| Application entière | non | oui, Temps d'écran |

Limites Android : un Short ou un reel ouvert depuis une autre appli (WhatsApp...) est traité comme le flux et bloqué.
TikTok est reconnu par la structure de l'écran, plus fragile que les identifiants utilisés ailleurs.

## Code

- `android/app/src/main/java/app/noscroll/core/` : détection et décision, sans dépendance Android, testées.
- `android/.../service/` : service d'accessibilité et voile.
- `ios/App/` : appli iPhone ; `ios/Extension/web/` : extension Safari. Projet Xcode généré par `xcodegen generate`.

Si un blocage cesse de marcher après une mise à jour d'Instagram ou YouTube : ouvrir l'écran concerné, lancer
`adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml`, et mettre à jour les identifiants de `Detector.kt`.
Ce fichier contient le texte affiché à l'écran, ne pas le publier.

## Compiler

Android (JDK 17 et SDK Android) : `cd android && ./gradlew testDebugUnitTest assembleDebug`
iPhone (Mac) : `cd ios && xcodegen generate && open NoScroll.xcodeproj`
Le workflow GitHub Actions compile les deux et fournit l'APK de test.

Sur Android 13+, un APK installé hors Play Store exige d'autoriser les « paramètres restreints » dans la fiche de l'appli avant d'activer l'accessibilité.

## Publier

Avant tout : choisir un nom libre et des identifiants définitifs (`applicationId`, `PRODUCT_BUNDLE_IDENTIFIER`),
compléter `docs/privacy.html` et l'héberger, renseigner `noscroll.coffeeUrl` et `noscroll.privacyUrl` dans `android/gradle.properties`.

**Google Play**
1. Compte développeur payant, vérification d'identité. Les comptes personnels récents peuvent devoir passer par un test fermé.
2. Créer une clé d'upload (`keytool`), renseigner les variables `NOSCROLL_*` de `app/build.gradle.kts`, puis `./gradlew bundleRelease`.
3. Déclaration Accessibilité dans la Play Console, avec une vidéo de l'écran d'information, de l'accord et du blocage.
4. Formulaire « Sécurité des données » : aucune donnée collectée.
5. Café : Google dispense de sa facturation les pourboires reversés à 100 % qui ne débloquent rien. L'application de cette règle à un lien externe n'est pas écrite noir sur blanc : demander au support en cas de doute.

**App Store**
1. Compte Apple Developer payant.
2. Demander tôt à Apple l'autorisation Family Controls (distribution), l'attente peut être longue.
3. Créer l'achat intégré consommable `app.noscroll.ios.coffee`. Un lien PayPal ou Patreon dans l'appli risque le refus (règle 3.1.1).
4. Tester via TestFlight, puis soumettre.

## Sans Mac ni compte Apple : script Safari

`docs/noscroll.user.js` s'installe dans Safari avec une appli de scripts utilisateur. Réglages en tête de fichier.
Il est généré par `node ios/userscript/build.js` à partir de l'extension.

## Licence

GPL-3.0-or-later. Voir `LICENSE`.
