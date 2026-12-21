# Alerte Géo, application secouriste

Application Android des secouristes du système d'alerte d'urgence **Alerte Géo**, pensé pour
Lubumbashi (RD Congo).

Quand un citoyen déclenche un SOS, le serveur propose l'alerte au secouriste disponible le
plus proche. Le secouriste l'accepte ou la décline (elle part alors vers un autre), se rend
sur place en suivant l'itinéraire, puis clôture l'intervention avec un rapport.

Le serveur et la présentation complète du projet (problème, mesures, limites) sont dans le
dépôt [alerte-geo-serveur](https://github.com/davidfabkj12/alerte-geo-serveur). L'application des citoyens est
dans [alerte-geo-citoyen](https://github.com/davidfabkj12/alerte-geo-citoyen).

## Fonctionnalités

- **Nouvelle alerte** : bannière avec accepter / décliner. Sans réponse au bout de 45 s,
  l'alerte part vers un autre secouriste.
- **Détail de l'intervention** : carte (osmdroid, OpenStreetMap), position de la victime et
  itinéraire.
- **Clôture avec rapport** : compte rendu écrit et PDF joint si besoin.
- **En service / hors service** : tant que le secouriste est en service, un service de
  premier plan garde MQTT et le GPS actifs, même écran éteint.
- **Guidage batterie** : l'application explique comment retirer les restrictions de
  batterie, y compris le « démarrage automatique » des téléphones Tecno, Infinix, itel et
  Xiaomi, qui bloquent sinon les alertes en arrière-plan.
- **Profil** : organisation de rattachement, disponibilité, historique des interventions.

## Choix techniques

- Kotlin, View Binding. Android 7.0 (API 24) minimum.
- Retrofit pour l'API REST. Eclipse Paho `MqttAsyncClient` pour MQTT (`MqttAndroidClient`
  plante sur Android 12 et plus). Abonnement à `notifications/secouriste/{id}` en QoS 1,
  avec session persistante : une alerte envoyée pendant une coupure arrive à la reconnexion.
- Reconnexion MQTT immédiate au retour du réseau, sans attendre le délai de Paho.
- Jeton de session dans `EncryptedSharedPreferences`, exclu des sauvegardes Android.

## Lancer l'application

1. Démarrez le serveur (voir le dépôt [alerte-geo-serveur](https://github.com/davidfabkj12/alerte-geo-serveur)).
2. Dans `local.properties` (jamais versionné), indiquez où joindre le serveur :

   ```properties
   # Émulateur : 10.0.2.2 désigne le PC. Téléphone : l'IP WiFi du PC.
   apiHost=10.0.2.2
   apiPort=3000
   mqttPort=1883
   ```

3. Lancez `./gradlew installDebug`, ou ouvrez le projet dans Android Studio.

Pour une version **release**, renseignez `releaseApiBaseUrl=https://VOTRE_DOMAINE/api/` et
`releaseMqttUrl=wss://VOTRE_DOMAINE/mqtt`, sans quoi le build échoue. Le trafic non chiffré
n'est autorisé qu'en debug.

Un compte secouriste est créé par une organisation de secours (espace organisation du
serveur), pas depuis l'application.

## Tests

```bash
./verifier.sh
```

Lance les tests unitaires et construit l'APK de debug. Avec
`git config core.hooksPath .githooks`, il tourne automatiquement avant chaque `git push`.

## État du projet

C'est un **prototype**, né d'un mémoire de licence (Université Nouveaux Horizons,
Lubumbashi, 2026). Il n'a **jamais été testé sur le réseau mobile congolais** ni dans une
vraie urgence. Avant toute mise en service, lisez
[l'audit de sécurité](https://github.com/davidfabkj12/alerte-geo-citoyen/blob/master/AUDIT.md). Pour
signaler une faille : [SECURITY.md](SECURITY.md).

La présentation complète et la note sur la méthode de travail sont dans le
[README du serveur](https://github.com/davidfabkj12/alerte-geo-serveur#readme).

## Outils d'IA

Par honnêteté scientifique : des outils d'IA, Claude Code (Anthropic) et Codex (OpenAI), ont
aidé à écrire une partie du code, des tests et de la documentation de cette application, à
chercher des défauts, à lancer des essais sur émulateur et à rédiger des messages de commit et
des descriptions de PR. Les commits ne le signalent pas un par un. Je décide des changements,
je fusionne moi-même les PR et je réponds de l'ensemble. Le détail est dans la
[note sur la méthode](https://github.com/davidfabkj12/alerte-geo-serveur#readme) du serveur.

## Licence

[GNU AGPL v3](LICENSE). Le nom « Alerte Géo » et le logo ne sont pas couverts par la
licence : une version modifiée doit porter un autre nom.

© 2026 David Fabrizi
