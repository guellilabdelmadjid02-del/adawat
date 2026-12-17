using Microsoft.Win32;
using System.Windows;
using System.Windows.Media;
using Adawat.Core;
using ThemeMode = Adawat.Core.ThemeMode;

namespace Adawat.App;

/// <summary>Colours and type shared by every Windows window.</summary>
public static class Theme
{
    public static readonly Color AccentColor = Color.FromRgb(0x5B, 0x47, 0xE6);
    public static readonly SolidColorBrush Accent = new(AccentColor);
    public static readonly SolidColorBrush AccentSoft = new(Color.FromArgb(0x26, 0x5B, 0x47, 0xE6));
    public static readonly SolidColorBrush AccentHover = new(Color.FromRgb(0x52, 0x3F, 0xD8));
    public static readonly SolidColorBrush AccentPressed = new(Color.FromRgb(0x48, 0x36, 0xC4));
    public static readonly SolidColorBrush Mint = new(Color.FromRgb(0x7C, 0xF2, 0xC8));
    public static readonly SolidColorBrush Ink = new(Color.FromRgb(0x28, 0x2B, 0x29));
    public static readonly SolidColorBrush Muted = new(Color.FromRgb(0x75, 0x75, 0x75));
    public static readonly SolidColorBrush Surface = new(Color.FromRgb(0xFA, 0xFA, 0xFB));
    public static readonly SolidColorBrush MenuSurface = new(Color.FromRgb(0xFA, 0xFA, 0xFB));
    public static readonly SolidColorBrush MenuItemHover = new(Color.FromRgb(0xEC, 0xEE, 0xF2));
    public static readonly SolidColorBrush MenuBorder = new(Color.FromRgb(0xDA, 0xDC, 0xE0));
    public static readonly SolidColorBrush Card = new(Color.FromArgb(0x0B, 0, 0, 0));
    public static readonly SolidColorBrush InputSurface = new(Colors.White);
    public static readonly SolidColorBrush FloatingSurface = new(Color.FromArgb(0xF2, 0xFA, 0xFA, 0xFB));
    public static readonly SolidColorBrush HubSurface = new(Color.FromArgb(0xEE, 0xFF, 0xFF, 0xFF));
    public static readonly SolidColorBrush Hairline = new(Color.FromArgb(0x1A, 0, 0, 0));
    public static readonly SolidColorBrush Border = new(Color.FromRgb(0xDA, 0xDC, 0xE0));
    public static readonly SolidColorBrush ButtonFill = new(Color.FromArgb(0x14, 0, 0, 0));
    public static readonly SolidColorBrush ButtonHover = new(Color.FromArgb(0x1C, 0, 0, 0));
    public static readonly SolidColorBrush ButtonPressed = new(Color.FromArgb(0x24, 0, 0, 0));
    public static readonly SolidColorBrush SelectedSurface = new(Colors.White);
    public static readonly SolidColorBrush PetalFill = new(Color.FromArgb(0xF0, 0xF8, 0xF9, 0xFA));
    public static readonly SolidColorBrush PetalStroke = new(Color.FromArgb(0x38, 0x5D, 0x66, 0x66));
    public static readonly SolidColorBrush PetalHoverStroke = new(Color.FromArgb(0x70, 0x3E, 0x2E, 0xAA));
    public static readonly SolidColorBrush Disc = new(Color.FromArgb(0xB8, 0xEE, 0xF0, 0xF2));
    public static readonly Brush OnAccent = Brushes.White;

    public static readonly FontFamily Font = new("Segoe UI Variable Text, Segoe UI, Tahoma");
    public static readonly FontFamily Display = new("Segoe UI Variable Display, Segoe UI, Tahoma");
    public static readonly FontFamily Icons = new("Segoe Fluent Icons, Segoe MDL2 Assets");

    public static ThemeMode Mode { get; private set; } = ThemeMode.System;
    public static bool IsDark { get; private set; }
    public static event Action<ThemeMode, bool>? ThemeChanged;

    public static FlowDirection Direction => Core.L10n.IsRightToLeft ? FlowDirection.RightToLeft : FlowDirection.LeftToRight;

    static Theme()
    {
        SetMode(Settings.Current.Theme);
        SystemEvents.UserPreferenceChanged += SystemPreferenceChanged;
    }

