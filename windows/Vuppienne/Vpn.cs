using System.Diagnostics;
using System.Globalization;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace Vuppienne;

/// Drives the official Tailscale client (tailscale.exe) and a WireGuard for Windows tunnel with the Surfshark
/// or Proton VPN config. Both configs stay saved; the tunnel uses the chosen one.
static class Vpn
{
    static readonly string ProgramFiles = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles);
    public static string TailscaleExe => Path.Combine(ProgramFiles, "Tailscale", "tailscale.exe");
    public static string WireGuardExe => Path.Combine(ProgramFiles, "WireGuard", "wireguard.exe");
    static readonly string Dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Vuppienne");
    static string SurfsharkPath => Path.Combine(Dir, "surfshark.conf");
    static string ProtonPath => Path.Combine(Dir, "proton.conf");
    /// WireGuard names each tunnel after its file: "surfshark" or "proton".
    static string ConfPath => Proton ? ProtonPath : SurfsharkPath;
    static readonly string[] Tunnels = ["surfshark", "proton"];
    /// This file marks Proton VPN as the one in use.
    static string ProtonChosen => Path.Combine(Dir, "use-proton");
    public static bool Proton => File.Exists(ProtonChosen);
    public static string Name => Proton ? "Proton VPN" : "Surfshark";
    /// The config not in use, when saved: switching to it needs no setup.
    public static string? Other => Proton ? (File.Exists(SurfsharkPath) ? "Surfshark" : null) : (File.Exists(ProtonPath) ? "Proton VPN" : null);
    /// "Fastest server" mode: the file holds the excluded countries, one per line (empty for none); no file = a fixed server.
    static string FastestPath => Path.Combine(Dir, "fastest.txt");
    public static string[]? FastestExclude => File.Exists(FastestPath) ? File.ReadAllLines(FastestPath).Where(l => l.Trim() != "").ToArray() : null;

    public static bool HasTailscale => File.Exists(TailscaleExe);
    public static bool HasWireGuard => File.Exists(WireGuardExe);
    public static bool HasConf => File.Exists(ConfPath);

    /// D Vision reads it: it tells that D Net is on this PC, and what its "Apri D Net" button opens.
    public static void SaveAppPath()
    {
        try { Directory.CreateDirectory(Dir); File.WriteAllText(Path.Combine(Dir, "app-path.txt"), Environment.ProcessPath); }
        catch (IOException) { /* written again at the next start */ }
    }

    static async Task<(int Code, string Output)> Run(string exe, string args)
    {
        var p = Process.Start(new ProcessStartInfo(exe, args)
        {
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            UseShellExecute = false,
            CreateNoWindow = true,
        })!;
        var output = p.StandardOutput.ReadToEndAsync();
        var error = p.StandardError.ReadToEndAsync();
        await p.WaitForExitAsync();
        return (p.ExitCode, await output + await error);
    }

    public static async Task<bool> TailscaleOn()
    {
        if (!HasTailscale) return false;
        var (_, output) = await Run(TailscaleExe, "status --json");
        try { return JsonDocument.Parse(output).RootElement.GetProperty("BackendState").GetString() == "Running"; }
        catch (Exception) { return false; }
    }

    // a bare "tailscale up" brings the network up without touching the saved settings
    public static async Task SetTailscale(bool on)
    {
        var (code, output) = await Run(TailscaleExe, on ? "up" : "down");
        if (code != 0) throw new Exception(output.Trim());
    }

    public static async Task<bool> SurfsharkOn()
    {
        foreach (var tunnel in Tunnels)
            if ((await Run("sc.exe", $"query \"WireGuardTunnel${tunnel}\"")).Output.Contains("RUNNING")) return true;
        return false;
    }

    public static async Task SetSurfshark(bool on)
    {
        // a stopped tunnel service would block a new install: always remove it first, and the other provider's too
        int code = 0;
        string output = "";
        foreach (var tunnel in Tunnels) (code, output) = await Run(WireGuardExe, $"/uninstalltunnelservice {tunnel}");
        // fastest mode: pick again now that the tunnel is down, so the times are measured outside it
        if (on && !Proton && FastestExclude is { } exclude && Saved(@"^\s*PrivateKey\s*=\s*(\S+)") is string key)
        {
            try { SaveSurfshark(ManualConf(key, await Fastest(exclude)), exclude); } catch (Exception) { /* keep the last server */ }
        }
        if (on) (code, output) = await Run(WireGuardExe, $"/installtunnelservice \"{ConfPath}\"");
        if (on && code != 0) throw new Exception(output.Trim());
    }

    /// A .conf from Surfshark (its servers are *.surfshark.com) or, anything else, from Proton VPN; it becomes the one in use.
    /// fastestExclude, for Surfshark only: turns on the fastest server mode (see FastestExclude).
    public static void Import(string text, IEnumerable<string>? fastestExclude = null)
    {
        if (Regex.IsMatch(text, @"^\s*Endpoint\s*=\s*[^:\s]+\.surfshark\.com", RegexOptions.Multiline | RegexOptions.IgnoreCase)) { SaveSurfshark(text, fastestExclude); return; }
        Check(text);
        File.WriteAllText(ProtonPath, SplitDefaultRoute(text));
        UseProton(true); // the fastest choice is Surfshark's: kept for when it is back in use
    }

    public static void UseProton(bool on)
    {
        if (on) File.WriteAllText(ProtonChosen, ""); else File.Delete(ProtonChosen);
    }

    static void Check(string text)
    {
        if (!text.Contains("[Interface]") || !text.Contains("[Peer]")) throw new Exception("Non è un file di configurazione WireGuard.");
        Directory.CreateDirectory(Dir);
    }

    /// Saves the Surfshark WireGuard config. A full-tunnel 0.0.0.0/0 turns on WireGuard's kill switch,
    /// which would block Tailscale; two /1 halves route the same traffic without it, and Tailscale's
    /// more specific 100.64.0.0/10 route keeps the tailnet working (the same for Proton's, in Import).
    public static void SaveSurfshark(string text, IEnumerable<string>? fastestExclude = null)
    {
        Check(text);
        File.WriteAllText(SurfsharkPath, SplitDefaultRoute(text));
        UseProton(false);
        if (fastestExclude != null) File.WriteAllLines(FastestPath, fastestExclude); else File.Delete(FastestPath);
    }

    public record Server(string Country, string Code, string Location, string Host, string PublicKey, int Load = 0)
    {
        public override string ToString() => $"{Country} · {Location}";
    }

    /// The fastest server, like Surfshark's "Fastest server": the shortest TCP connect time (port 1443, Surfshark's
    /// OpenVPN TCP, answers on every server; WireGuard's UDP can't be timed without a handshake), skipping busy ones
    /// (load 85+) and the excluded countries.
    public static async Task<Server> Fastest(IReadOnlyCollection<string> exclude)
    {
        var pool = (await Servers()).Where(s => !exclude.Contains(s.Country)).ToList();
        var free = pool.Where(s => s.Load < 85).ToList();
        var candidates = free.Count > 0 ? free : pool;
        var times = await Task.WhenAll(candidates.Select(async s => (s, ms: await ConnectMs(s.Host))));
        return times.Where(t => t.ms != null).OrderBy(t => t.ms).ThenBy(t => t.s.Load).Select(t => t.s).FirstOrDefault()
            ?? throw new Exception("Nessun server Surfshark raggiungibile.");
    }

    static async Task<long?> ConnectMs(string host)
    {
        try
        {
            var address = (await System.Net.Dns.GetHostAddressesAsync(host)).First(a => a.AddressFamily == System.Net.Sockets.AddressFamily.InterNetwork);
            using var socket = new System.Net.Sockets.TcpClient();
            using var timeout = new CancellationTokenSource(2000);
            var watch = Stopwatch.StartNew();
            await socket.ConnectAsync(address, 1443, timeout.Token);
            return watch.ElapsedMilliseconds;
        }
        catch (Exception) { return null; }
    }

    static List<Server>? servers;

    /// Surfshark's public list of WireGuard servers, for setup with just a private key.
    public static async Task<List<Server>> Servers()
    {
        if (servers != null) return servers;
        using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(15) };
        using var json = JsonDocument.Parse(await http.GetStringAsync("https://api.surfshark.com/v4/server/clusters/generic"));
        servers = json.RootElement.EnumerateArray()
            .Select(e => new Server(Str(e, "country"), Str(e, "countryCode"), Str(e, "location"), Str(e, "connectionName"), Str(e, "pubKey"),
                e.TryGetProperty("load", out var l) && l.ValueKind == JsonValueKind.Number ? l.GetInt32() : 0))
            .Where(s => s.Host != "" && s.PublicKey != "")
            .OrderBy(s => s.Country).ThenBy(s => s.Location).ToList();
        return servers;
    }

    /// The phone writes excluded countries as codes ("IT,FR"), Windows keeps their names.
    public static async Task<List<string>> CountryNames(string? codes)
    {
        var wanted = (codes ?? "").ToUpperInvariant().Split(',', StringSplitOptions.TrimEntries | StringSplitOptions.RemoveEmptyEntries);
        return wanted.Length == 0 ? [] : (await Servers()).Where(s => wanted.Contains(s.Code.ToUpperInvariant())).Select(s => s.Country).Distinct().ToList();
    }

    static string Str(JsonElement e, string name) => e.TryGetProperty(name, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString()! : "";

    // Surfshark's manual WireGuard setup: same address and DNS for every account
    public static string ManualConf(string privateKey, Server server)
    {
        privateKey = privateKey.Trim();
        var raw = new byte[32];
        if (!Convert.TryFromBase64String(privateKey, raw, out var n) || n != 32) throw new Exception("La chiave privata non è valida: copiala intera dal sito Surfshark.");
        return $"[Interface]\nPrivateKey = {privateKey}\nAddress = 10.14.0.2/16\nDNS = 162.252.172.57, 149.154.159.92\n\n[Peer]\nPublicKey = {server.PublicKey}\nAllowedIPs = 0.0.0.0/0\nEndpoint = {server.Host}:51820\n";
    }

    /// A value from the saved Surfshark config.
    public static string? Saved(string pattern, string? path = null) =>
        File.Exists(path ??= SurfsharkPath) ? Regex.Match(File.ReadAllText(path), pattern, RegexOptions.Multiline | RegexOptions.IgnoreCase) is { Success: true } m ? m.Groups[1].Value : null : null;

    /// Country of the server in use: from the Surfshark host (it-mil.prod.surfshark.com), or from the comment
    /// Proton writes over its peer ("# IT#12", Secure Core "# CH-IT#1"). Both write the UK as uk.
    /// A free Proton server ("# NL-FREE#160") is slow even with a paid plan, so the text says it.
    public static string? Country()
    {
        var code = (Proton ? Saved(@"^\s*#\s*(?:[a-z]{2}-)?([a-z]{2})(?:-FREE)?#\d+", ProtonPath) : Saved(@"^\s*Endpoint\s*=\s*([a-z]{2})-"))?.ToUpperInvariant();
        if (code == null) return null;
        var free = Proton && Saved(@"^\s*#\s*[a-z-]*(-FREE)#\d+", ProtonPath) != null ? " · server gratuito" : "";
        try { return new RegionInfo(code == "UK" ? "GB" : code).DisplayName + free; }
        catch (ArgumentException) { return null; }
    }

    public static string SplitDefaultRoute(string conf) => Regex.Replace(
        Regex.Replace(conf, @"(?<![\d.])0\.0\.0\.0/0", "0.0.0.0/1, 128.0.0.0/1"),
        @"(?<![\w:])::/0", "::/1, 8000::/1");
}
