using System.Collections.Specialized;
using System.Diagnostics;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Web;

namespace Vuppienne;

/// The Android TV's "Dal telefono" for the PC: a one-page web server on the home network. The phone opens it from a QR code
/// and sends its own setup, a Surfshark key with the server, or a .conf file.
/// Runs only while its window is open; the random path is the password.
sealed class ConfReceiver : IDisposable
{
    public const string Fastest = "fastest";
    const string Rule = "D Net dal telefono";

    readonly TcpListener listener = new(IPAddress.Any, 0);
    readonly string token = Convert.ToHexString(RandomNumberGenerator.GetBytes(9)).ToLowerInvariant();
    readonly List<Vpn.Server> servers;
    readonly Action<NameValueCollection> onForm;
    /// Null without a home network.
    public string? Url { get; }

    /// onForm gets the posted fields: "conf" (with "fastest" and "other" from the phone's own setup), or "key", "server" and "exclude".
    public ConfReceiver(List<Vpn.Server> servers, Action<NameValueCollection> onForm)
    {
        this.servers = servers;
        this.onForm = onForm;
        listener.Start();
        var port = ((IPEndPoint)listener.LocalEndpoint).Port;
        if (LanAddress() is string address) Url = $"http://{address}:{port}/{token}";
        // Windows blocks incoming connections: this port opens to the home network, and only while the window is
        Netsh($"add rule name=\"{Rule}\" dir=in action=allow protocol=TCP localport={port} remoteip=localsubnet profile=any");
        _ = Listen();
    }

    public void Dispose()
    {
        listener.Stop();
        Netsh($"delete rule name=\"{Rule}\"");
    }

    static void Netsh(string args)
    {
        using var p = Process.Start(new ProcessStartInfo("netsh.exe", "advfirewall firewall " + args) { CreateNoWindow = true, UseShellExecute = false });
        p?.WaitForExit(5000);
    }

    /// The address on the network with a router: not WireGuard's, Tailscale's or a virtual machine's.
    static string? LanAddress() => NetworkInterface.GetAllNetworkInterfaces()
        .Where(n => n.OperationalStatus == OperationalStatus.Up && n.NetworkInterfaceType is NetworkInterfaceType.Ethernet or NetworkInterfaceType.Wireless80211 or NetworkInterfaceType.GigabitEthernet)
        .Select(n => n.GetIPProperties())
        .Where(p => p.GatewayAddresses.Any(g => g.Address.AddressFamily == AddressFamily.InterNetwork && !g.Address.Equals(IPAddress.Any)))
        .SelectMany(p => p.UnicastAddresses).Select(u => u.Address)
        .FirstOrDefault(a => a.AddressFamily == AddressFamily.InterNetwork)?.ToString();

    async Task Listen()
    {
        while (true)
        {
            TcpClient client;
            try { client = await listener.AcceptTcpClientAsync(); }
            catch (Exception) { return; } // closed
            _ = Task.Run(async () =>
            {
                using (client)
                    try { await Handle(client.GetStream()).WaitAsync(TimeSpan.FromSeconds(15)); }
                    catch (Exception) { /* the phone went away, or never finished asking */ }
            });
        }
    }

    async Task Handle(NetworkStream stream)
    {
        // the headers, then the body: both are small, so a byte at a time is fine
        var head = new StringBuilder();
        var one = new byte[1];
        while (!head.ToString().EndsWith("\r\n\r\n"))
        {
            if (head.Length > 16_384 || await stream.ReadAsync(one) == 0) return;
            head.Append((char)one[0]);
        }
        var lines = head.ToString().Split("\r\n");
        var request = lines[0].Split(' ');
        var length = lines.Where(l => l.StartsWith("content-length:", StringComparison.OrdinalIgnoreCase))
            .Select(l => int.TryParse(l[15..].Trim(), out var n) ? n : 0).FirstOrDefault();

        var (status, body) = ("200 OK", Page(Form()));
        if (request.ElementAtOrDefault(1) != "/" + token) (status, body) = ("404 Not Found", "Non trovato");
        else if (request[0] == "POST" && length is > 0 and <= 65_536)
        {
            var bytes = new byte[length];
            await stream.ReadExactlyAsync(bytes);
            var form = HttpUtility.ParseQueryString(Encoding.UTF8.GetString(bytes));
            if (Has(form, "conf") || Has(form, "key") && Has(form, "server"))
            {
                onForm(form);
                body = Page("<p>Inviato. Controlla lo schermo del PC.</p>");
            }
            else body = Page("<p>Manca qualcosa: incolla la chiave e scegli il server, oppure il file .conf.</p>" + Form());
        }
        var reply = Encoding.UTF8.GetBytes(body);
        await stream.WriteAsync(Encoding.ASCII.GetBytes($"HTTP/1.1 {status}\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: {reply.Length}\r\nConnection: close\r\n\r\n"));
        await stream.WriteAsync(reply);
    }

