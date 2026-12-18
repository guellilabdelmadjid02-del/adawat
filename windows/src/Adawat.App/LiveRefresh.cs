using System.IO;
using System.Windows;

namespace Adawat.App;

/// <summary>Debounced filesystem and overlay refresh notifications for live Dev tools.</summary>
public static class LiveRefresh
{
    public static event Action<string>? LogChanged;
    public static event Action<string>? PdfChanged;
    public static event Action<string>? OverlaysChanged;

    private static FileSystemWatcher? _logWatcher;
    private static readonly object Gate = new();
    private static System.Threading.Timer? _logTimer;

    public static void Start(string logPath)
    {
        if (_logWatcher != null) return;
        var folder = Path.GetDirectoryName(logPath);
        if (string.IsNullOrEmpty(folder)) return;
        Directory.CreateDirectory(folder);
        _logWatcher = new FileSystemWatcher(folder, Path.GetFileName(logPath))
        {
            NotifyFilter = NotifyFilters.LastWrite | NotifyFilters.Size | NotifyFilters.CreationTime,
            EnableRaisingEvents = true,
        };
        _logWatcher.Changed += (_, _) => ScheduleLog(logPath);
        _logWatcher.Created += (_, _) => ScheduleLog(logPath);
        _logWatcher.Renamed += (_, _) => ScheduleLog(logPath);
    }

    private static void ScheduleLog(string logPath)
    {
        lock (Gate)
        {
            _logTimer?.Dispose();
            _logTimer = new System.Threading.Timer(_ =>
            {
                var dispatcher = Application.Current?.Dispatcher;
                if (dispatcher == null) return;
                _ = dispatcher.InvokeAsync(() => LogChanged?.Invoke(logPath));
            }, null, 180, Timeout.Infinite);
        }
    }

    public static FileSystemWatcher WatchPdf(string pdfPath, Action<string> changed)
    {
        var folder = Path.GetDirectoryName(pdfPath);
        var watcher = new FileSystemWatcher(folder ?? ".", Path.GetFileName(pdfPath))
        {
            NotifyFilter = NotifyFilters.LastWrite | NotifyFilters.Size,
            EnableRaisingEvents = true,
        };
        watcher.Changed += (_, _) =>
        {
            var dispatcher = Application.Current?.Dispatcher;
            if (dispatcher != null) _ = dispatcher.InvokeAsync(() => changed(pdfPath));
        };
        return watcher;
    }

    public static void NotifyPdfChanged(string pdfPath) =>
        Application.Current?.Dispatcher.InvokeAsync(() => PdfChanged?.Invoke(pdfPath));

    public static void NotifyOverlaysChanged(string pdfPath) =>
        Application.Current?.Dispatcher.InvokeAsync(() => OverlaysChanged?.Invoke(pdfPath));

    public static void Stop()
    {
        _logWatcher?.Dispose();
        _logWatcher = null;
        _logTimer?.Dispose();
        _logTimer = null;
    }
}
