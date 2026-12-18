using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using Adawat.App;
using Adawat.App.Wheel;
using Adawat.Core;
using ThemeMode=Adawat.Core.ThemeMode;
class GlassCheck {
 [STAThread] public static int Run(){
 var t=Path.Combine(Path.GetTempPath(),"Adawat-glass-c40793");
 void Log(string s)=>File.AppendAllText(Path.Combine(t,"report.txt"),s+"\n");
 var app=new Application{ShutdownMode=ShutdownMode.OnExplicitShutdown};
 app.DispatcherUnhandledException+=(_,e)=>{Log(e.Exception.ToString());e.Handled=true;app.Shutdown(2);};
 app.Startup+=async (_,_)=>{
 UI.InstallGlobalStyles(app);
 var settings=SettingsWindow.Make();settings.WindowStartupLocation=WindowStartupLocation.Manual;settings.Left=-4000;settings.Show();
 foreach(var mode in new[]{ThemeMode.Dark,ThemeMode.Light,ThemeMode.System}){
 Theme.SetMode(mode);await Task.Delay(500);
 var e=(FrameworkElement)settings.Content;
 var bmp=new System.Windows.Media.Imaging.RenderTargetBitmap((int)e.ActualWidth,(int)e.ActualHeight,96,96,PixelFormats.Pbgra32);
 bmp.Render(e);
 var enc=new System.Windows.Media.Imaging.PngBitmapEncoder();
 enc.Frames.Add(System.Windows.Media.Imaging.BitmapFrame.Create(bmp));
 using var file=File.Create(Path.Combine(t,"settings"+mode+".png"));
 enc.Save(file);Log("settings "+mode);
 }
 app.Shutdown(0);
 };
 return app.Run();
 }
}
