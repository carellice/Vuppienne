<p align="center">
  <img src="art/icon.png" width="128" alt="D Net">
</p>

<h1 align="center">D Net</h1>

<p align="center">
  Tailscale e Surfshark (o Proton VPN) <b>accesi insieme</b>, in un'unica app.<br>
  Android, Android TV e Windows. Un pulsante per accendere e spegnere, una notifica con lo stato.
</p>

<p align="center">
  <a href="../../releases/latest"><img src="https://img.shields.io/github/v/release/carellice/Vuppienne?label=download&style=flat-square" alt="Ultima release"></a>
  <img src="https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 7.0+">
  <img src="https://img.shields.io/badge/Android%20TV-s%C3%AC-3DDC84?style=flat-square&logo=androidtv&logoColor=white" alt="Android TV">
  <img src="https://img.shields.io/badge/Windows-10%2B-0078D4?style=flat-square&logo=windows&logoColor=white" alt="Windows 10+">
</p>

---

## Come funziona

**Android e Android TV.** Android tiene accesa una sola VPN alla volta, quindi D Net le mette nella stessa:
dentro l'app girano il motore di Tailscale (lo stesso del client ufficiale, open source) e un tunnel WireGuard verso Surfshark.

- il traffico verso la tailnet (`100.64.0.0/10`, `fd7a:115c:a1e0::/48`, le subnet route) va a **Tailscale**;
- tutto il resto esce da **Surfshark**;
- la rete di casa (`192.168.x.x`, `10.x.x.x`, …) resta raggiungibile, così TV, Chromecast e server locali continuano a funzionare.

Puoi accendere solo Tailscale, solo Surfshark o tutti e due. Il pulsante grande li accende e li spegne insieme.
La notifica mostra lo stato e ha il tasto **Spegni**.

Su Android il telefono diventa un nuovo dispositivo della tua tailnet: l'app Tailscale ufficiale non serve più (tienila spenta).

**Windows.** D Net comanda l'app Tailscale ufficiale (`tailscale up` / `down`) e un tunnel di WireGuard per Windows con la configurazione Surfshark (chiave privata + server, oppure file `.conf`). Su Windows le due VPN possono stare accese insieme anche separate. Per Surfshark premi **Chiave e server**: incolla la chiave e accendi **⚡ Il più veloce** (puoi escludere uno o più paesi, con la ricerca), oppure scegli un server fisso. Con **Dal telefono** inquadri un codice QR con il telefono, sulla stessa rete Wi-Fi, e configuri da lì Surfshark e Proton VPN, come sulla TV.

In **Impostazioni e informazioni** **Avvia con Windows** fa partire D Net all'accesso, senza la richiesta dei permessi; con **Nascosto nell'area di notifica** parte solo con l'icona vicino all'orologio, senza aprire la finestra.

## Primo avvio

