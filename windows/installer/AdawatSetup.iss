; Adawat Windows installer
#define AppName "Adawat"
#define AppVersion "1.2.2"
#define SourceDir "..\src\Adawat.App\bin\Release\net10.0-windows10.0.22621.0"

[Setup]
AppId={{1243CFE4-04B5-4D94-80A5-58DAE3617C98}
AppName={#AppName}
AppVersion={#AppVersion}
AppVerName={#AppName} {#AppVersion}
AppPublisher=Motalim
AppPublisherURL=https://github.com/motalim-ai/adawat
AppSupportURL=https://github.com/motalim-ai/adawat/issues
AppUpdatesURL=https://github.com/guellilabdelmadjid02-del/adawat/releases
DefaultDirName={autopf}\Adawat
DefaultGroupName=Adawat
PrivilegesRequired=lowest
UninstallDisplayIcon={app}\Adawat.exe
UninstallDisplayName={#AppName}
UninstallFilesDir={app}
SetupIconFile=..\assets\Adawat.ico
OutputDir=..\build\installer
OutputBaseFilename=Adawat-win-x64-Setup
Compression=lzma2/ultra64
SolidCompression=yes
WizardStyle=modern
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
CloseApplications=no

[Languages]
Name: "en"; MessagesFile: "compiler:Default.isl"
Name: "ar"; MessagesFile: "compiler:Languages\Arabic.isl"

[Tasks]
Name: "desktopicon"; Description: "Create a desktop shortcut"; GroupDescription: "Additional icons:"
Name: "startup"; Description: "Start Adawat when Windows starts"; GroupDescription: "Additional icons:"

[Files]
Source: "{#SourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs
Source: "..\..\LICENSE"; DestDir: "{app}"; DestName: "LICENSE.txt"; Flags: ignoreversion
Source: "..\..\THIRD-PARTY-NOTICES.md"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{autoprograms}\Adawat"; Filename: "{app}\Adawat.exe"
Name: "{autodesktop}\Adawat"; Filename: "{app}\Adawat.exe"; Tasks: desktopicon

[Registry]
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: string; ValueName: "Adawat"; ValueData: """{app}\Adawat.exe"""; Tasks: startup; Flags: uninsdeletevalue

[Run]
Filename: "{app}\Adawat.exe"; Description: "Launch Adawat"; Flags: nowait postinstall skipifsilent

[UninstallRun]
Filename: "{sys}\taskkill.exe"; Parameters: "/im Adawat.exe /f"; Flags: runhidden; RunOnceId: "StopAdawat"

[UninstallDelete]
Type: filesandordirs; Name: "{app}"

[Code]
function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  Code: Integer;
begin
  Exec(ExpandConstant('{sys}\taskkill.exe'), '/f /im Adawat.exe', '', SW_HIDE, ewWaitUntilTerminated, Code);
  Sleep(500);
  Result := '';
end;
