using Microsoft.UI.Dispatching;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Windows.UI;
using WinRT.Interop;

namespace Vuppienne;

public sealed partial class MainWindow : Window
{
    static readonly Color Grey1 = Color.FromArgb(255, 0x6B, 0x72, 0x80), Grey2 = Color.FromArgb(255, 0x4B, 0x55, 0x63);
    static readonly Color Indigo = Color.FromArgb(255, 0x4A, 0x5C, 0xF7), Indigo2 = Color.FromArgb(255, 0x6C, 0x7B, 0xFF);
    static readonly Color Teal = Color.FromArgb(255, 0x16, 0xC4, 0xB4), Teal2 = Color.FromArgb(255, 0x0E, 0x9F, 0x92);

    readonly IntPtr hWnd;
    readonly Tray tray;
    readonly DispatcherQueueTimer timer;
    bool tailscale, surfshark, busy, rendering, exiting;
    string? lastTitle;

    public MainWindow()
    {
        InitializeComponent();
        hWnd = WindowNative.GetWindowHandle(this);
        ExtendsContentIntoTitleBar = true;
        SetTitleBar(TitleBar);
        AppWindow.SetIcon(Path.Combine(AppContext.BaseDirectory, "icon.ico"));
        var scale = Native.GetDpiForWindow(hWnd) / 96.0;
        AppWindow.Resize(new Windows.Graphics.SizeInt32((int)(440 * scale), (int)(760 * scale)));

        tray = new Tray(hWnd, Path.Combine(AppContext.BaseDirectory, "icon.ico"));
        tray.Open += ShowWindow;
        tray.Toggle += () => Power_Click(this, new RoutedEventArgs());
        tray.Exit += () => { exiting = true; tray.Dispose(); Application.Current.Exit(); };
        // closing keeps the app in the tray; "Esci" from the tray menu quits (the VPNs stay as they are)
        AppWindow.Closing += (_, e) => { if (!exiting) { e.Cancel = true; AppWindow.Hide(); } };

        timer = DispatcherQueue.CreateTimer();
        timer.Interval = TimeSpan.FromSeconds(5);
        timer.Tick += async (_, _) => { if (!busy) await Refresh(); };
        timer.Start();
        _ = Refresh();
    }

    void ShowWindow() { AppWindow.Show(); Activate(); }

    async Task Refresh()
    {
        var ts = Vpn.TailscaleOn();
        var ss = Vpn.HasWireGuard ? Vpn.SurfsharkOn() : Task.FromResult(false);
        tailscale = await ts;
        surfshark = await ss;
        Render();
    }

    void Render()
    {
        rendering = true;
        TailscaleSwitch.IsOn = tailscale;
        SurfsharkSwitch.IsOn = surfshark;
        rendering = false;

        TailscaleSwitch.IsEnabled = Vpn.HasTailscale && !busy;
        SurfsharkSwitch.IsEnabled = Vpn.HasWireGuard && Vpn.HasSurfsharkConf && !busy;
        Power.IsEnabled = !busy;
        Busy.IsActive = busy;
        PowerIcon.Opacity = busy ? 0.4 : 1;
        TailscaleGet.Visibility = Vpn.HasTailscale ? Visibility.Collapsed : Visibility.Visible;
        WireGuardGet.Visibility = Vpn.HasWireGuard ? Visibility.Collapsed : Visibility.Visible;
        TailscaleText.Text = !Vpn.HasTailscale ? "Non installato" : tailscale ? "Connesso alla tailnet" : "Spento";
        SurfsharkText.Text = !Vpn.HasWireGuard ? "Serve WireGuard per Windows" : !Vpn.HasSurfsharkConf ? "Nessuna configurazione" : surfshark ? (Vpn.Country() is string c ? $"Connesso da {c}" : "Traffico protetto") : "Spento";

        var (title, detail, top, bottom) = (tailscale, surfshark) switch
        {
            (true, true) => ("Tutto acceso", "Tailscale e Surfshark attivi insieme", Indigo, Teal),
            (true, false) => ("Tailscale attivo", "Connesso alla tua tailnet", Indigo, Indigo2),
            (false, true) => ("Surfshark attivo", "Il tuo traffico è protetto", Teal, Teal2),
            _ => ("Disconnesso", "Premi per accendere le VPN", Grey1, Grey2),
        };
        StatusTitle.Text = title;
        StatusDetail.Text = detail;
        tray.ToggleLabel = tailscale || surfshark ? "Spegni le VPN" : "Accendi le VPN";
        if (title != lastTitle)
        {
            PaintTop.To = top;
            PaintBottom.To = bottom;
            Paint.Begin();
            if (tailscale || surfshark) Pulse.Begin(); else { Pulse.Stop(); Halo.Opacity = 0; }
            tray.Update($"Vuppienne: {title}", lastTitle is null ? null : detail);
            lastTitle = title;
        }
    }

