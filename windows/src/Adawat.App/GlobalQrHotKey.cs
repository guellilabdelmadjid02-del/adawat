using System.Windows.Interop;

namespace Adawat.App;

/// <summary>Ctrl+Alt+Q opens the QR generator even when Adawat is in the tray.</summary>
internal sealed class GlobalQrHotKey : IDisposable
{
    private const int HotKeyId = 0x4157;
    private const int WmHotKey = 0x0312;
    private const uint ModAlt = 0x0001, ModControl = 0x0002, ModNoRepeat = 0x4000;
    private readonly HwndSource _source;
    private readonly bool _registered;

    public GlobalQrHotKey()
    {
        _source = new HwndSource(new HwndSourceParameters("Adawat QR Hotkey") { Width = 0, Height = 0, WindowStyle = 0 });
        _source.AddHook(HandleMessage);
        _registered = Native.RegisterHotKey(_source.Handle, HotKeyId, ModAlt | ModControl | ModNoRepeat, (uint)'Q');
        if (!_registered) Log.Write("Ctrl+Alt+Q is unavailable; another app may already use it");
    }

    private IntPtr HandleMessage(IntPtr hwnd, int message, IntPtr wParam, IntPtr lParam, ref bool handled)
    {
        if (message == WmHotKey && wParam.ToInt32() == HotKeyId)
        {
            ToolWindows.Open("qr", []);
            handled = true;
        }
        return IntPtr.Zero;
    }

    public void Dispose()
    {
        if (_registered) Native.UnregisterHotKey(_source.Handle, HotKeyId);
        _source.RemoveHook(HandleMessage);
        _source.Dispose();
    }
}
