using Microsoft.UI.Xaml;

namespace Vuppienne;

public partial class App : Application
{
    public static MainWindow Window { get; private set; } = null!;

    public App() => InitializeComponent();

    protected override void OnLaunched(LaunchActivatedEventArgs args)
    {
        Window = new MainWindow();
        // started with Windows in the tray: the window opens from the tray icon
        if (!Environment.GetCommandLineArgs().Contains(Startup.TrayArg)) Window.Activate();
    }
}
