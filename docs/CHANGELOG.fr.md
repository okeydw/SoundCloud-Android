## [0.5.0] Ton bilan de l’année

[Русский](../CHANGELOG.md) · [English](CHANGELOG.en.md) · [Беларуская](CHANGELOG.be.md) · [Deutsch](CHANGELOG.de.md) · [Español](CHANGELOG.es.md) · Français · [Türkçe](CHANGELOG.tr.md) · [한국어](CHANGELOG.ko.md) · [中文](CHANGELOG.zh.md)

À partir de 20 écoutes dans l’année, ton bilan s’affiche à la première ouverture de l’appli en décembre. Tu peux le revoir dans les statistiques, au-dessus du sélecteur de période.

### Bibliothèque

- Ta photo de profil reste visible hors ligne, même après un redémarrage. L’appli vérifie si elle a changé au retour de la connexion.
- Les nouveaux titres aimés apparaissent en haut. Un titre aimé ou téléchargé, ou un redémarrage de l’appli, pouvait masquer les anciens favoris. Ce problème est corrigé.

### SoundCloud Core

Les requêtes API utilisent désormais les crates Rust de SoundCloud Core. Le passage automatique d’un relais à un autre fonctionne à nouveau.

### Lecture

Le lecteur choisit le morceau HLS complet quand il est disponible. Auparavant, il pouvait lancer l’extrait.

Versions précédentes · [Русский](../CHANGELOG.md) · [English](CHANGELOG.en.md)
