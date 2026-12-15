using System.Diagnostics;
using System.Globalization;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace Vuppienne;

/// Drives the official Tailscale client (tailscale.exe) and a WireGuard for Windows tunnel with the Surfshark config.
static class Vpn
{
    static readonly string ProgramFiles = Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles);
    public static string TailscaleExe => Path.Combine(ProgramFiles, "Tailscale", "tailscale.exe");
    public static string WireGuardExe => Path.Combine(ProgramFiles, "WireGuard", "wireguard.exe");
    static readonly string Dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Vuppienne");
    public static string ConfPath => Path.Combine(Dir, "surfshark.conf");
    const string Tunnel = "surfshark";
    /// "Fastest server" mode: the file holds the excluded countries, one per line (empty for none); no file = a fixed server.
    static string FastestPath => Path.Combine(Dir, "fastest.txt");
    public static string[]? FastestExclude => File.Exists(FastestPath) ? File.ReadAllLines(FastestPath).Where(l => l.Trim() != "").ToArray() : null;

    public static bool HasTailscale => File.Exists(TailscaleExe);
    public static bool HasWireGuard => File.Exists(WireGuardExe);
    public static bool HasSurfsharkConf => File.Exists(ConfPath);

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
        var (_, output) = await Run("sc.exe", $"query \"WireGuardTunnel${Tunnel}\"");
        return output.Contains("RUNNING");
    }

    public static async Task SetSurfshark(bool on)
    {
        // a stopped tunnel service would block a new install: always remove it first
        var (code, output) = await Run(WireGuardExe, $"/uninstalltunnelservice {Tunnel}");
        // fastest mode: pick again now that the tunnel is down, so the times are measured outside it
        if (on && FastestExclude is { } exclude && Saved(@"^\s*PrivateKey\s*=\s*(\S+)") is string key)
        {
            try { SaveSurfshark(ManualConf(key, await Fastest(exclude)), exclude); } catch (Exception) { /* keep the last server */ }
        }
        if (on) (code, output) = await Run(WireGuardExe, $"/installtunnelservice \"{ConfPath}\"");
        if (on && code != 0) throw new Exception(output.Trim());
    }

    /// Saves the Surfshark WireGuard config. A full-tunnel 0.0.0.0/0 turns on WireGuard's kill switch,
    /// which would block Tailscale; two /1 halves route the same traffic without it, and Tailscale's
    /// more specific 100.64.0.0/10 route keeps the tailnet working.
    public static void ImportSurfshark(string source) => SaveSurfshark(File.ReadAllText(source));

    public static void SaveSurfshark(string text, IEnumerable<string>? fastestExclude = null)
    {
        if (!text.Contains("[Interface]") || !text.Contains("[Peer]")) throw new Exception("Non è un file di configurazione WireGuard.");
        Directory.CreateDirectory(Dir);
        File.WriteAllText(ConfPath, SplitDefaultRoute(text));
        if (fastestExclude != null) File.WriteAllLines(FastestPath, fastestExclude); else File.Delete(FastestPath);
    }

    public record Server(string Country, string Location, string Host, string PublicKey, int Load = 0)
    {
        public override string ToString() => Host == FastestHost ? "⚡ Il più veloce" : $"{Country} · {Location}";
    }

    public const string FastestHost = "fastest";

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
            .Select(e => new Server(Str(e, "country"), Str(e, "location"), Str(e, "connectionName"), Str(e, "pubKey"),
                e.TryGetProperty("load", out var l) && l.ValueKind == JsonValueKind.Number ? l.GetInt32() : 0))
            .Where(s => s.Host != "" && s.PublicKey != "")
            .OrderBy(s => s.Country).ThenBy(s => s.Location).ToList();
        return servers;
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

    public static string? Saved(string pattern) =>
        HasSurfsharkConf ? Regex.Match(File.ReadAllText(ConfPath), pattern, RegexOptions.Multiline | RegexOptions.IgnoreCase) is { Success: true } m ? m.Groups[1].Value : null : null;

    /// Country of the saved Surfshark server, from its host (it-mil.prod.surfshark.com; Surfshark writes the UK as uk).
    public static string? Country()
    {
        var code = Saved(@"^\s*Endpoint\s*=\s*([a-z]{2})-")?.ToUpperInvariant();
        if (code == null) return null;
        try { return new RegionInfo(code == "UK" ? "GB" : code).DisplayName; }
        catch (ArgumentException) { return null; }
    }

    public static string SplitDefaultRoute(string conf) => Regex.Replace(
        Regex.Replace(conf, @"(?<![\d.])0\.0\.0\.0/0", "0.0.0.0/1, 128.0.0.0/1"),
        @"(?<![\w:])::/0", "::/1, 8000::/1");
}
