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
    private static SolidColorBrush _accent = new(AccentColor);
    private static SolidColorBrush _accentSoft = new(Color.FromArgb(0x26, 0x5B, 0x47, 0xE6));
    private static SolidColorBrush _accentHover = new(Color.FromRgb(0x52, 0x3F, 0xD8));
    private static SolidColorBrush _accentPressed = new(Color.FromRgb(0x48, 0x36, 0xC4));
    private static SolidColorBrush _mint = new(Color.FromRgb(0x7C, 0xF2, 0xC8));
    private static SolidColorBrush _ink = new(Color.FromRgb(0x28, 0x2B, 0x29));
    private static SolidColorBrush _muted = new(Color.FromRgb(0x75, 0x75, 0x75));
    private static SolidColorBrush _surface = new(Color.FromRgb(0xFA, 0xFA, 0xFB));
    private static SolidColorBrush _menuSurface = new(Color.FromRgb(0xFA, 0xFA, 0xFB));
    private static SolidColorBrush _menuItemHover = new(Color.FromRgb(0xEC, 0xEE, 0xF2));
    private static SolidColorBrush _menuBorder = new(Color.FromRgb(0xDA, 0xDC, 0xE0));
    private static SolidColorBrush _card = new(Color.FromArgb(0x0B, 0, 0, 0));
    private static SolidColorBrush _inputSurface = new(Colors.White);
    private static SolidColorBrush _floatingSurface = new(Color.FromArgb(0xF2, 0xFA, 0xFA, 0xFB));
    private static SolidColorBrush _hubSurface = new(Color.FromArgb(0xEE, 0xFF, 0xFF, 0xFF));
    private static SolidColorBrush _hairline = new(Color.FromArgb(0x1A, 0, 0, 0));
    private static SolidColorBrush _border = new(Color.FromRgb(0xDA, 0xDC, 0xE0));
    private static SolidColorBrush _buttonFill = new(Color.FromArgb(0x14, 0, 0, 0));
    private static SolidColorBrush _buttonHover = new(Color.FromArgb(0x1C, 0, 0, 0));
    private static SolidColorBrush _buttonPressed = new(Color.FromArgb(0x24, 0, 0, 0));
    private static SolidColorBrush _selectedSurface = new(Colors.White);
    private static SolidColorBrush _petalFill = new(Color.FromArgb(0xF0, 0xF8, 0xF9, 0xFA));
    private static SolidColorBrush _petalStroke = new(Color.FromArgb(0x38, 0x5D, 0x66, 0x66));
    private static SolidColorBrush _petalHoverStroke = new(Color.FromArgb(0x70, 0x3E, 0x2E, 0xAA));
    private static SolidColorBrush _disc = new(Color.FromArgb(0xB8, 0xEE, 0xF0, 0xF2));

    public static SolidColorBrush Accent => _accent;
    public static SolidColorBrush AccentSoft => _accentSoft;
    public static SolidColorBrush AccentHover => _accentHover;
    public static SolidColorBrush AccentPressed => _accentPressed;
    public static SolidColorBrush Mint => _mint;
    public static SolidColorBrush Ink => _ink;
    public static SolidColorBrush Muted => _muted;
    public static SolidColorBrush Surface => _surface;
    public static SolidColorBrush MenuSurface => _menuSurface;
    public static SolidColorBrush MenuItemHover => _menuItemHover;
    public static SolidColorBrush MenuBorder => _menuBorder;
    public static SolidColorBrush Card => _card;
    public static SolidColorBrush InputSurface => _inputSurface;
    public static SolidColorBrush FloatingSurface => _floatingSurface;
    public static SolidColorBrush HubSurface => _hubSurface;
    public static SolidColorBrush Hairline => _hairline;
    public static SolidColorBrush Border => _border;
    public static SolidColorBrush ButtonFill => _buttonFill;
    public static SolidColorBrush ButtonHover => _buttonHover;
    public static SolidColorBrush ButtonPressed => _buttonPressed;
    public static SolidColorBrush SelectedSurface => _selectedSurface;
    public static SolidColorBrush PetalFill => _petalFill;
    public static SolidColorBrush PetalStroke => _petalStroke;
    public static SolidColorBrush PetalHoverStroke => _petalHoverStroke;
    public static SolidColorBrush Disc => _disc;
    public static readonly Brush OnAccent = Brushes.White;

    public static readonly FontFamily Font = new("Segoe UI Variable Text, Segoe UI, Tahoma");
    public static readonly FontFamily Display = new("Segoe UI Variable Display, Segoe UI, Tahoma");
    public static readonly FontFamily Icons = new("Segoe Fluent Icons, Segoe MDL2 Assets");

    public static ThemeMode Mode { get; private set; } = ThemeMode.System;
    public static bool IsDark { get; private set; }
    public static event Action<ThemeMode, bool>? ThemeChanged;
    public static event Action<double>? GlassOpacityChanged;
    public static double GlassOpacity { get; private set; } = Settings.Current.GlassOpacity;

    public static LinearGradientBrush GlassGradient(bool dark)
    {
        var top = dark ? Color.FromArgb((byte)(0xE0 * GlassOpacity), 0x42, 0x49, 0x58)
                        : Color.FromArgb((byte)(0xF2 * GlassOpacity), 0xFF, 0xFF, 0xFF);
        var middle = dark ? Color.FromArgb((byte)(0xD2 * GlassOpacity), 0x1D, 0x21, 0x2A)
                          : Color.FromArgb((byte)(0xEC * GlassOpacity), 0xF7, 0xF9, 0xFC);
        var bottom = dark ? Color.FromArgb((byte)(0xEC * GlassOpacity), 0x10, 0x12, 0x18)
                          : Color.FromArgb((byte)(0xF2 * GlassOpacity), 0xE9, 0xED, 0xF3);
        var gradient = new LinearGradientBrush(top, bottom, new Point(0.5, 0), new Point(0.5, 1));
        gradient.GradientStops.Insert(1, new GradientStop(middle, 0.42));
        gradient.Freeze();
        return gradient;
    }

    public static SolidColorBrush RimBrush(bool dark)
    {
        var rim = dark ? Color.FromArgb(0xC8, 0xE6, 0xEC, 0xFF)
                       : Color.FromArgb(0xD0, 0xFF, 0xFF, 0xFF);
        var brush = new SolidColorBrush(rim);
        brush.Freeze();
        return brush;
    }

    public static FlowDirection Direction => Core.L10n.IsRightToLeft ? FlowDirection.RightToLeft : FlowDirection.LeftToRight;

    static Theme()
    {
        GlassOpacity = Math.Clamp(Settings.Current.GlassOpacity, 0.55, 1.00);
        SetMode(Settings.Current.Theme);
        SystemEvents.UserPreferenceChanged += SystemPreferenceChanged;
    }

    public static void SetMode(ThemeMode mode)
    {
        Mode = mode;
        IsDark = mode == ThemeMode.Dark || mode == ThemeMode.System && !UsesLightSystemTheme();
        var oldInk = _ink.Color;
        var oldMuted = _muted.Color;

        Set(ref _ink, IsDark ? Color.FromRgb(0xF1, 0xF2, 0xF6) : Color.FromRgb(0x28, 0x2B, 0x29));
        Set(ref _muted, IsDark ? Color.FromRgb(0xA3, 0xA7, 0xB4) : Color.FromRgb(0x75, 0x75, 0x75));
        Set(ref _surface, IsDark ? Color.FromRgb(0x0D, 0x0E, 0x12) : Color.FromRgb(0xFA, 0xFA, 0xFB));
        Set(ref _menuSurface, IsDark ? Color.FromRgb(0x14, 0x16, 0x1D) : Color.FromRgb(0xFA, 0xFA, 0xFB));
        Set(ref _menuItemHover, IsDark ? Color.FromRgb(0x1E, 0x22, 0x2D) : Color.FromRgb(0xEC, 0xEE, 0xF2));
        Set(ref _menuBorder, IsDark ? Color.FromRgb(0x35, 0x38, 0x44) : Color.FromRgb(0xDA, 0xDC, 0xE0));
        Set(ref _card, IsDark ? Color.FromRgb(0x16, 0x18, 0x1F) : Color.FromArgb(0x0B, 0, 0, 0));
        Set(ref _inputSurface, IsDark ? Color.FromRgb(0x16, 0x18, 0x1F) : Colors.White);
        Set(ref _floatingSurface, IsDark ? Color.FromArgb(0xF5, 0x0D, 0x0E, 0x12) : Color.FromArgb(0xF2, 0xFA, 0xFA, 0xFB));
        Set(ref _hubSurface, IsDark ? Color.FromArgb(0xF4, 0x16, 0x18, 0x1F) : Color.FromArgb(0xEE, 0xFF, 0xFF, 0xFF));
        Set(ref _hairline, IsDark ? Color.FromRgb(0x35, 0x38, 0x44) : Color.FromArgb(0x1A, 0, 0, 0));
        Set(ref _border, IsDark ? Color.FromRgb(0x43, 0x47, 0x55) : Color.FromRgb(0xDA, 0xDC, 0xE0));
        Set(ref _accentSoft, Color.FromArgb(IsDark ? (byte)0x45 : (byte)0x26, AccentColor.R, AccentColor.G, AccentColor.B));
        Set(ref _accentHover, IsDark ? Color.FromRgb(0x75, 0x68, 0xF0) : Color.FromRgb(0x52, 0x3F, 0xD8));
        Set(ref _accentPressed, Color.FromRgb(0x48, 0x36, 0xC4));
        Set(ref _buttonFill, IsDark ? Color.FromRgb(0x20, 0x23, 0x2D) : Color.FromRgb(0xF1, 0xF3, 0xF7));
        Set(ref _buttonHover, IsDark ? Color.FromRgb(0x2B, 0x30, 0x3B) : Color.FromRgb(0xE6, 0xE9, 0xEF));
        Set(ref _buttonPressed, IsDark ? Color.FromRgb(0x36, 0x3B, 0x4A) : Color.FromRgb(0xDA, 0xDE, 0xE6));
        Set(ref _selectedSurface, IsDark ? Color.FromRgb(0x27, 0x2B, 0x36) : Color.FromRgb(0xE2, 0xE5, 0xEA));
        Set(ref _petalFill, IsDark ? Color.FromArgb(0xF5, 0x16, 0x18, 0x1F) : Color.FromArgb(0xF0, 0xF8, 0xF9, 0xFA));
        Set(ref _petalStroke, IsDark ? Color.FromArgb(0x80, 0x58, 0x61, 0x72) : Color.FromArgb(0x38, 0x5D, 0x66, 0x66));
        Set(ref _petalHoverStroke, IsDark ? Color.FromArgb(0xB0, 0x75, 0x68, 0xF0) : Color.FromArgb(0x70, 0x3E, 0x2E, 0xAA));
        Set(ref _disc, IsDark ? Color.FromArgb(0xF0, 0x0D, 0x0E, 0x12) : Color.FromArgb(0xB8, 0xEE, 0xF0, 0xF2));
        var application = Application.Current;
        if (application != null)
        {
            var dispatcher = application.Dispatcher;
            if (!dispatcher.HasShutdownStarted && !dispatcher.HasShutdownFinished)
            {
                dispatcher.BeginInvoke(new Action(() => UI.RefreshTheme(application, oldInk, oldMuted)));
            }
        }
        ThemeChanged?.Invoke(mode, IsDark);
    }

    public static void SetGlassOpacity(double opacity)
    {
        GlassOpacity = Math.Clamp(opacity, 0.55, 1.00);
        var application = Application.Current;
        if (application != null)
        {
            var dispatcher = application.Dispatcher;
            if (!dispatcher.HasShutdownStarted && !dispatcher.HasShutdownFinished)
                dispatcher.BeginInvoke(new Action(() => UI.RefreshTheme(application, _ink.Color, _muted.Color)));
        }
        GlassOpacityChanged?.Invoke(GlassOpacity);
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

    private static void Set(ref SolidColorBrush brush, Color color)
    {
        if (!brush.IsFrozen)
        {
            brush.Color = color;
            return;
        }
        brush = new SolidColorBrush(color);
    }
}