    static bool Has(NameValueCollection form, string name) => !string.IsNullOrWhiteSpace(form[name]);

    /// The same page as Android's ConfReceiver.kt.
    string Form()
    {
        static string Html(string s) => WebUtility.HtmlEncode(s);
        // Chrome opens D Net on the phone, which asks before sending its setup back to this page
        var copy = $"intent://send?to={Uri.EscapeDataString(Url ?? "")}&pc=1#Intent;scheme=vuppienne;package=dev.vuppienne;end";
        var page = $"""
            <h2>Usa i dati di questo telefono</h2>
            <p>Se su questo telefono hai già configurato D Net, il PC prende la stessa configurazione Surfshark e Proton VPN.</p>
            <a class="b" href="{Html(copy)}">Copia dal telefono</a>
            <h2>Oppure inseriscili a mano</h2>
            """;
        if (servers.Count > 0)
        {
            var options = string.Concat(servers.Select(s => $"<option value=\"{Html(s.Host)}\">{Html(s.ToString())}</option>"));
            var countries = string.Concat(servers.DistinctBy(s => s.Code).Select(s => $"<option value=\"{Html(s.Code)}\">{Html(s.Country)}</option>"));
            page += $"""
                <h2>Surfshark con la chiave privata</h2>
                <p>Su Surfshark: VPN → Configurazione manuale → WireGuard → genera una coppia di chiavi. Incolla la chiave privata e scegli il server.</p>
                <form method="post"><input name="key" placeholder="Chiave privata" autocomplete="off"><select name="server"><option value="{Fastest}">⚡ Il più veloce</option>{options}</select>
                <p>Col più veloce puoi escludere dei paesi (tieni premuto per sceglierne più di uno):</p><select name="exclude" multiple size="6">{countries}</select><button>Invia</button></form>
                <h2>Oppure il file .conf</h2>
                """;
        }
        return page + """
            <p>Scegli il file <b>.conf</b> WireGuard di Surfshark o di Proton VPN (account.protonvpn.com → Download → Configurazioni WireGuard) oppure incollalo qui sotto.</p>
            <input type="file" accept=".conf,text/plain" onchange="this.files[0].text().then(t=>document.getElementById('c').value=t)">
            <form method="post"><textarea id="c" name="conf" rows="10" placeholder="[Interface]..."></textarea><button>Invia</button></form>
            """;
    }

    static string Page(string body) => """
        <!doctype html><html lang="it"><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>D Net</title>
        <style>:root{color-scheme:dark}body{font:14px/20px Inter,system-ui,sans-serif;background:radial-gradient(90% 420px at 15% 0,#ffb80033,transparent) no-repeat #050505;color:#fffaf0;max-width:560px;margin:auto;padding:26px 20px}
        h1,h2{font-family:"Bricolage Grotesque",Inter,system-ui,sans-serif}h1{font-size:30px;line-height:34px;letter-spacing:-.02em;margin:0}h2{font-size:22px;line-height:26px;margin:30px 0 8px}p{color:#b8aa8d}p b{color:#fffaf0}
        input,select,textarea{width:100%;box-sizing:border-box;margin:8px 0;padding:14px;background:#050505;color:#fffaf0;border:1px solid #ffd84d57;border-radius:16px;font:16px Inter,system-ui,sans-serif}
        textarea{font-family:ui-monospace,Consolas,monospace}input:focus,select:focus,textarea:focus{outline:0;border-color:#ffd84d}
        button,a.b{display:block;text-align:center;text-decoration:none;box-sizing:border-box;width:100%;margin-top:8px;padding:15px 18px;border:0;border-radius:18px;background:linear-gradient(135deg,#ffd84d,#ffb800);color:#161006;font:600 15px Inter,system-ui,sans-serif;transition:transform .3s cubic-bezier(.34,1.56,.64,1)}
        button:active,a.b:active{transform:scale(.95)}button:focus-visible,a.b:focus-visible{outline:2px solid #fffaf0;outline-offset:3px}@media(prefers-reduced-motion:reduce){*{transition:none!important}}</style>
        </head><body><h1>D Net</h1>{{body}}</body></html>
        """.Replace("{{body}}", body);
}
