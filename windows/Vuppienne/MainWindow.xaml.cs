using Microsoft.UI;
using Microsoft.UI.Dispatching;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Windows.UI;
using WinRT.Interop;

namespace Vuppienne;

public sealed partial class MainWindow : Window
{
    static readonly Color Grey1 = Color.FromArgb(255, 0x1C, 0x22, 0x36), Grey2 = Color.FromArgb(255, 0x0B, 0x0F, 0x1C), Slate = Color.FromArgb(255, 0x3B, 0x44, 0x59);
    static readonly Color Indigo = Color.FromArgb(255, 0x5B, 0x6C, 0xFF), Indigo2 = Color.FromArgb(255, 0xA4, 0x6B, 0xFF);
    static readonly Color Teal = Color.FromArgb(255, 0x1F, 0xE5, 0xC9), Teal2 = Color.FromArgb(255, 0x1C, 0x9B, 0xFF);
    static readonly Color Coral = Color.FromArgb(255, 0xFF, 0x6B, 0x7A);
    static Color Alpha(Color c, byte a) => Color.FromArgb(a, c.R, c.G, c.B);
    static Microsoft.UI.Xaml.Media.SolidColorBrush Brush(Color c) => new(c);
    bool spinning;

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
        // the caption buttons follow the Windows theme, so with Windows in light mode they were black on the dark window
        var bar = AppWindow.TitleBar;
        bar.ButtonBackgroundColor = bar.ButtonInactiveBackgroundColor = Colors.Transparent;
        bar.ButtonForegroundColor = bar.ButtonHoverForegroundColor = bar.ButtonPressedForegroundColor = Colors.White;
        bar.ButtonInactiveForegroundColor = Alpha(Colors.White, 0x80);
        bar.ButtonHoverBackgroundColor = Alpha(Colors.White, 0x1A);
        bar.ButtonPressedBackgroundColor = Alpha(Colors.White, 0x33);
        AppWindow.SetIcon(Path.Combine(AppContext.BaseDirectory, "icon.ico"));
        var scale = Native.GetDpiForWindow(hWnd) / 96.0;
        AppWindow.Resize(new Windows.Graphics.SizeInt32((int)(480 * scale), (int)(820 * scale)));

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
        Drift.Begin();
        _ = Refresh();
        var (startup, startupTray) = Startup.Read();
        rendering = true;
        StartupSwitch.IsOn = startup;
        StartupTray.IsChecked = startupTray;
        StartupTray.IsEnabled = startup;
        rendering = false;
        CheckUpdate.Content = $"Cerca aggiornamenti · {Updater.Current}";
        _ = FindUpdate(quiet: true);
    }

    Updater.Release? update;

    async Task FindUpdate(bool quiet)
    {
        CheckUpdate.IsEnabled = false;
        try
        {
            update = await Updater.Check();
            if (update != null)
            {
                UpdateBar.Severity = InfoBarSeverity.Informational;
                UpdateBar.Title = "Aggiornamento disponibile";
                UpdateBar.Message = $"Versione {update.Version}";
                UpdateButton.Visibility = Visibility.Visible;
                UpdateBar.IsOpen = true;
            }
            else if (!quiet) ShowUpdateInfo($"Hai già l'ultima versione ({Updater.Current}).");
        }
        catch (Exception) { if (!quiet) ShowUpdateInfo("Non riesco a controllare gli aggiornamenti."); }
        CheckUpdate.IsEnabled = true;
    }

    void ShowUpdateInfo(string text)
    {
        UpdateBar.Title = text;
        UpdateBar.Message = "";
        UpdateButton.Visibility = Visibility.Collapsed;
        UpdateBar.IsOpen = true;
    }

    async void CheckUpdate_Click(object sender, RoutedEventArgs e) => await FindUpdate(quiet: false);

    async void Update_Click(object sender, RoutedEventArgs e)
    {
        if (update == null) return;
        UpdateButton.IsEnabled = false;
        UpdateBar.Message = "Scarico l'aggiornamento…";
        try
        {
            await Updater.Install(update);
            // the update script waits for this process to end, then restarts Vuppienne (the VPNs stay as they are)
            exiting = true;
            tray.Dispose();
            Application.Current.Exit();
        }
        catch (Exception ex)
        {
            UpdateBar.Severity = InfoBarSeverity.Error;
            UpdateBar.Message = ex.Message;
            UpdateButton.IsEnabled = true;
        }
    }

    void Startup_Changed(object sender, RoutedEventArgs e)
    {
        if (rendering) return;
        StartupTray.IsEnabled = StartupSwitch.IsOn;
        try { Startup.Set(StartupSwitch.IsOn, StartupTray.IsChecked == true); }
        catch (Exception ex)
        {
            Error.Title = "Avvio con Windows non cambiato";
            Error.Message = ex.Message;
            Error.IsOpen = true;
        }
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
        SurfsharkSwitch.IsEnabled = Vpn.HasWireGuard && Vpn.HasConf && !busy;
        Power.IsEnabled = !busy;
        Busy.IsActive = busy;
        // the ring turns while on, faster while working
        var spin = busy || tailscale || surfshark;
        Spin.SpeedRatio = busy ? 4 : 1;
        if (spin != spinning) { if (spin) Spin.Begin(); else Spin.Stop(); spinning = spin; }
        TailscaleCard.BorderBrush = Brush(tailscale ? Alpha(Indigo, 0x8C) : Alpha(Colors.White, 0x17));
        SurfsharkCard.BorderBrush = Brush(surfshark ? Alpha(Teal, 0x8C) : Alpha(Colors.White, 0x17));
        TailscaleCard.Background = Brush(tailscale ? Alpha(Indigo, 0x24) : Alpha(Colors.White, 0x0D));
        SurfsharkCard.Background = Brush(surfshark ? Alpha(Teal, 0x1C) : Alpha(Colors.White, 0x0D));
        PillDot.Fill = Brush(tailscale || surfshark ? Teal : Coral);
        PillText.Text = tailscale || surfshark ? "PROTETTO" : "SPENTO";
        PowerIcon.Opacity = busy ? 0.4 : 1;
        TailscaleGet.Visibility = Vpn.HasTailscale ? Visibility.Collapsed : Visibility.Visible;
        WireGuardGet.Visibility = Vpn.HasWireGuard ? Visibility.Collapsed : Visibility.Visible;
        TailscaleText.Text = !Vpn.HasTailscale ? "Non installato" : tailscale ? "Connesso alla tailnet" : "Spento";
        SurfsharkText.Text = !Vpn.HasWireGuard ? "Serve WireGuard per Windows" : !Vpn.HasConf ? "Nessuna configurazione" : (surfshark ? (Vpn.Country() is string c ? $"Connesso da {c}" : "Traffico protetto") : "Spento") + (!Vpn.Proton && Vpn.FastestExclude != null ? " · ⚡ il più veloce" : "");
        VpnName.Text = Vpn.Name;
        SwitchVpn.Content = $"Passa a {Vpn.Other}";
        SwitchVpn.Visibility = Vpn.Other != null ? Visibility.Visible : Visibility.Collapsed;
        SwitchVpn.IsEnabled = !busy;

        var (title, detail, top, bottom) = (tailscale, surfshark) switch
        {
            (true, true) => ("Tutto acceso", $"Tailscale e {Vpn.Name} attivi insieme", Indigo, Teal),
            (true, false) => ("Tailscale attivo", "Connesso alla tua tailnet", Indigo, Indigo2),
            (false, true) => ($"{Vpn.Name} attivo", "Il tuo traffico è protetto", Teal, Teal2),
            _ => ("Disconnesso", "Premi per accendere le VPN", Grey1, Grey2),
        };
        StatusTitle.Text = title;
        StatusDetail.Text = detail;
        tray.ToggleLabel = tailscale || surfshark ? "Spegni le VPN" : "Accendi le VPN";
        if (title != lastTitle)
        {
            var on = tailscale || surfshark;
            PaintTop.To = top;
            PaintBottom.To = bottom;
            PaintRingTop.To = on ? top : Colors.White;
            PaintRingBottom.To = on ? bottom : Colors.White;
            // gradient stops of radial brushes don't animate: set straight away
            HaloStop.Color = Alpha(top, 0xC0);
            AuroraA.Color = Alpha(on ? top : Slate, on ? (byte)0x90 : (byte)0x50);
            AuroraB.Color = Alpha(on ? bottom : Slate, on ? (byte)0x70 : (byte)0x40);
            Paint.Begin();
            Ring.Opacity = on ? 0.95 : 0.3;
            if (on) Pulse.Begin(); else { Pulse.Stop(); Halo.Opacity = 0; }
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
            if (wantSurfshark is bool s && Vpn.HasWireGuard && (Vpn.HasConf || !s)) jobs.Add(Vpn.SetSurfshark(s));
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
        var fastest = new ToggleSwitch { Header = "⚡ Il più veloce", OnContent = "Scelto di nuovo a ogni accensione", OffContent = "Server fisso", IsOn = Vpn.FastestExclude != null };
        var list = new ComboBox { Header = "Server", PlaceholderText = "Carico i server…", HorizontalAlignment = HorizontalAlignment.Stretch };
        var search = new TextBox { Header = "Escludi i paesi (anche più di uno)", PlaceholderText = "Cerca il paese" };
        var exclude = new ListView { SelectionMode = ListViewSelectionMode.Multiple, Height = 260 };
        var excluded = new HashSet<string>(Vpn.FastestExclude ?? []);
        var countries = new List<string>();
        var filling = false;
        // the list shows only the countries matching the search, so the choice is kept in "excluded"
        void Fill()
        {
            filling = true;
            exclude.ItemsSource = countries.Where(c => c.Contains(search.Text.Trim(), StringComparison.OrdinalIgnoreCase)).ToList();
            foreach (var c in countries.Where(excluded.Contains)) exclude.SelectedItems.Add(c);
            filling = false;
        }
        exclude.SelectionChanged += (_, a) =>
        {
            if (filling) return;
            foreach (string c in a.AddedItems) excluded.Add(c);
            foreach (string c in a.RemovedItems) excluded.Remove(c);
        };
        search.TextChanged += (_, _) => Fill();
        void Show()
        {
            list.Visibility = fastest.IsOn ? Visibility.Collapsed : Visibility.Visible;
            search.Visibility = exclude.Visibility = fastest.IsOn ? Visibility.Visible : Visibility.Collapsed;
        }
        fastest.Toggled += (_, _) => Show();
        Show();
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
                    new TextBlock { Text = "Sul sito Surfshark: VPN → Configurazione manuale → WireGuard → genera una coppia di chiavi. Incolla la chiave privata, poi scegli il più veloce o un server.", TextWrapping = TextWrapping.Wrap },
                    key,
                    fastest,
                    list,
                    search,
                    exclude,
                },
            },
        };
        _ = LoadServers();
        async Task LoadServers()
        {
            try
            {
                var servers = await Vpn.Servers();
                list.ItemsSource = servers;
                var host = Vpn.Saved(@"^\s*Endpoint\s*=\s*([^:\s]+)");
                list.SelectedItem = servers.FirstOrDefault(s => s.Host == host) ?? servers.FirstOrDefault(s => s.Host.StartsWith("it-mil"));
                list.PlaceholderText = "Scegli il server";
                countries = servers.Select(s => s.Country).Distinct().ToList();
                Fill();
            }
            catch (Exception)
            {
                list.PlaceholderText = "Elenco server non disponibile: usa il file .conf";
            }
        }
        if (await dialog.ShowAsync() != ContentDialogResult.Primary) return;
        busy = true;
        Render();
        try
        {
            if (fastest.IsOn)
            {
                Vpn.ManualConf(key.Text, new Vpn.Server("", "", "", "")); // checks the key before measuring
                if (surfshark) await Vpn.SetSurfshark(false); // measured outside the tunnel
                var skip = excluded.ToList();
                Vpn.SaveSurfshark(Vpn.ManualConf(key.Text, await Vpn.Fastest(skip)), skip);
            }
            else if (list.SelectedItem is Vpn.Server server) Vpn.SaveSurfshark(Vpn.ManualConf(key.Text, server));
            else throw new Exception("Scegli un server.");
        }
        catch (Exception ex)
        {
            Error.Title = "Configurazione non salvata";
            Error.Message = ex.Message;
            Error.IsOpen = true;
            busy = false;
            await Refresh();
            return;
        }
        busy = false;
        if (surfshark) await Apply(null, true); else await Refresh();
    }

    async void Import_Click(object sender, RoutedEventArgs e)
    {
        var file = Native.OpenFile(hWnd, "Configurazione WireGuard (*.conf)\0*.conf\0");
        if (file is null) return;
        try { Vpn.Import(file); }
        catch (Exception ex)
        {
            Error.Title = "Configurazione non valida";
            Error.Message = ex.Message;
            Error.IsOpen = true;
            return;
        }
        if (surfshark) await Apply(null, true); else Render();
    }

    /// Back to the other saved config: Surfshark or Proton VPN.
    async void SwitchVpn_Click(object sender, RoutedEventArgs e)
    {
        if (busy) return;
        Vpn.UseProton(!Vpn.Proton);
        if (surfshark) await Apply(null, true); else Render();
    }
}
