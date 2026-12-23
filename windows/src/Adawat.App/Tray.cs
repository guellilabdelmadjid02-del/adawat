using System.Windows;
using System.Windows.Controls;
using System.Windows.Media.Imaging;
using Adawat.Core;
using H.NotifyIcon;

namespace Adawat.App;

/// <summary>The icon next to the clock and its menu, the counterpart of the Mac app's menu bar item.</summary>
public sealed class Tray : IDisposable
{
    private readonly TaskbarIcon _icon;

    public Tray()
    {
        var settings = Settings.Current;
        _icon = new TaskbarIcon
        {
            ToolTipText = L10n.T($"Drag files, then press {Key(settings.ConvertKey)}, {Key(settings.ToolsKey)} or {Key(settings.ActionsKey)}"),
            IconSource = new BitmapImage(new Uri("pack://application:,,,/Assets/Adawat.ico")),
            ContextMenu = Menu(),
            NoLeftClickDelay = true,
        };
        _icon.TrayLeftMouseUp += (_, _) => _icon.ContextMenu!.IsOpen = true;
        _icon.ForceCreate(enablesEfficiencyMode: false);
        Theme.ThemeChanged += OnThemeChanged;
    }

    public static string Key(ModifierKey key) => key switch { ModifierKey.Shift => "Shift", ModifierKey.Ctrl => "Ctrl", ModifierKey.Alt => "Alt", _ => "—" };

    private static ContextMenu Menu()
    {
        var menu = new ContextMenu { FlowDirection = Theme.Direction, FontFamily = Theme.Font };
        MenuItem Item(string title, Action action, string? icon = null)
        {
            var item = new MenuItem { Header = L10n.T(title) };
            if (icon != null) item.Icon = new TextBlock
            {
                Text = icon, FontFamily = Theme.Icons, FontSize = 14, Foreground = Theme.Ink,
                Background = System.Windows.Media.Brushes.Transparent, VerticalAlignment = VerticalAlignment.Center,
            };
            item.Click += (_, _) => action();
            return item;
        }
        var hint = new MenuItem { Header = L10n.T("Adawat — drag files, then press a modifier key"), IsEnabled = false };
        menu.Items.Add(hint);
        menu.Items.Add(new Separator());
        menu.Items.Add(Item("New Float", () => Floats.Create([]), ""));
        menu.Items.Add(Item("PDF Editor…", () => ToolWindows.Open("pdf-editor", []), ""));
        menu.Items.Add(Item("Check for Updates…", async () =>
        {
            var result = await UpdateService.CheckAndDownloadAsync();
            if (result.UpdateAvailable && result.InstallerPath != null &&
                System.Windows.MessageBox.Show($"{L10n.T(result.Message ?? "")}\n\n{L10n.T("Launch installer now?")}",
                    L10n.T("Adawat Update"), MessageBoxButton.YesNo, MessageBoxImage.Information) == MessageBoxResult.Yes)
            {
                try { UpdateService.LaunchInstaller(result.InstallerPath); }
                catch { System.Windows.MessageBox.Show(L10n.T("The update installer could not be launched."), L10n.T("Adawat Update"), MessageBoxButton.OK, MessageBoxImage.Error); }
            }
            else
            {
                System.Windows.MessageBox.Show(L10n.T(result.Message ?? ""), L10n.T("Adawat Update"), MessageBoxButton.OK, MessageBoxImage.Information);
            }
        }, ""));
        var closeFloats = Item("Close All Floats", Floats.CloseAll, "");
        menu.Items.Add(closeFloats);
        var qr = Item("Create QR Code…", () => ToolWindows.Open("qr", []), "");
        qr.InputGestureText = "Ctrl+Alt+Q";
        menu.Items.Add(qr);
        menu.Items.Add(new Separator());
        menu.Items.Add(Item("Welcome Guide…", WelcomeWindow.Present, ""));
        menu.Items.Add(Item("Settings…", SettingsWindow.Present, ""));
        menu.Items.Add(new Separator());
        menu.Items.Add(Item("Exit Adawat", () => Application.Current.Shutdown(), ""));
        menu.Opened += (_, _) => closeFloats.IsEnabled = Floats.Any;
        return menu;
    }

    private void OnThemeChanged(Adawat.Core.ThemeMode _, bool __)
    {
        if (Application.Current == null) return;
        Application.Current.Dispatcher.BeginInvoke(new Action(() =>
        {
            _icon.ContextMenu = Menu();
        }));
    }

    public void Dispose()
    {
        Theme.ThemeChanged -= OnThemeChanged;
        _icon.Dispose();
    }
}
