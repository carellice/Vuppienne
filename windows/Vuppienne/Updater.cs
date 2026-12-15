using System.Diagnostics;
using System.IO.Compression;
using System.Reflection;
using System.Text.Json;

namespace Vuppienne;

/// Updates from the app itself: the latest GitHub release's Vuppienne-Windows.zip, swapped in once the app exits.
static class Updater
{
    const string Latest = "https://api.github.com/repos/carellice/Vuppienne/releases/latest";
    static readonly HttpClient Http = new() { Timeout = TimeSpan.FromMinutes(10) };

    static Updater() => Http.DefaultRequestHeaders.UserAgent.ParseAdd("Vuppienne-Windows");

    public record Release(string Version, string Zip);

    public static string Current
    {
        get
        {
            var v = Assembly.GetExecutingAssembly().GetName().Version ?? new Version(0, 0);
            return $"{v.Major}.{v.Minor}.{Math.Max(0, v.Build)}";
        }
    }

    /// The latest release if newer than this one, else null. Throws on network errors.
    public static async Task<Release?> Check()
    {
        using var json = JsonDocument.Parse(await Http.GetStringAsync(Latest));
        var root = json.RootElement;
        var version = root.GetProperty("tag_name").GetString()!.TrimStart('v', 'V');
        var zip = root.GetProperty("assets").EnumerateArray()
            .FirstOrDefault(a => a.GetProperty("name").GetString()!.EndsWith("Windows.zip", StringComparison.OrdinalIgnoreCase));
        if (zip.ValueKind != JsonValueKind.Object || !Newer(version, Current)) return null;
        return new Release(version, zip.GetProperty("browser_download_url").GetString()!);
    }

    /// "0.10.0" > "0.9.0".
    public static bool Newer(string a, string b)
    {
        static int[] Parts(string v) => v.Split('.').Select(p => int.TryParse(p, out var n) ? n : 0).ToArray();
        var (x, y) = (Parts(a), Parts(b));
        for (var i = 0; i < Math.Max(x.Length, y.Length); i++)
        {
            var d = x.ElementAtOrDefault(i) - y.ElementAtOrDefault(i);
            if (d != 0) return d > 0;
        }
        return false;
    }

    /// Downloads and unzips the new version; a hidden script copies it over this folder once the app exits, then restarts it.
    /// The caller must quit the app right after.
    public static async Task Install(Release release)
    {
        var work = Path.Combine(Path.GetTempPath(), "Vuppienne-update");
        if (Directory.Exists(work)) Directory.Delete(work, true);
        Directory.CreateDirectory(work);
        var zip = Path.Combine(work, "update.zip");
        await File.WriteAllBytesAsync(zip, await Http.GetByteArrayAsync(release.Zip));
        var files = Path.Combine(work, "files");
        ZipFile.ExtractToDirectory(zip, files);
        // the zip may wrap everything in one folder
        var source = Directory.GetFiles(files, "Vuppienne.exe", SearchOption.AllDirectories).Select(Path.GetDirectoryName).FirstOrDefault()
            ?? throw new Exception("L'aggiornamento scaricato non è valido.");
        var target = AppContext.BaseDirectory.TrimEnd('\\');
        var script = Path.Combine(work, "update.cmd");
        var pid = Environment.ProcessId;
        File.WriteAllText(script, $"""
            @echo off
            :wait
            tasklist /FI "PID eq {pid}" | find "{pid}" >nul && (timeout /t 1 /nobreak >nul & goto wait)
            robocopy "{source}" "{target}" /E /R:5 /W:1 >nul
            start "" "{Path.Combine(target, "Vuppienne.exe")}"
            """);
        Process.Start(new ProcessStartInfo("cmd.exe", $"/c \"{script}\"") { CreateNoWindow = true, UseShellExecute = false });
    }
}
