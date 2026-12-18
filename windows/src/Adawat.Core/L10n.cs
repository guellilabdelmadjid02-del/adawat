using System.Globalization;
using System.Reflection;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace Adawat.Core;

/// <summary>
/// Translations for every visible string, shared with the Mac app. Keys are the English text. Exact matches come
/// from strings.ar.json; text with values in it ("Converting 2 of 5") from patterns.ar.json, where {1}, {2}… mark
/// the values. Captured values are translated too when they are known words.
/// </summary>
public static class L10n
{
    private static readonly Dictionary<string, string> Strings = Load("strings.ar.json");
    private static readonly Dictionary<string, string> AppStrings = new()
    {
        ["Appearance"] = "المظهر",
        ["Color theme"] = "نمط الألوان",
        ["Follow system"] = "حسب النظام",
        ["Light mode"] = "فاتح",
        ["Dark mode"] = "داكن",
        ["System"] = "النظام",
        ["Light"] = "فاتح",
        ["Dark"] = "داكن",
        ["General"] = "عام",
        ["Start with Windows"] = "تشغيل أدوات مع بدء Windows",
        ["PDF Editor"] = "محرر PDF",
        ["Open PDF"] = "فتح PDF",
        ["No PDF loaded"] = "لم يتم تحميل ملف PDF",
        ["Choose a PDF to begin"] = "اختر ملف PDF للبدء",
        ["PDF selected"] = "تم تحديد ملف PDF",
        ["Check for Updates"] = "البحث عن تحديثات",
        ["Adawat Update"] = "تحديث أدوات",
        ["Launch installer now?"] = "تشغيل المثبت الآن؟",
        ["The update installer could not be launched."] = "تعذر تشغيل مثبت التحديث.",
        ["Live-dev build: remote update checks are disabled."] = "نسخة التطوير المحلية: تم تعطيل فحص التحديثات عن بُعد.",
        ["Another Adawat update operation is already in progress."] = "عملية تحديث أخرى لأدوات قيد التنفيذ بالفعل.",
        ["Update check skipped because a newer request started."] = "تم تخطي فحص التحديث لبدء طلب أحدث.",
        ["The downloaded update failed integrity validation."] = "فشل تحديث التنزيل في التحقق من السلامة.",
        ["Page"] = "صفحة",
        ["page"] = "صفحة",
        ["pages"] = "صفحات",
        ["Could not load PDF"] = "تعذر تحميل ملف PDF",
        ["Could not save PDF."] = "تعذر حفظ ملف PDF.",
        ["PDF saved"] = "تم حفظ ملف PDF",
        ["A PDF must contain at least one page."] = "يجب أن يحتوي ملف PDF على صفحة واحدة على الأقل.",
        ["Save PDF"] = "حفظ PDF",
        ["Rotate Left"] = "تدوير إلى اليسار",
        ["Rotate 180"] = "تدوير 180 درجة",
        ["Rotate Right"] = "تدوير إلى اليمين",
        ["Move Up"] = "نقل لأعلى",
        ["Move Down"] = "نقل لأسفل",
        ["Delete"] = "حذف",
        ["Reset"] = "إعادة تعيين",
        ["Undo / Reset"] = "تراجع / إعادة تعيين",
        ["Rotate 90 degrees counter-clockwise"] = "تدوير 90 درجة عكس اتجاه عقارب الساعة",
        ["Rotate 180 degrees"] = "تدوير 180 درجة",
        ["Rotate 90 degrees clockwise"] = "تدوير 90 درجة باتجاه عقارب الساعة",
        ["Move page up"] = "نقل الصفحة لأعلى",
        ["Move page down"] = "نقل الصفحة لأسفل",
        ["Delete selected pages"] = "حذف الصفحات المحددة",
        ["Zoom out"] = "تصغير",
        ["Zoom in"] = "تكبير",
        ["Fit to window"] = "ملاءمة النافذة",
        ["Export PDF"] = "تصدير PDF",
        ["Highlight"] = "تمييز",
        ["Underline"] = "تسطير",
        ["Strikeout"] = "شطب",
        ["Comment"] = "تعليق",
        ["Text box"] = "مربع نص",
        ["Freehand pen"] = "قلم حر",
        ["Insert image"] = "إدراج صورة",
        ["Type or draw signature"] = "كتابة أو رسم توقيع",
        ["Merge PDFs"] = "دمج ملفات PDF",
        ["Extract selected pages"] = "استخراج الصفحات المحددة",
        ["Could not merge PDFs."] = "تعذر دمج ملفات PDF.",
        ["Could not extract pages."] = "تعذر استخراج الصفحات.",
        ["Signature"] = "توقيع",
        ["Text"] = "نص",
        ["Redo"] = "إعادة",
        ["click page to place"] = "انقر فوق الصفحة لوضعها",
        ["placed"] = "تم الوضع",
        ["Saving PDF..."] = "جارٍ حفظ PDF...",
        ["The PDF could not be opened."] = "تعذر فتح ملف PDF.",
        ["The file is not a valid PDF or could not be read."] = "الملف ليس ملف PDF صالحًا أو تعذرت قراءته.",
    };
    private static readonly List<(Regex Pattern, string Template)> Patterns = Load("patterns.ar.json")
        .Select(pair => (new Regex("^" + string.Join("(.+?)", Regex.Split(pair.Key, @"\{\d\}").Select(Regex.Escape)) + "$",
                                   RegexOptions.Singleline | RegexOptions.CultureInvariant), pair.Value))
        .OrderByDescending(pair => pair.Item1.ToString().Length)
        .ToList();

    /// <summary>The app's language, chosen in Settings and read once at start.</summary>
    public static bool IsArabic { get; private set; } = string.Equals(Settings.Current.Language, "ar", StringComparison.OrdinalIgnoreCase);

    public static bool IsRightToLeft => IsArabic;

    /// <summary>For tests and the command line: show this run in another language.</summary>
    public static void Override(string language) => IsArabic = language == "ar";

    public static string T(string english)
    {
        if (!IsArabic || string.IsNullOrEmpty(english)) return english;
        if (Strings.TryGetValue(english, out var exact)) return exact;
        if (AppStrings.TryGetValue(english, out exact)) return exact;
        foreach (var suffix in new[] { "…", ":" })
        {
            if (english.EndsWith(suffix) && Strings.TryGetValue(english[..^1], out var bare)) return bare + suffix;
        }
        foreach (var (pattern, template) in Patterns)
        {
            var match = pattern.Match(english);
            if (!match.Success) continue;
            var result = template;
            for (var group = match.Groups.Count - 1; group >= 1; group--)
            {
                result = result.Replace("{" + group + "}", T(match.Groups[group].Value));
            }
            return result;
        }
        return english;
    }

    /// <summary>Upper-cased for wheel labels in scripts that have capitals.</summary>
    public static string Upper(string text) => IsArabic ? text : text.ToUpper(CultureInfo.CurrentCulture);

    private static Dictionary<string, string> Load(string name)
    {
        using var stream = Assembly.GetExecutingAssembly().GetManifestResourceStream(name);
        if (stream == null) return new();
        return JsonSerializer.Deserialize<Dictionary<string, string>>(stream) ?? new();
    }
}
