; Windows x64 • compile from the clean self-contained publish folder.
#define AppVersion "1.3.0"
#ifndef SourceDir
  #define SourceDir "..\build\v130\package"
#endif

[Setup]
AppId={{1243CFE4-04B5-4D94-80A5-58DAE3617C98}
AppName=Adawat
AppVersion={#AppVersion}
AppVerName=Adawat v{#AppVersion}
VersionInfoVersion={#AppVersion}
AppPublisher=motalim-ai / Abd Elmadjid Guellil
AppCopyright=Based on Adawat (GPLv3) by motalim-ai. PDF Editor, Arabic OCR and release enhancements (c) 2026 Abd Elmadjid Guellil (guellilabdelmadjid02-del).
AppPublisherURL=https://github.com/guellilabdelmadjid02-del/adawat
AppSupportURL=https://github.com/guellilabdelmadjid02-del/adawat/issues
AppUpdatesURL=https://github.com/guellilabdelmadjid02-del/adawat/releases
DefaultDirName={localappdata}\Programs\Adawat
DefaultGroupName=Adawat
PrivilegesRequired=lowest
DisableWelcomePage=no
DisableDirPage=auto
DisableProgramGroupPage=yes
UsePreviousTasks=no
UninstallDisplayIcon={app}\Adawat.exe
UninstallDisplayName=Adawat
UninstallLogMode=overwrite
SetupIconFile=..\assets\Adawat.ico
#ifndef DetectionTest
OutputDir=..\build\v130\assets
OutputBaseFilename=Adawat-win-x64-Setup
#endif
Compression=lzma2/normal
SolidCompression=yes
WizardStyle=modern
WizardImageFile=obsidian-side-100.bmp,obsidian-side-150.bmp,obsidian-side-200.bmp
WizardSmallImageFile=obsidian-corner-100.bmp,obsidian-corner-150.bmp,obsidian-corner-200.bmp
WizardSizePercent=110
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
CloseApplications=no
RestartApplications=no
SetupMutex=Local\Adawat.Setup
#ifdef DetectionTest
OutputDir=..\build\v130
OutputBaseFilename=DetectionTest
#endif

[Languages]
Name: "en"; MessagesFile: "compiler:Default.isl"
Name: "ar"; MessagesFile: "compiler:Languages\Arabic.isl"

[CustomMessages]
en.Fresh=Fresh install  ·  Adawat v{#AppVersion}
ar.Fresh=تثبيت جديد  ·  أدوات v{#AppVersion}
en.Update=Updating from v%1 to v{#AppVersion}
ar.Update=تحديث من v%1 إلى v{#AppVersion}
en.Repair=Repair Adawat v{#AppVersion}
ar.Repair=إصلاح أدوات v{#AppVersion}
en.Unknown=Update Adawat to v{#AppVersion}
ar.Unknown=تحديث أدوات إلى v{#AppVersion}
en.Welcome=Install the desktop app and command-line tools for this Windows account.%n%nYour documents and preferences stay in place. Save open edits and choose Exit Adawat in the system tray before continuing.
ar.Welcome=تثبيت التطبيق وأدوات سطر الأوامر لحساب ويندوز الحالي.%n%nستبقى مستنداتك وإعداداتك محفوظة. احفظ تعديلاتك ثم اختر إنهاء أدوات من علبة النظام قبل المتابعة.
en.Busy=Adawat is running. Save your work, choose Exit Adawat in the system tray, then retry. Setup will not force the app to close.
ar.Busy=أدوات قيد التشغيل. احفظ عملك ثم أغلق التطبيق من علبة النظام وأعد المحاولة. لن يتم إغلاق التطبيق قسرًا.
en.Newer=A newer version is installed. Setup will not downgrade it.
ar.Newer=يوجد إصدار أحدث. لن يتم تثبيت إصدار أقدم.
en.Startup=Start Adawat when Windows starts
ar.Startup=تشغيل أدوات عند بدء ويندوز
en.Launch=Launch Adawat
ar.Launch=تشغيل أدوات

#ifndef DetectionTest
[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; Flags: unchecked
Name: "startup"; Description: "{cm:Startup}"; Flags: unchecked

[Files]
Source: "{#SourceDir}\*"; DestDir: "{app}"; Excludes: "*.pdb,*.log,*.pdf"; Flags: ignoreversion recursesubdirs

[Icons]
Name: "{autoprograms}\Adawat"; Filename: "{app}\Adawat.exe"
Name: "{autodesktop}\Adawat"; Filename: "{app}\Adawat.exe"; Tasks: desktopicon

[Registry]
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: string; ValueName: "Adawat"; ValueData: """{app}\Adawat.exe"""; Tasks: startup; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: none; ValueName: "Adawat"; Tasks: not startup; Flags: deletevalue; Check: OwnedStartup

[InstallDelete]
Type: files; Name: "{autodesktop}\Adawat.lnk"; Tasks: not desktopicon; Check: IsUpdate
Type: files; Name: "{app}\Adawat.pdb"; Check: IsUpdate
Type: files; Name: "{app}\Adawat.Core.pdb"; Check: IsUpdate
Type: files; Name: "{app}\adawat-cli.pdb"; Check: IsUpdate
Type: files; Name: "{app}\libSkiaSharp.pdb"; Check: IsUpdate

[Run]
Filename: "{app}\Adawat.exe"; Description: "{cm:Launch}"; Flags: nowait postinstall skipifsilent
#endif

[Code]
const
  UninstallKey = 'Software\Microsoft\Windows\CurrentVersion\Uninstall\{1243CFE4-04B5-4D94-80A5-58DAE3617C98}_is1';
  RunKey = 'Software\Microsoft\Windows\CurrentVersion\Run';
var
  OldVersion: String;
  Existing, Newer: Boolean;

function IsUpdate: Boolean;
begin
  Result := Existing;
end;

function OwnedStartup: Boolean;
var Value: String;
begin
  Result := RegQueryStringValue(HKCU, RunKey, 'Adawat', Value) and
    (CompareText(RemoveQuotes(Value), AddBackslash(WizardDirValue) + 'Adawat.exe') = 0);
end;

function RegisteredAt(Root: Integer; Folder: String): Boolean;
var Path: String;
begin
  Result := RegQueryStringValue(Root, UninstallKey, 'InstallLocation', Path) and
    (Path <> '') and (CompareText(AddBackslash(Path), AddBackslash(Folder)) = 0);
  if Result then RegQueryStringValue(Root, UninstallKey, 'DisplayVersion', OldVersion);
end;

function Detect(Folder: String): String;
var Exe, FileVersion: String; Version: Int64;
begin
  OldVersion := '';
  Newer := False;
  Exe := AddBackslash(Folder) + 'Adawat.exe';
  Existing := FileExists(Exe) or RegisteredAt(HKCU, Folder) or
    RegisteredAt(HKLM64, Folder) or RegisteredAt(HKLM32, Folder);
  if not Existing then begin Result := CustomMessage('Fresh'); Exit; end;
  if GetVersionNumbersString(Exe, FileVersion) then begin
    OldVersion := FileVersion;
    if Copy(OldVersion, Length(OldVersion)-1, 2) = '.0' then
      Delete(OldVersion, Length(OldVersion)-1, 2);
  end;
  if StrToVersion(OldVersion, Version) then
    Newer := ComparePackedVersion(Version, PackVersionComponents(1,3,0,0)) > 0;
  if OldVersion = '' then Result := CustomMessage('Unknown')
  else if OldVersion = '{#AppVersion}' then Result := CustomMessage('Repair')
  else Result := FmtMessage(CustomMessage('Update'), [OldVersion]);
end;

function GetAttributes(Path: String): LongWord;
  external 'GetFileAttributesW@kernel32.dll stdcall';

procedure RemoveLegacy(RelativeName: String);
var Path, Parent, Root: String;
begin
  Root := RemoveBackslashUnlessRoot(WizardDirValue);
  Path := AddBackslash(Root) + RelativeName;
  if not FileExists(Path) then Exit;
  if (ExtractFileDir(Root) = Root) or ((GetAttributes(Root) and $400) <> 0) then Exit;
  Parent := Path;
  while CompareText(Parent, Root) <> 0 do begin
    if (GetAttributes(Parent) and $400) <> 0 then Exit; // Skip links and junctions.
    if ExtractFileDir(Parent) = Parent then Exit;
    Parent := ExtractFileDir(Parent);
  end;
  if not DeleteFile(Path) then Log('Could not remove obsolete file: ' + Path);
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if (CurStep <> ssPostInstall) or not Existing then Exit;
#include "LegacyFiles.ish"
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  Detect(WizardDirValue);
  Result := '';
  if Newer then Result := CustomMessage('Newer')
  else if CheckForMutexes('Local\Adawat.SingleInstance') then Result := CustomMessage('Busy');
end;

procedure InitializeWizard;
var Title: String;
begin
  Title := Detect(WizardDirValue);
  WizardForm.WelcomeLabel1.Caption := Title;
  WizardForm.WelcomeLabel1.Font.Color := $00461FB5;
  WizardForm.WelcomeLabel2.Caption := CustomMessage('Welcome');
  WizardForm.PageNameLabel.Font.Color := $00461FB5;
#ifndef DetectionTest
  if IsUpdate and (ExpandConstant('{param:TASKS|}') = '') and
     (ExpandConstant('{param:MERGETASKS|}') = '') then begin
    if FileExists(ExpandConstant('{autodesktop}\Adawat.lnk')) then WizardSelectTasks('desktopicon');
    if OwnedStartup then WizardSelectTasks('startup');
  end;
#endif
end;

procedure CurPageChanged(CurPageID: Integer);
begin
  if CurPageID = wpReady then WizardForm.PageNameLabel.Caption := Detect(WizardDirValue);
end;

#ifdef DetectionTest
// Compile-only test variant. No files, registry entries or shortcuts, and no install.
function InitializeSetup: Boolean;
var Folder, Title: String;
begin
  Folder := ExpandConstant('{param:Fixture|}');
  Title := Detect(Folder);
  Log('DETECTION=' + Title);
  Log('BUSY=' + IntToStr(Ord(CheckForMutexes('Local\Adawat.SingleInstance'))));
  Result := False;
end;
#endif
