using System.Diagnostics;
using System.Windows;
using System.Windows.Controls;
using Adawat.Core;
using Microsoft.Win32;
using ThemeMode = Adawat.Core.ThemeMode;

namespace Adawat.App;

/// <summary>Keys, where results go, compression defaults, startup and language.</summary>
public static class SettingsWindow
{
    private static ToolWindow? _open;

    public static void Present()
    {
        if (_open != null) { _open.Activate(); return; }
        _open = Make();
        _open.Closed += (_, _) => _open = null;
        _open.Present();
    }

    public static ToolWindow Make()
    {
        var settings = Settings.Current;
        var window = new ToolWindow("Adawat Settings", 500);
        var stack = new StackPanel();
        void Section(string title) { stack.Children.Add(UI.Text(title, 12, FontWeights.SemiBold, Theme.Ink).Pad(0, 6)); }
        Grid Row(string title, UIElement control)
        {
            var row = UI.Row(title, control, 34);
            row.Margin = new Thickness(0, 1, 0, 1);
            return row;
        }
        void Save() => settings.Save();
        (ModifierKey, string)[] keys = [(ModifierKey.Shift, "Shift"), (ModifierKey.Ctrl, "Ctrl"), (ModifierKey.Alt, "Alt"), (ModifierKey.None, "None")];

        Section("Appearance");
        stack.Children.Add(Row("Color theme", UI.Picker(
            [(ThemeMode.System, "System"), (ThemeMode.Light, "Light"), (ThemeMode.Dark, "Dark")],
            settings.Theme, mode => { settings.SetTheme(mode); Theme.SetMode(mode); })));
        stack.Children.Add(UI.Divider());

        Section("Shortcuts while dragging");
        stack.Children.Add(Row("Convert wheel", UI.Picker(keys, settings.ConvertKey, k => { settings.ConvertKey = k; Save(); })));
        stack.Children.Add(Row("Tools wheel", UI.Picker(keys, settings.ToolsKey, k => { settings.ToolsKey = k; Save(); })));
        stack.Children.Add(Row("Actions wheel", UI.Picker(keys, settings.ActionsKey, k => { settings.ActionsKey = k; Save(); })));
        stack.Children.Add(UI.Caption("Drag files anywhere, then press the key to open its wheel right away."));
        stack.Children.Add(UI.Divider());

        Section("Results");
        stack.Children.Add(Row("Save results", UI.Picker([(OutputLocation.NextToOriginal, "Next to the original"), (OutputLocation.Downloads, "Downloads folder"), (OutputLocation.Desktop, "Desktop")],
                                                             settings.OutputLocation, v => { settings.OutputLocation = v; Save(); })));
        stack.Children.Add(UI.Check("Show results in a Float", settings.ShowResultsInFloat, v => { settings.ShowResultsInFloat = v; Save(); }).Pad(0, 4));
        stack.Children.Add(UI.Check("Sound and haptic feedback", settings.PlaySounds, v => { settings.PlaySounds = v; Save(); }).Pad(0, 4));
        stack.Children.Add(UI.Divider());

        Section("Compression");
        stack.Children.Add(Row("Default preset", UI.Segmented([(CompressPreset.Light, "Light"), (CompressPreset.Balanced, "Balanced"), (CompressPreset.Strong, "Strong")],
                                                                 settings.CompressPreset, v => { settings.CompressPreset = v; Save(); })));
        stack.Children.Add(Row("Video", UI.Segmented([(VideoQuality.High, "High quality"), (VideoQuality.Balanced, "Balanced"), (VideoQuality.Small, "Smallest file")],
                                                        settings.VideoQuality, v => { settings.VideoQuality = v; Save(); })));
        stack.Children.Add(UI.Divider());

        Section(L10n.T("General"));
        stack.Children.Add(UI.Check(L10n.T("Start with Windows"), Startup.IsEnabled, Startup.Set).Pad(0, 4));
        stack.Children.Add(UI.Button("Check for Updates", async () =>
        {
            var result = await UpdateService.CheckAndDownloadAsync();
            var message = result.Message ?? "";
            if (result.UpdateAvailable && result.InstallerPath != null &&
                MessageBox.Show(window, $"{L10n.T(message)}\n\n{L10n.T("Launch installer now?")}", L10n.T("Adawat Update"),
                    MessageBoxButton.YesNo, MessageBoxImage.Information) == MessageBoxResult.Yes)
            {
                try { UpdateService.LaunchInstaller(result.InstallerPath); }
                catch { MessageBox.Show(window, L10n.T("The update installer could not be launched."), L10n.T("Adawat Update"), MessageBoxButton.OK, MessageBoxImage.Error); }
            }
            else
            {
                MessageBox.Show(window, L10n.T(message), L10n.T("Adawat Update"), MessageBoxButton.OK, MessageBoxImage.Information);
            }
        }).Pad(0, 4));
        var restart = UI.Button("Restart Now", () =>
        {
            Process.Start(new ProcessStartInfo(Environment.ProcessPath!) { UseShellExecute = true });
            Application.Current.Shutdown();
        });
        restart.Visibility = Visibility.Collapsed;
        stack.Children.Add(Row("Language", UI.Picker([("ar", "العربية"), ("en", "English")], settings.Language, v =>
        {
            settings.Language = v;
            Save();
            restart.Visibility = v != (L10n.IsArabic ? "ar" : "en") ? Visibility.Visible : Visibility.Collapsed;
        })));
        var restartRow = new DockPanel { LastChildFill = false };
        var note = UI.Caption("Adawat restarts to change the language.");
        DockPanel.SetDock(restart, Dock.Right);
        restartRow.Children.Add(restart);
        restartRow.Children.Add(note);
        note.SetBinding(UIElement.VisibilityProperty, new System.Windows.Data.Binding(nameof(Visibility)) { Source = restart });
        stack.Children.Add(restartRow);
        var ffmpeg = ProcessRunner.Find("ffmpeg");
        stack.Children.Add(UI.Caption(ffmpeg != null ? $"ffmpeg: {ffmpeg}" : "ffmpeg is not installed. Install it with: winget install ffmpeg").Pad(0, 8));

        window.Body = stack;
        window.Leading(UI.Button("Restore Defaults", () =>
        {
            var defaults = new Settings();
            settings.ConvertKey = defaults.ConvertKey; settings.ToolsKey = defaults.ToolsKey; settings.ActionsKey = defaults.ActionsKey;
            settings.OutputLocation = defaults.OutputLocation; settings.ShowResultsInFloat = defaults.ShowResultsInFloat; settings.PlaySounds = defaults.PlaySounds;
            settings.CompressPreset = defaults.CompressPreset; settings.VideoQuality = defaults.VideoQuality;
            settings.SetTheme(defaults.Theme);
            Theme.SetMode(settings.Theme);
            window.Close();
            Present();
        }));
        window.Trailing(UI.Button("Close", window.Close, primary: true));
        return window;
    }
}

/// <summary>Starting with Windows, through the per-user Run key (no administrator rights needed).</summary>
public static class Startup
{
    private const string Key = @"Software\Microsoft\Windows\CurrentVersion\Run";
    private const string ValueName = "Adawat";

    public static bool IsEnabled
    {
        get
        {
            using var key = Registry.CurrentUser.OpenSubKey(Key, false);
            return key?.GetValue(ValueName) is string;
        }
    }

    public static void Set(bool enabled)
    {
        using var key = Registry.CurrentUser.CreateSubKey(Key, true);
        if (enabled)
        {
            var executable = Environment.ProcessPath;
            if (string.IsNullOrWhiteSpace(executable)) return;
            key.SetValue(ValueName, $"\"{executable}\"");
        }
        else
        {
            key.DeleteValue(ValueName, false);
        }
    }
}
