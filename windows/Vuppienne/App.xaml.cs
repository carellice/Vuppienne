using Microsoft.UI.Xaml;

namespace Vuppienne;

public partial class App : Application
{
    public static MainWindow Window { get; private set; } = null!;

    public App() => InitializeComponent();

    protected override void OnLaunched(LaunchActivatedEventArgs args)
    {
        // opened again (from D Vision, or by hand while it sits in the tray): the one already running shows its window
        var open = new EventWaitHandle(false, EventResetMode.AutoReset, "Vuppienne.Open", out var first);
        if (!first) { open.Set(); Environment.Exit(0); }
        Window = new MainWindow();
        ThreadPool.RegisterWaitForSingleObject(open, (_, _) => Window.DispatcherQueue.TryEnqueue(Window.ShowWindow), null, -1, executeOnlyOnce: false);
        Vpn.SaveAppPath();
        // started with Windows in the tray: the window opens from the tray icon
        if (!Environment.GetCommandLineArgs().Contains(Startup.TrayArg)) Window.Activate();
    }
}
