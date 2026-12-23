using Microsoft.UI;
using Microsoft.UI.Dispatching;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;
using Microsoft.UI.Xaml.Media.Animation;
using Windows.UI;
using WinRT.Interop;

namespace Vuppienne;

public sealed partial class MainWindow : Window
{
    static readonly Color Gold = Color.FromArgb(255, 0xFF, 0xD8, 0x4D), GoldStrong = Color.FromArgb(255, 0xFF, 0xB8, 0x00), OnGold = Color.FromArgb(255, 0x16, 0x10, 0x06);
    static readonly Color SurfaceHigher = Color.FromArgb(255, 0x24, 0x20, 0x16), Surface = Color.FromArgb(255, 0x11, 0x10, 0x0D);
    static readonly Color Line = Color.FromArgb(0x29, 0xFF, 0xDC, 0x80), Ivory = Color.FromArgb(255, 0xFF, 0xFA, 0xF0);
    static readonly Color Muted = Color.FromArgb(255, 0xB8, 0xAA, 0x8D), Success = Color.FromArgb(255, 0xA8, 0xF0, 0xB0);
    /// Off when Windows is set to show no animations.
    static readonly bool Animate = new Windows.UI.ViewManagement.UISettings().AnimationsEnabled;
    static Color Alpha(Color c, byte a) => Color.FromArgb(a, c.R, c.G, c.B);
    static Microsoft.UI.Xaml.Media.Brush Themed(string key) => (Microsoft.UI.Xaml.Media.Brush)Application.Current.Resources[key];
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
        bar.PreferredHeightOption = TitleBarHeightOption.Tall;
        bar.ButtonBackgroundColor = bar.ButtonInactiveBackgroundColor = Colors.Transparent;
        bar.ButtonForegroundColor = bar.ButtonHoverForegroundColor = bar.ButtonPressedForegroundColor = Ivory;
        bar.ButtonInactiveForegroundColor = Alpha(Ivory, 0x80);
        bar.ButtonHoverBackgroundColor = Alpha(Gold, 0x24);
        bar.ButtonPressedBackgroundColor = Alpha(Gold, 0x40);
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
        if (Animate) { Drift.Begin(); Dust(); }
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

