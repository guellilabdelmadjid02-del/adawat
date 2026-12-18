using System.Diagnostics;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text.Json;
using Adawat.Core;

namespace Adawat.App;

public sealed record UpdateCheckResult(bool UpdateAvailable, string CurrentVersion, string LatestVersion, string? InstallerPath, string? Message);

/// <summary>Serializes update checks and installer downloads across UI actions and app processes.</summary>
public static class UpdateService
{
    private const string ReleasesUrl = "https://api.github.com/repos/guellilabdelmadjid02-del/adawat/releases/latest";
    private const string MutexName = @"Local\AdawatUpdateService";
    private static readonly SemaphoreSlim Gate = new(1, 1);
    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(30) };
    private static int _requestGeneration;
    private static int _installerLaunched;

    public static async Task<UpdateCheckResult> CheckAndDownloadAsync()
    {
        var request = Interlocked.Increment(ref _requestGeneration);
        await Gate.WaitAsync();
        try
        {
            if (Interlocked.CompareExchange(ref _requestGeneration, request, request) != request)
            {
                Log.Write("update check skipped: newer update request started");
                return LocalResult("Update check skipped because a newer request started.");
            }
            return await Task.Run(() => CheckAndDownloadCore(request));
        }
        finally
        {
            Gate.Release();
        }
    }

    private static UpdateCheckResult CheckAndDownloadCore(int request)
    {
        var current = typeof(UpdateService).Assembly.GetName().Version ?? new Version(1, 0, 0);
        var currentText = $"{current.Major}.{current.Minor}.{current.Build}";
        if (IsLiveDevBuild() && !IsExplicitLocalTest())
        {
            Log.Write("update check skipped: live-dev/local build; remote updates disabled");
            return new(false, currentText, "", null, "Live-dev build: remote update checks are disabled.");
        }

        Mutex? mutex = null;
        if (!TryAcquireNamedMutex(out mutex))
        {
            Log.Write("update check skipped: another Adawat update operation holds the named mutex");
            return new(false, currentText, "", null, "Another Adawat update operation is already in progress.");
        }

        try
        {
            if (_requestGeneration != request)
            {
                Log.Write("update check skipped stale response: newer update request started");
                return new(false, currentText, "", null, "Update check skipped because a newer request started.");
            }

            using var requestMessage = new HttpRequestMessage(HttpMethod.Get, ReleasesUrl);
            requestMessage.Headers.UserAgent.ParseAdd("Adawat-Updater");
            using var response = Http.Send(requestMessage);
            var json = response.Content.ReadAsStringAsync().GetAwaiter().GetResult();
            if (!response.IsSuccessStatusCode)
            {
                Log.Write($"update check failed: HTTP {(int)response.StatusCode}");
                return new(false, currentText, "", null, $"Update check failed (HTTP {(int)response.StatusCode}).");
            }

            using var document = JsonDocument.Parse(json);
            var root = document.RootElement;
            var tag = root.GetProperty("tag_name").GetString() ?? "";
            var latestText = tag.TrimStart('v', 'V');
            if (!TryVersion(latestText, out var latest))
            {
                Log.Write($"update check failed: invalid release version '{latestText}'");
                return new(false, currentText, latestText, null, "The latest release version could not be read.");
            }
            if (_requestGeneration != request)
            {
                Log.Write("update response ignored stale: newer update request started");
                return new(false, currentText, "", null, "Update response ignored because a newer request started.");
            }
            if (latest <= Normalize(current))
            {
                Log.Write($"update check: Adawat {currentText} is current (latest {latestText})");
                return new(false, currentText, latestText, null, $"Adawat {currentText} is up to date.");
            }
            if (!root.TryGetProperty("assets", out var assets))
            {
                Log.Write("update check failed: release has no assets array");
                return new(false, currentText, latestText, null, "The latest release has no downloadable assets.");
            }

            string? downloadUrl = null;
            string? expectedSha256 = null;
            foreach (var asset in assets.EnumerateArray())
            {
                var name = asset.TryGetProperty("name", out var nameElement) ? nameElement.GetString() ?? "" : "";
                if (!name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase) ||
                    !name.Contains("Setup", StringComparison.OrdinalIgnoreCase)) continue;
                downloadUrl = asset.TryGetProperty("browser_download_url", out var urlElement) ? urlElement.GetString() : null;
                if (asset.TryGetProperty("digest", out var digestElement))
                {
                    var digest = digestElement.GetString();
                    if (digest?.StartsWith("sha256:", StringComparison.OrdinalIgnoreCase) == true)
                        expectedSha256 = digest.Substring("sha256:".Length);
                }
                break;
            }
            if (string.IsNullOrWhiteSpace(downloadUrl))
            {
                Log.Write("update check failed: setup installer asset not found");
                return new(true, currentText, latestText, null, "An update is available, but no setup installer asset was found.");
            }

            var folder = Path.Combine(Path.GetTempPath(), "AdawatUpdate");
            Directory.CreateDirectory(folder);
            var installer = Path.Combine(folder, "Adawat-win-x64-Setup.exe");
            var part = installer + "." + Guid.NewGuid().ToString("N") + ".part";
            try
            {
                using var download = Http.GetAsync(downloadUrl, HttpCompletionOption.ResponseHeadersRead).GetAwaiter().GetResult();
                if (!download.IsSuccessStatusCode)
                {
                    Log.Write($"update download failed: HTTP {(int)download.StatusCode}");
                    return new(true, currentText, latestText, null, $"Update download failed (HTTP {(int)download.StatusCode}).");
                }
                using (var source = download.Content.ReadAsStreamAsync().GetAwaiter().GetResult())
                using (var destination = new FileStream(part, FileMode.CreateNew, FileAccess.Write, FileShare.None))
                {
                    source.CopyTo(destination);
                    destination.Flush(true);
                }
                if (!IsValidInstaller(part))
                {
                    Log.Write("update download rejected: downloaded file is empty or not a valid Windows installer");
                    File.Delete(part);
                    return new(true, currentText, latestText, null, "The downloaded update failed integrity validation.");
                }
                if (!string.IsNullOrWhiteSpace(expectedSha256) &&
                    !string.Equals(Sha256(part), expectedSha256, StringComparison.OrdinalIgnoreCase))
                {
                    Log.Write("update download rejected: SHA-256 digest mismatch");
                    File.Delete(part);
                    return new(true, currentText, latestText, null, "The downloaded update failed SHA-256 validation.");
                }
                if (_requestGeneration != request)
                {
                    Log.Write("update download ignored stale response: newer update request started");
                    File.Delete(part);
                    return new(false, currentText, "", null, "Update download ignored because a newer request started.");
                }
                File.Move(part, installer, true);
                Log.Write($"update downloaded atomically: {installer}");
                return new(true, currentText, latestText, installer, $"Adawat {latestText} is available.");
            }
            catch (Exception e)
            {
                try { File.Delete(part); } catch { }
                Log.Write($"update download error: {e}");
                return new(true, currentText, latestText, null, "The update download failed. See adawat.log.");
            }
        }
        catch (Exception e)
        {
            Log.Write($"update check error: {e}");
            return new(false, currentText, "", null, "Could not check for updates. See adawat.log.");
        }
        finally
        {
            mutex?.ReleaseMutex();
            mutex?.Dispose();
        }
    }

    public static void LaunchInstaller(string installer)
    {
        if (Interlocked.Exchange(ref _installerLaunched, 1) != 0)
        {
            Log.Write("update installer launch skipped: installer launch already requested");
            return;
        }
        Mutex? mutex = null;
        try
        {
            if (!TryAcquireNamedMutex(out mutex))
            {
                Interlocked.Exchange(ref _installerLaunched, 0);
                Log.Write("update installer launch skipped: another update operation holds the named mutex");
                return;
            }
            if (!IsValidInstaller(installer))
            {
                Interlocked.Exchange(ref _installerLaunched, 0);
                Log.Write("update installer launch skipped: target installer failed integrity validation");
                return;
            }
            Process.Start(new ProcessStartInfo(installer) { UseShellExecute = true });
            Log.Write($"update installer launched: {installer}");
        }
        catch (Exception e)
        {
            Interlocked.Exchange(ref _installerLaunched, 0);
            Log.Write($"update installer launch failed: {e}");
            throw;
        }
        finally
        {
            mutex?.ReleaseMutex();
            mutex?.Dispose();
        }
    }

    private static UpdateCheckResult LocalResult(string message)
    {
        var current = typeof(UpdateService).Assembly.GetName().Version ?? new Version(1, 0, 0);
        return new(false, $"{current.Major}.{current.Minor}.{current.Build}", "", null, message);
    }

    private static bool TryAcquireNamedMutex(out Mutex? mutex)
    {
        try
        {
            mutex = new Mutex(false, MutexName);
            if (!mutex.WaitOne(TimeSpan.FromSeconds(2)))
            {
                mutex.Dispose();
                mutex = null;
                return false;
            }
            return true;
        }
        catch (Exception e)
        {
            Log.Write($"named update mutex error: {e}");
            mutex = null;
            return false;
        }
    }

    private static bool IsLiveDevBuild()
    {
        var location = typeof(UpdateService).Assembly.Location;
        return location.Contains(@"\windows\src\Adawat.App\bin\", StringComparison.OrdinalIgnoreCase);
    }

    private static bool IsExplicitLocalTest() =>
        string.Equals(Environment.GetEnvironmentVariable("ADAWAT_ALLOW_REMOTE_UPDATES"), "1", StringComparison.Ordinal);

    private static bool IsValidInstaller(string path)
    {
        try
        {
            var info = new FileInfo(path);
            if (!info.Exists || info.Length < 100_000) return false;
            Span<byte> header = stackalloc byte[2];
            using var stream = File.OpenRead(path);
            if (stream.Read(header) != 2) return false;
            return header[0] == (byte)'M' && header[1] == (byte)'Z';
        }
        catch
        {
            return false;
        }
    }

    private static string Sha256(string path)
    {
        using var stream = File.OpenRead(path);
        return Convert.ToHexString(SHA256.HashData(stream));
    }

    private static bool TryVersion(string text, out Version version)
    {
        var parts = text.Split('.', StringSplitOptions.RemoveEmptyEntries);
        if (parts.Length is < 2 or > 4 || !parts.All(part => int.TryParse(part, out _)))
        {
            version = new Version();
            return false;
        }
        version = parts.Length switch
        {
            2 => new Version(int.Parse(parts[0]), int.Parse(parts[1])),
            3 => new Version(int.Parse(parts[0]), int.Parse(parts[1]), int.Parse(parts[2])),
            _ => new Version(int.Parse(parts[0]), int.Parse(parts[1]), int.Parse(parts[2]), int.Parse(parts[3]))
        };
        return true;
    }

    private static Version Normalize(Version version) =>
        new(version.Major, version.Minor, version.Build < 0 ? 0 : version.Build);
}
