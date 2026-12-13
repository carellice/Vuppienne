using System.Diagnostics;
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
        if (on) (code, output) = await Run(WireGuardExe, $"/installtunnelservice \"{ConfPath}\"");
        if (on && code != 0) throw new Exception(output.Trim());
    }

    /// Saves the Surfshark WireGuard config. A full-tunnel 0.0.0.0/0 turns on WireGuard's kill switch,
    /// which would block Tailscale; two /1 halves route the same traffic without it, and Tailscale's
    /// more specific 100.64.0.0/10 route keeps the tailnet working.
    public static void ImportSurfshark(string source)
    {
        var text = File.ReadAllText(source);
        if (!text.Contains("[Interface]") || !text.Contains("[Peer]")) throw new Exception("Non è un file di configurazione WireGuard.");
        Directory.CreateDirectory(Dir);
        File.WriteAllText(ConfPath, SplitDefaultRoute(text));
    }

    public static string SplitDefaultRoute(string conf) => Regex.Replace(
        Regex.Replace(conf, @"(?<![\d.])0\.0\.0\.0/0", "0.0.0.0/1, 128.0.0.0/1"),
        @"(?<![\w:])::/0", "::/1, 8000::/1");
}