    /// Ivory grains rising slowly over the background.
    void Dust()
    {
        var random = new Random(7);
        for (var i = 0; i < 26; i++)
        {
            var size = 1.5 + random.NextDouble() * 3;
            var move = new Microsoft.UI.Xaml.Media.TranslateTransform();
            var grain = new Microsoft.UI.Xaml.Shapes.Ellipse { Width = size, Height = size, Fill = Brush(Color.FromArgb(255, 0xFF, 0xF0, 0xAD)), Opacity = 0, RenderTransform = move };
            Sky.Children.Add(grain);
            var x = random.NextDouble();
            Sky.SizeChanged += (_, e) => Canvas.SetLeft(grain, x * e.NewSize.Width);
            var time = TimeSpan.FromSeconds(18 + random.NextDouble() * 16);
            var rise = new DoubleAnimation { From = 1000, To = -20, Duration = time };
            var glow = new DoubleAnimation { From = 0, To = 0.15 + random.NextDouble() * 0.3, Duration = time / 2, AutoReverse = true };
            Storyboard.SetTarget(rise, move);
            Storyboard.SetTargetProperty(rise, "Y");
            Storyboard.SetTarget(glow, grain);
            Storyboard.SetTargetProperty(glow, "Opacity");
            var story = new Storyboard { RepeatBehavior = RepeatBehavior.Forever, Children = { rise, glow } };
            story.Begin();
            story.Seek(time * random.NextDouble()); // already spread over the window at start
        }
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
        // the rings turn while on, faster while working
        var spin = Animate && (busy || tailscale || surfshark);
        Spin.SpeedRatio = busy ? 4 : 1;
        if (spin != spinning) { if (spin) Spin.Begin(); else Spin.Stop(); spinning = spin; }
        Light(TailscaleCard, TailscaleTile, TailscaleIcon, OuterRing, tailscale);
        Light(SurfsharkCard, SurfsharkTile, SurfsharkIcon, InnerRing, surfshark);
        var pill = tailscale || surfshark ? Success : Muted;
        PillDot.Fill = PillText.Foreground = Brush(pill);
        Pill.Background = Brush(Alpha(pill, 0x24));
        Pill.BorderBrush = Brush(Alpha(pill, 0x52));
        PillText.Text = tailscale || surfshark ? "Protetto" : "Spento";
        PowerIcon.Opacity = busy ? 0.4 : 1;
        TailscaleGet.Visibility = Vpn.HasTailscale ? Visibility.Collapsed : Visibility.Visible;
        WireGuardGet.Visibility = Vpn.HasWireGuard ? Visibility.Collapsed : Visibility.Visible;
        TailscaleText.Text = !Vpn.HasTailscale ? "Non installato" : tailscale ? "Connesso alla tailnet" : "Spento";
        SurfsharkText.Text = !Vpn.HasWireGuard ? "Serve WireGuard per Windows" : !Vpn.HasConf ? "Nessuna configurazione" : (surfshark ? (Vpn.Country() is string c ? $"Connesso da {c}" : "Traffico protetto") : "Spento") + (!Vpn.Proton && Vpn.FastestExclude != null ? " · ⚡ il più veloce" : "");
        VpnName.Text = Vpn.Name;
        SwitchVpn.Content = $"Passa a {Vpn.Other}";
        SwitchVpn.Visibility = Vpn.Other != null ? Visibility.Visible : Visibility.Collapsed;
        SwitchVpn.IsEnabled = !busy;

        var (title, detail) = (tailscale, surfshark) switch
        {
            (true, true) => ("Tutto acceso", $"Tailscale e {Vpn.Name} attivi insieme"),
            (true, false) => ("Tailscale attivo", "Connesso alla tua tailnet"),
            (false, true) => ($"{Vpn.Name} attivo", "Il tuo traffico è protetto"),
            _ => ("Disconnesso", "Premi per accendere le VPN"),
        };
        var on = tailscale || surfshark;
        // when on, the last word goes gold
        var last = on ? title.LastIndexOf(' ') : title.Length;
        StatusTitle.Text = title[..last];
        StatusWord.Text = title[last..].Trim();
        StatusGold.Visibility = on ? Visibility.Visible : Visibility.Collapsed;
        StatusDetail.Text = detail;
        tray.ToggleLabel = tailscale || surfshark ? "Spegni le VPN" : "Accendi le VPN";
        if (title != lastTitle)
        {
            PaintTop.To = on ? Gold : SurfaceHigher;
            PaintBottom.To = on ? GoldStrong : Surface;
            Paint.Begin();
            PowerIcon.Foreground = Busy.Foreground = Brush(on ? OnGold : Gold);
            Halo.Opacity = on ? 1 : 0.3;
            Nebulae.Opacity = on ? 1 : 0.5;
            if (on && Animate) Underline.Begin();
            tray.Update($"D Net: {title}", lastTitle is null ? null : detail);
            lastTitle = title;
        }
    }

    /// A VPN's card and its ring around the power button: gold while on.
    void Light(Border card, Border tile, FontIcon icon, UIElement ring, bool on)
    {
        card.BorderBrush = Brush(on ? Alpha(Gold, 0x99) : Line);
        tile.Background = on ? Themed("Gold") : Brush(SurfaceHigher);
        icon.Foreground = Brush(on ? OnGold : Gold);
        ring.Opacity = on ? 1 : 0;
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
            Background = Themed("BgElevated"),
            BorderBrush = Themed("LineStrong"),
            CornerRadius = new(26),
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
        foreach (var (name, value) in (ResourceDictionary)Application.Current.Resources["DialogResources"]) dialog.Resources[name] = value;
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
