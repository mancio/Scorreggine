# Rilasci e scheda Google Play

Stessa pipeline di Segnapunti: GitHub Actions si autentica su Google senza chiavi JSON (WIF/OIDC).

## Tag

| Tag | Destinazione | Avvio |
| --- | --- | --- |
| v1.0.0-alpha.1 | Test interno | Push del tag |
| v1.0.0-beta.1 | Test chiuso (`alpha`) | Push del tag |
| v1.0.0-rc.1 | Test aperto (`beta`) | Push del tag |
| v1.0.0 | Produzione (100%) | Il push esegue solo i test; poi avvio manuale sul tag con conferma |

Il tag deve puntare a un commit di `main`. PR, push e tag eseguono test Python, build, lint e prova su emulatore. Il versionCode si calcola interrogando Play.

## Configurazione iniziale

1. In Google Cloud Shell, con il progetto di Segnapunti:

   ```bash
   gh auth login
   git clone https://github.com/mancio/Scorreggine && cd Scorreggine
   bash scripts/setup_release.sh
   ```

   Crea chiave di caricamento, service account, secret e variabili GitHub. Salva una copia della cartella `~/scorreggine-upload-key`.
2. In Play Console crea l'app **Scorreggine** (`net.manciotech.scorreggine`). In AdMob crea l'app Android e un'unità banner e una interstitial, poi configura **Privacy e messaggi**.
3. Gli ID AdMob e la chiave RSA pubblica di Play sono già nel workflow: sono valori pubblici, inclusi nell'app. Per cambiarli senza toccare il codice usa le variabili `ADMOB_APP_ID`, `ADMOB_BANNER_ID`, `ADMOB_INTERSTITIAL_ID` e `PLAY_PUBLIC_KEY`.
4. Invia il tag `v1.0.0-alpha.1`. Con `PLAY_FIRST_RELEASE=true` il workflow non contatta Google e lascia l'AAB firmato nell'artefatto `scorreggine-first-release`: caricalo a mano nel test interno, perché Play vuole il primo bundle dalla Console.
5. Elimina `PLAY_FIRST_RELEASE`. Finché l'app è in bozza, imposta `PLAY_RELEASE_STATUS=draft`: i rilasci arrivano come bozza da confermare in Console. Dopo la prima pubblicazione elimina anche questa.
6. In Utenti e autorizzazioni invita i tre service account, solo per Scorreggine: `test` può pubblicare nelle tracce di test, `production` in produzione, `store` può gestire la presenza nello store.
7. Avvia **Google Play store listing** in modalità `prices`: crea e attiva `remove_ads_forever` e `remove_ads_monthly` (piano base `monthly`) con i prezzi per paese di `store/prices.json`. Rilancialo dopo ogni modifica ai prezzi.

Variabili facoltative: `PLAY_VERSION_CODE_FLOOR`, `PLAY_CLOSED_TRACK`, `PLAY_OPEN_TRACK`, `PLAY_INTERNAL_TRACK`.

## Scheda dello store

Il workflow manuale **Google Play store listing** usa `store/listings.json` (otto lingue) e le immagini in `store/source`:

- `preview`: anteprima scaricabile, senza credenziali.
- `inspect`: legge la scheda attuale.
- `publish`: salva testi e immagini senza inviarli a revisione.
- `publish-and-submit`: invia a revisione **tutte** le modifiche in sospeso.

Per rifare gli screenshot, invia un commit sul ramo `store-screenshots`: l'emulatore cattura l'app e salva le immagini sullo stesso ramo.
