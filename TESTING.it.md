# HA Frame – Guida per i beta tester

🇬🇧 [English version](TESTING.md)

Grazie per aiutarci a provare **HA Frame**! Trasforma un tablet Android in una **cornice digitale** che con
un tocco apre la dashboard di **Home Assistant**.

> HA Frame è un progetto personale, non affiliato al progetto Home Assistant.
> Tutto resta nella tua rete: niente cloud, niente account, niente tracciamento.

![Panoramica](docs/screenshots/01_overview.png)

## Cosa serve

- Un tablet Android con **Android 6.0 o successivo** (dovrebbe funzionare anche sui telefoni, ma è pensata per i tablet)
- Un server Home Assistant nella stessa rete (la cornice funziona anche senza)
- Qualche minuto per provarla e dirci cosa ne pensi

## 1. Installazione

1. **Dal tablet** apri questa pagina e scarica l'ultimo APK:
   **➡️ [Ultima versione](https://github.com/MatCive/ha-frame/releases/latest)** → `HAFrame-x.y.z.apk`
2. Apri il file scaricato. Android chiederà di consentire l'installazione da questa fonte:
   - **Android 6–7**: *Impostazioni → Sicurezza → Origini sconosciute* → attiva
   - **Android 8 e successivi**: consenti *Installa app sconosciute* al browser (o al gestore file) quando richiesto
3. Tocca **Installa**.

> Usi già Fully Kiosk, Kiosk Browser o simili come schermata Home? Nessun problema: HA Frame può aprire
> la dashboard con loro (*Impostazioni → Home Assistant → Al tocco apri con*).

## 2. Prima configurazione (2 minuti)

1. Apri **HA Frame**. La configurazione guidata cerca Home Assistant nella rete: sceglilo dall'elenco,
   oppure scrivi l'indirizzo (basta l'IP, es. `192.168.1.10`) e tocca **Prova connessione**.
2. Il passo 2 mostra un **QR code** e il **PIN per caricare le foto**. Inquadra il QR code con lo smartphone
   (stessa rete Wi‑Fi), inserisci il PIN e carica qualche foto.
3. Tocca **Inizia**: le foto iniziano a scorrere.

Sulla cornice:
- **tocco** → dashboard di Home Assistant (torna alle foto dopo 2 minuti senza tocchi)
- **scorrimento** a sinistra/destra → foto successiva/precedente
- **pressione prolungata** (circa 1 secondo) → impostazioni

## 3. Impostazioni consigliate

- *Impostazioni → Cornice digitale → Home Assistant tra le foto*: ogni N foto mostra la dashboard per alcuni secondi
- *Impostazioni → Orari → Amministratore dispositivo*: permette di spegnere lo schermo agli orari programmati
- *Impostazioni Android → Sicurezza → Blocco schermo*: **Nessuno**, così lo schermo si riaccende direttamente sulle foto
- *Impostazioni → Sistema → Imposta come schermata Home*: HA Frame parte da sola e funziona come kiosk
- *Impostazioni → Luminosità dello schermo*: segue la luce dell'ambiente (sensore, fotocamera o sensore di Home Assistant)
- *Impostazioni → Batteria*: mantiene la batteria tra 40% e 80% con una presa smart in Home Assistant

## 4. Cosa provare

Tutto quello che vuoi! Sono particolarmente utili:

- [ ] Installazione e configurazione sul **tuo modello di tablet / versione di Android**
- [ ] Home Assistant trovato da solo? La dashboard si apre e si vede bene?
- [ ] Caricamento foto dallo smartphone (QR code + PIN), foto grandi, tante foto insieme
- [ ] Presentazione: transizioni, foto verticali/orizzontali, ora e data
- [ ] Programmi settimanali (foto e accensione schermo, più fasce al giorno)
- [ ] Spegnimento/accensione dello schermo agli orari (con amministratore dispositivo attivo)
- [ ] Luminosità che segue la luce della stanza
- [ ] Ricarica con presa smart (se ne hai una)
- [ ] Tocchi e pressione prolungata con l'alimentatore collegato (se la pressione prolungata non funziona: tocco → Home Assistant → ingranaggio in basso a sinistra)
- [ ] Home Assistant tra le foto (*Impostazioni → Cornice digitale*)
- [ ] Impostazioni e configurazione guidata dalla pagina web del tablet (sezione *Impostazioni*, serve il PIN amministrazione)
- [ ] Aggiornamenti automatici (li riceverai durante la beta) e la finestra *Novità* dopo ogni aggiornamento

## 5. Segnalare un problema o un'idea

- **GitHub**: [apri una segnalazione](https://github.com/MatCive/ha-frame/issues/new/choose) (un breve modulo ti guida)
- **Non hai un account GitHub?** Rispondi al post o scrivi all'autore su Facebook

Indica: **modello del tablet**, **versione di Android**, **versione di HA Frame** (*Impostazioni → Informazioni*)
e, per i problemi, il **log diagnostico**:

1. *Impostazioni → Diagnostica e log → Dettaglio del log* → **Tutto**, poi riproduci il problema;
2. *Impostazioni → Diagnostica e log* → **Carica il log per l'assistenza** e comunica all'autore il codice che
   compare (es. `K7F2-9QXM`); se la voce non c'è, **Invia il log**: scegli e-mail, Telegram, Drive… e invialo all'autore.

   In alternativa, da computer o smartphone apri la pagina del tablet (l'indirizzo sotto il QR code, es.
   `http://192.168.1.50:8080`), inserisci il PIN e tocca **Scarica log diagnostico** (serve il PIN amministrazione, se l'hai impostato).

Il log contiene solo i messaggi di HA Frame e le informazioni sul dispositivo: nessuna foto, nessuna password e
nessun dato personale (indirizzi, nomi di host ed entità, e-mail, token, chiavi, PIN e nomi delle foto vengono
oscurati automaticamente). Se vuoi, controllalo prima di condividerlo.

## 6. Aggiornamenti

HA Frame controlla le nuove versioni ogni 6 ore e le installa; la cornice si riavvia da sola.
Se l'app non è *proprietario del dispositivo* (vedi [UPDATES.md](UPDATES.md)), Android chiede una conferma:
sulla cornice compare l'avviso **“Aggiornamento disponibile · tocca per installare”**.
Puoi anche controllare a mano: *Impostazioni → Aggiornamenti → Verifica aggiornamenti*.

## 7. Disinstallare

*Impostazioni Android → App → HA Frame → Disinstalla*. Se l'hai attivata come amministratore dispositivo,
disattivala prima in *Impostazioni → Sicurezza → Amministratori dispositivo*.

Grazie! 🙏