    async Task Apply(bool? wantTailscale, bool? wantSurfshark)
    {
        busy = true;
        Error.IsOpen = false;
        Render();
        try
        {
            var jobs = new List<Task>();
            if (wantTailscale is bool t && Vpn.HasTailscale) jobs.Add(Vpn.SetTailscale(t));
            if (wantSurfshark is bool s && Vpn.HasWireGuard && (Vpn.HasSurfsharkConf || !s)) jobs.Add(Vpn.SetSurfshark(s));
            await Task.WhenAll(jobs);
            await Task.Delay(1500); // the WireGuard service needs a moment to reach RUNNING
        }
        catch (Exception ex)
        {
            Error.Title = "Qualcosa non ha funzionato";
            Error.Message = ex.Message;
            Error.IsOpen = true;
        }
        busy = false;
        await Refresh();
    }

    async void Power_Click(object sender, RoutedEventArgs e)
    {
        if (busy) return;
        var on = !(tailscale || surfshark);
        await Apply(on, on);
    }

    async void Switch_Toggled(object sender, RoutedEventArgs e)
    {
        if (rendering || busy) return;
        if (sender == TailscaleSwitch) await Apply(TailscaleSwitch.IsOn, null);
        else await Apply(null, SurfsharkSwitch.IsOn);
    }

    async void Manual_Click(object sender, RoutedEventArgs e)
    {
        var key = new TextBox { Header = "Chiave privata", PlaceholderText = "Incolla la chiave privata di Surfshark", Text = Vpn.Saved(@"^\s*PrivateKey\s*=\s*(\S+)") ?? "" };
        var list = new ComboBox { Header = "Server", PlaceholderText = "Carico i server…", HorizontalAlignment = HorizontalAlignment.Stretch };
        var exclude = new ComboBox { Header = "Con il più veloce, escludi un paese", HorizontalAlignment = HorizontalAlignment.Stretch, Visibility = Visibility.Collapsed };
        list.SelectionChanged += (_, _) => exclude.Visibility = list.SelectedItem is Vpn.Server { Host: Vpn.FastestHost } ? Visibility.Visible : Visibility.Collapsed;
        var dialog = new ContentDialog
        {
            XamlRoot = Content.XamlRoot,
            Title = "Surfshark con la chiave",
            PrimaryButtonText = "Salva",
            CloseButtonText = "Annulla",
            DefaultButton = ContentDialogButton.Primary,
            Content = new StackPanel
            {
                Spacing = 14,
                Children =
                {
                    new TextBlock { Text = "Sul sito Surfshark: VPN → Configurazione manuale → WireGuard → genera una coppia di chiavi. Incolla la chiave privata e scegli il server.", TextWrapping = TextWrapping.Wrap },
                    key,
                    list,
                    exclude,
                },
            },
        };
        _ = LoadServers(list, exclude);
        if (await dialog.ShowAsync() != ContentDialogResult.Primary) return;
        try
        {
            if (list.SelectedItem is not Vpn.Server server) throw new Exception("Scegli un server.");
            if (server.Host == Vpn.FastestHost)
            {
                var country = exclude.SelectedIndex > 0 ? (string)exclude.SelectedItem : "";
                Vpn.ManualConf(key.Text, server); // checks the key before measuring
                if (surfshark) await Vpn.SetSurfshark(false); // measured outside the tunnel
                Vpn.SaveSurfshark(Vpn.ManualConf(key.Text, await Vpn.Fastest(country)), country);
            }
            else Vpn.SaveSurfshark(Vpn.ManualConf(key.Text, server));
        }
        catch (Exception ex)
        {
            Error.Title = "Configurazione non salvata";
            Error.Message = ex.Message;
            Error.IsOpen = true;
            return;
        }
        if (surfshark) await Apply(null, true); else Render();
    }

    static async Task LoadServers(ComboBox list, ComboBox exclude)
    {
        try
        {
            var servers = await Vpn.Servers();
            var fastest = new Vpn.Server("", "", Vpn.FastestHost, "");
            list.ItemsSource = servers.Prepend(fastest).ToList();
            var countries = servers.Select(s => s.Country).Distinct().ToList();
            exclude.ItemsSource = countries.Prepend("Nessuno").ToList();
            exclude.SelectedIndex = Math.Max(0, countries.IndexOf(Vpn.FastestExclude ?? "") + 1);
            var host = Vpn.Saved(@"^\s*Endpoint\s*=\s*([^:\s]+)");
            list.SelectedItem = Vpn.FastestExclude != null ? fastest
                : servers.FirstOrDefault(s => s.Host == host) ?? servers.FirstOrDefault(s => s.Host.StartsWith("it-mil"));
            list.PlaceholderText = "Scegli il server";
        }
        catch (Exception)
        {
            list.PlaceholderText = "Elenco server non disponibile: usa il file .conf";
        }
    }

    async void Import_Click(object sender, RoutedEventArgs e)
    {
        var file = Native.OpenFile(hWnd, "Configurazione WireGuard (*.conf)\0*.conf\0");
        if (file is null) return;
        try { Vpn.ImportSurfshark(file); }
        catch (Exception ex)
        {
            Error.Title = "Configurazione non valida";
            Error.Message = ex.Message;
            Error.IsOpen = true;
            return;
        }
        if (surfshark) await Apply(null, true); else Render();
    }
}
