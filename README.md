<p align="center">
  <img src="art/icon.png" width="128" alt="Vuppienne">
</p>

<h1 align="center">Vuppienne</h1>

<p align="center">
  Tailscale e Surfshark in un'unica app, per Android e Windows.<br>
  Un pulsante per accendere e spegnere le VPN, una notifica con lo stato.
</p>

---

## Come funziona

| | Tailscale | Surfshark |
|---|---|---|
| **Windows** | comanda l'app ufficiale Tailscale (`tailscale up` / `down`) | tunnel WireGuard per Windows con la tua configurazione Surfshark |
| **Android** | comanda l'app ufficiale Tailscale | tunnel WireGuard dentro Vuppienne |

- **Windows:** le due VPN stanno accese **insieme**. Il pulsante grande le accende e le spegne tutte e due, gli interruttori una alla volta. Vuppienne resta nell'area di notifica (icona vicino all'orologio) e avvisa quando lo stato cambia.
- **Android:** Android tiene accesa **una sola VPN alla volta**. Scegli Tailscale o Surfshark: il pulsante accende quella scelta, e toccando l'altra Vuppienne passa dall'una all'altra. Una notifica mostra lo stato con il tasto Accendi / Spegni.

## Configurare Surfshark

1. Accedi al sito Surfshark, apri **VPN → Configurazione manuale → Router/Desktop → WireGuard**.
2. Genera una coppia di chiavi, scegli il server e scarica il file `.conf`.
3. In Vuppienne tocca **Importa configurazione** e scegli quel file.

Su Windows Vuppienne cambia `AllowedIPs = 0.0.0.0/0` in `0.0.0.0/1, 128.0.0.0/1`: così il kill switch di WireGuard non blocca Tailscale, e la tailnet (100.64.0.0/10) continua a passare da Tailscale.

## Installare

Scarica dall'[ultima release](../../releases/latest):

- **Android:** `Vuppienne.apk` (Android 8.0 o più recente). Serve anche l'app [Tailscale](https://play.google.com/store/apps/details?id=com.tailscale.ipn) per la parte Tailscale.
- **Windows:** `Vuppienne-Windows.zip`, estrai e avvia `Vuppienne.exe`. Servono [Tailscale](https://tailscale.com/download/windows) e [WireGuard per Windows](https://www.wireguard.com/install/). L'app chiede i permessi di amministratore all'avvio: WireGuard ne ha bisogno per creare il tunnel.

Su Android, dopo aver usato Surfshark, Tailscale chiede di nuovo il permesso VPN: Vuppienne apre Tailscale e basta toccare Connetti.

## Compilare

- Android: `./gradlew assembleRelease`
- Windows: `dotnet publish windows/Vuppienne -c Release -o out`
