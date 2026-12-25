# Scorreggine

App Android con 14 scorregge che portano nomi di persona, una a caso e **Il nonno**: 50 scorregge di fila. **Esci** le zittisce tutte all'istante e chiude l'app. **Smetti di scorreggiare**, invece, non smette.

- 86 opzioni linguistiche. I nomi delle scorregge non si traducono.
- Suoni originali, generati da [scripts/make_sounds.py](scripts/make_sounds.py) senza registrazioni di terzi. Funzionano offline.
- Banner AdMob e annuncio a schermo intero, con consenso, rimovibili con acquisto permanente o abbonamento mensile. Solo annunci adatti a tutti (classificazione G).
- L'annuncio a schermo intero compare quando i suoni sono finiti da soli, dopo almeno 8 scorregge e al massimo una volta ogni 5 minuti. Mai all'apertura, durante un suono o premendo **Esci**.
- [Informativa sulla privacy](https://manciotech.net/apps/scorreggine/privacy)

## Sviluppo

Servono JDK 17, Android SDK 36 e Build Tools 35.0.0.

```bash
./gradlew assembleDebug             # APK con annunci di prova
./gradlew connectedDebugAndroidTest # prova su emulatore
python3 scripts/make_sounds.py      # rigenera i suoni (numpy, scipy, ffmpeg)
```

Per compilare una release in locale aggiungi a `~/.gradle/gradle.properties`: `scorreggineAdmobAppId`, `scorreggineAdmobBannerId`, `scorreggineAdmobInterstitialId` e `scorregginePlayPublicKey`.

I rilasci partono dai tag: vedi [docs/play-release.md](docs/play-release.md).
