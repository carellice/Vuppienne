using System.Diagnostics;
using System.Security;
using System.Security.Principal;
using System.Text;

namespace Vuppienne;

/// Start with Windows. Vuppienne needs admin rights and Windows skips those apps in the Run key,
/// so it is a scheduled task at logon with the highest privileges (no UAC prompt). "--tray" starts it hidden in the tray.
static class Startup
{
    const string Task = "Vuppienne";
    public const string TrayArg = "--tray";
    static string Exe => Environment.ProcessPath!;

    /// Whether the task is there and whether it starts in the tray. If the app folder moved, the task follows it.
    public static (bool On, bool Tray) Read()
    {
        var (code, xml) = Schtasks($"/Query /TN {Task} /XML");
        if (code != 0) return (false, false);
        var tray = xml.Contains(TrayArg);
        if (!xml.Contains(SecurityElement.Escape(Exe))) Set(true, tray);
        return (true, tray);
    }

    /// Throws with schtasks' message when it fails.
    public static void Set(bool on, bool tray)
    {
        if (!on)
        {
            var (c, o) = Schtasks($"/Delete /F /TN {Task}");
            if (c != 0 && Read().On) throw new Exception(o.Trim());
            return;
        }
        var user = SecurityElement.Escape(WindowsIdentity.GetCurrent().Name);
        // On battery too, and never stopped after a time limit (the task defaults).
        var xml = $"""
            <?xml version="1.0" encoding="UTF-16"?>
            <Task version="1.2" xmlns="http://schemas.microsoft.com/windows/2004/02/mit/task">
              <Triggers><LogonTrigger><Enabled>true</Enabled><UserId>{user}</UserId></LogonTrigger></Triggers>
              <Principals><Principal id="Author"><UserId>{user}</UserId><LogonType>InteractiveToken</LogonType><RunLevel>HighestAvailable</RunLevel></Principal></Principals>
              <Settings>
                <MultipleInstancesPolicy>IgnoreNew</MultipleInstancesPolicy>
                <DisallowStartIfOnBatteries>false</DisallowStartIfOnBatteries>
                <StopIfGoingOnBatteries>false</StopIfGoingOnBatteries>
                <ExecutionTimeLimit>PT0S</ExecutionTimeLimit>
                <Priority>5</Priority>
              </Settings>
              <Actions Context="Author"><Exec><Command>{SecurityElement.Escape(Exe)}</Command>{(tray ? $"<Arguments>{TrayArg}</Arguments>" : "")}</Exec></Actions>
            </Task>
            """;
        var file = Path.Combine(Path.GetTempPath(), "vuppienne-task.xml");
        File.WriteAllText(file, xml, Encoding.Unicode);
        try
        {
            var (code, output) = Schtasks($"/Create /F /TN {Task} /XML \"{file}\"");
            if (code != 0) throw new Exception(output.Trim());
        }
        finally { File.Delete(file); }
    }

    static (int Code, string Output) Schtasks(string args)
    {
        using var p = Process.Start(new ProcessStartInfo("schtasks.exe", args)
        {
            CreateNoWindow = true, UseShellExecute = false, RedirectStandardOutput = true, RedirectStandardError = true,
        })!;
        var output = p.StandardOutput.ReadToEnd() + p.StandardError.ReadToEnd();
        p.WaitForExit();
        return (p.ExitCode, output);
    }
}