1. **Tailscale:** tocca la scheda Tailscale (o **Accedi**) e accedi. Sul telefono si apre il browser; sulla TV compare un codice QR da inquadrare con il telefono.
2. **Surfshark:** sul sito Surfshark apri **VPN → Configurazione manuale → WireGuard** e genera una coppia di chiavi. Poi in D Net tocca la scheda Surfshark (o **Configura**) e scegli come:
   - **con la chiave:** incolla la chiave privata e scegli il server dall'elenco (l'elenco arriva da Surfshark, cerchi per paese o città);
     oppure scegli **⚡ Il più veloce** in alto: a ogni accensione D Net prende il server che risponde prima (saltando quelli troppo carichi), e puoi escludere uno o più paesi;
   - **con il file:** scarica dal sito il file `.conf` del server e sceglilo;
   - **dal telefono** (comodo sulla TV e sul PC): sulla TV il codice QR è già nella scheda, sul PC apri **Dal telefono**; inquadralo con il telefono, sulla stessa rete Wi-Fi, e dalla pagina che si apre incolla la chiave e scegli il server, oppure invia il file.
   - **copia dal telefono** (sulla TV e sul PC, da un telefono Android): se D Net è già configurato sul telefono, inquadra il codice QR e nella pagina tocca **Copia dal telefono**: D Net sul telefono chiede conferma e manda la stessa configurazione, Surfshark e Proton VPN insieme se le hai tutte e due. Il telefono deve avere la 0.19.0 o più recente. Tailscale invece si attiva sulla TV o sul PC con il suo accesso.

   Per cambiare paese basta toccare **Cambia server** e scegliere un altro server: la chiave resta. Sulla TV l'elenco si apre sul server in uso e **OK** su un server lo usa subito; con **sinistra** esci dall'elenco.

   **Proton VPN** al posto di Surfshark: su [account.protonvpn.com](https://account.protonvpn.com) apri **Download → Configurazioni WireGuard**, scegli il server e scarica il file `.conf`; in D Net apri la scheda **Proton VPN** e scegli il file (o invialo **dal telefono**). Proton non ha un elenco pubblico dei server, quindi per cambiare paese importi un altro file. Con Proton Plus non scegliere i server con `FREE` nel nome (come `NL-FREE#160`): sono quelli gratuiti, più lenti; se il file è di uno di questi, D Net lo scrive accanto al paese. Surfshark e Proton restano salvati entrambi: **Usa Proton VPN** / **Passa a…** (su Windows) cambia quello in uso. Su Windows importa il file con **.conf** o **dal telefono**.
3. Premi il pulsante grande.

### D Vision "Solo con VPN"

D Net dice a [D Vision](https://github.com/carellice/IPTVISION), sullo stesso dispositivo, se la VPN per internet (Surfshark o Proton) è accesa. In D Vision, **Impostazioni → Opzioni → Solo con VPN** la blocca del tutto quando è spenta. Tailscale da solo non conta.

### Scegliere le app

Su Android e Android TV, **⋯ → App e VPN** decide quali app usano la VPN:

- **Tutte tranne…**: le app scelte vanno dirette (per esempio la banca o un servizio che blocca le VPN);
- **Solo queste**: usano la VPN soltanto le app scelte.

Poi scegli per che cosa vale:

- **Entrambe**: Tailscale e Surfshark (o Proton VPN) insieme;
- **Tailscale**: le app lasciate fuori non vedono la tailnet, ma su internet passano ancora da Surfshark;
- **Surfshark** (o **Proton VPN**): le app lasciate fuori vanno su internet dirette, ma vedono ancora la tailnet.

Per Android le due VPN sono una sola: con **Tailscale** o **Surfshark**, finché sono accese tutte e due, è D Net a smistare il traffico di ogni app. Un'app che rifiuta le VPN se ne accorge lo stesso: per lei scegli **Entrambe**. I nomi dei siti (DNS) passano sempre dalle VPN accese, e così il ping.

Se non scegli nessuna app, la VPN vale per tutte. Se lasci D Vision senza Surfshark, per lei "Solo con VPN" considera la VPN spenta. Su Windows questa scelta non c'è: WireGuard per Windows non la prevede.

### DNS

- Con Surfshark acceso e MagicDNS di Tailscale spento, le richieste DNS vanno ai server DNS di Surfshark, dentro il tunnel.
- Con MagicDNS acceso i nomi della tailnet funzionano; gli altri nomi Tailscale li chiede a Cloudflare (1.1.1.1) in DNS-over-HTTPS.

### Quando cambi rete

Se passando dal Wi-Fi ai dati mobili (o al contrario) internet si ferma finché non riavvii Tailscale, apri **⋯** e accendi **Riavvia Tailscale al cambio di rete**. D Net lo spegne e lo riaccende da solo, anche in background, e ti avvisa con una notifica. Succede solo se Tailscale era acceso.

## Installare

Scarica dall'[ultima release](../../releases/latest):

- **Android / Android TV:** `Vuppienne.apk` (Android 7.0 o più recente, Fire TV da Fire OS 6). Sulla TV installalo con un file manager o con `adb install Vuppienne.apk`.
- **Windows:** `Vuppienne-Windows.zip`, estrai e avvia `Vuppienne.exe`. Servono [Tailscale](https://tailscale.com/download/windows) e [WireGuard per Windows](https://www.wireguard.com/install/); l'app chiede i permessi di amministratore all'avvio.

## Aggiornare

Su Android e Android TV D Net controlla da solo l'ultima release: quando ce n'è una nuova compare **Aggiorna alla versione …**, oppure tocca **⋯ → Cerca aggiornamenti**. La prima volta Android chiede di consentire a D Net di installare app.

Su Windows è lo stesso: all'avvio D Net controlla l'ultima release e mostra **Aggiornamento disponibile → Aggiorna**, oppure premi **Cerca aggiornamenti** in **Impostazioni e informazioni**. D Net scarica il nuovo `Vuppienne-Windows.zip`, si chiude, sostituisce i file e si riapre da solo; le VPN restano come sono.

## Compilare

Android, in due passi:

```bash
# 1. il motore Go (Tailscale + Surfshark) come libreria Android: servono Go, gomobile e l'NDK
go install golang.org/x/mobile/cmd/gomobile golang.org/x/mobile/cmd/gobind
ANDROID_NDK_HOME=/percorso/ndk ./go/build-aar.sh
# 2. l'app
./gradlew assembleRelease
```

Windows: `dotnet publish windows/Vuppienne -c Release -o out`

## Licenze

La cartella `go/libtailscale` e parte del codice Android vengono dal [client Android di Tailscale](https://github.com/tailscale/tailscale-android), licenza BSD-3-Clause (vedi `go/LICENSE-tailscale`).
I font Bricolage Grotesque e Inter sono distribuiti con la SIL Open Font License 1.1.
D Net non è un prodotto di Tailscale Inc., di Surfshark né di Proton.