    public static void SetMode(ThemeMode mode)
    {
        Mode = mode;
        IsDark = mode == ThemeMode.Dark || mode == ThemeMode.System && !UsesLightSystemTheme();

        Set(Ink, IsDark ? Color.FromRgb(0xF1, 0xF2, 0xF6) : Color.FromRgb(0x28, 0x2B, 0x29));
        Set(Muted, IsDark ? Color.FromRgb(0xA3, 0xA7, 0xB4) : Color.FromRgb(0x75, 0x75, 0x75));
        Set(Surface, IsDark ? Color.FromRgb(0x0D, 0x0E, 0x12) : Color.FromRgb(0xFA, 0xFA, 0xFB));
        Set(MenuSurface, IsDark ? Color.FromRgb(0x14, 0x16, 0x1D) : Color.FromRgb(0xFA, 0xFA, 0xFB));
        Set(MenuItemHover, IsDark ? Color.FromRgb(0x1E, 0x22, 0x2D) : Color.FromRgb(0xEC, 0xEE, 0xF2));
        Set(MenuBorder, IsDark ? Color.FromRgb(0x35, 0x38, 0x44) : Color.FromRgb(0xDA, 0xDC, 0xE0));
        Set(Card, IsDark ? Color.FromRgb(0x16, 0x18, 0x1F) : Color.FromArgb(0x0B, 0, 0, 0));
        Set(InputSurface, IsDark ? Color.FromRgb(0x16, 0x18, 0x1F) : Colors.White);
        Set(FloatingSurface, IsDark ? Color.FromArgb(0xF5, 0x0D, 0x0E, 0x12) : Color.FromArgb(0xF2, 0xFA, 0xFA, 0xFB));
        Set(HubSurface, IsDark ? Color.FromArgb(0xF4, 0x16, 0x18, 0x1F) : Color.FromArgb(0xEE, 0xFF, 0xFF, 0xFF));
        Set(Hairline, IsDark ? Color.FromRgb(0x35, 0x38, 0x44) : Color.FromArgb(0x1A, 0, 0, 0));
        Set(Border, IsDark ? Color.FromRgb(0x43, 0x47, 0x55) : Color.FromRgb(0xDA, 0xDC, 0xE0));
        Set(AccentSoft, Color.FromArgb(IsDark ? (byte)0x45 : (byte)0x26, AccentColor.R, AccentColor.G, AccentColor.B));
        Set(AccentHover, IsDark ? Color.FromRgb(0x75, 0x68, 0xF0) : Color.FromRgb(0x52, 0x3F, 0xD8));
        Set(AccentPressed, Color.FromRgb(0x48, 0x36, 0xC4));
        Set(ButtonFill, IsDark ? Color.FromRgb(0x20, 0x23, 0x2D) : Color.FromArgb(0x14, 0, 0, 0));
        Set(ButtonHover, IsDark ? Color.FromRgb(0x2B, 0x30, 0x3B) : Color.FromArgb(0x1C, 0, 0, 0));
        Set(ButtonPressed, IsDark ? Color.FromRgb(0x36, 0x3B, 0x4A) : Color.FromArgb(0x24, 0, 0, 0));
        Set(SelectedSurface, IsDark ? Color.FromRgb(0x27, 0x2B, 0x36) : Colors.White);
        Set(PetalFill, IsDark ? Color.FromArgb(0xF5, 0x16, 0x18, 0x1F) : Color.FromArgb(0xF0, 0xF8, 0xF9, 0xFA));
        Set(PetalStroke, IsDark ? Color.FromArgb(0x80, 0x58, 0x61, 0x72) : Color.FromArgb(0x38, 0x5D, 0x66, 0x66));
        Set(PetalHoverStroke, IsDark ? Color.FromArgb(0xB0, 0x75, 0x68, 0xF0) : Color.FromArgb(0x70, 0x3E, 0x2E, 0xAA));
        Set(Disc, IsDark ? Color.FromArgb(0xF0, 0x0D, 0x0E, 0x12) : Color.FromArgb(0xB8, 0xEE, 0xF0, 0xF2));
        ThemeChanged?.Invoke(mode, IsDark);
    }

    private static bool UsesLightSystemTheme()
    {
        using var key = Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize");
        return key?.GetValue("AppsUseLightTheme") is not int value || value != 0;
    }

    private static void SystemPreferenceChanged(object? sender, UserPreferenceChangedEventArgs e)
    {
        if (e.Category is not (UserPreferenceCategory.General or UserPreferenceCategory.Color)) return;
        var dispatcher = Application.Current?.Dispatcher;
        if (dispatcher == null || dispatcher.HasShutdownStarted || dispatcher.HasShutdownFinished) return;
        dispatcher.BeginInvoke(new Action(() =>
        {
            if (Mode == ThemeMode.System) SetMode(ThemeMode.System);
        }));
    }

    private static void Set(SolidColorBrush brush, Color color) => brush.Color = color;
}
