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

[CustomMessages]
en.FreshTitle=Install Adawat
ar.FreshTitle=تثبيت أدوات
en.FreshWelcome=Welcome to the Adawat installer.
ar.FreshWelcome=مرحبًا بك في مثبت أدوات.
en.UpdateTitle=Update Adawat
ar.UpdateTitle=تحديث أدوات
en.UpdateWelcome=An existing Adawat installation was found. The installer will update it.
ar.UpdateWelcome=تم العثور على تثبيت أدوات موجود. سيقوم المثبت بتحديثه.
en.RunningPrompt=Adawat is running. Close it now so the installer can safely replace its files?
ar.RunningPrompt=أدوات قيد التشغيل. هل تريد إغلاقه الآن حتى يستبدل المثبت الملفات بأمان؟
en.RunningAbort=Please close Adawat and run the installer again.
ar.RunningAbort=يرجى إغلاق أدوات وتشغيل المثبت مرة أخرى.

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

[UninstallDelete]
Type: filesandordirs; Name: "{app}"

[Code]
function ExistingAdawatInstall: Boolean;
var
  AppExe: String;
  InstallLocation: String;
begin
  AppExe := AddBackslash(ExpandConstant('{autopf}\Adawat')) + 'Adawat.exe';
  InstallLocation := '';
  if (RegQueryStringValue(HKCU, 'Software\Microsoft\Windows\CurrentVersion\Uninstall\{1243CFE4-04B5-4D94-80A5-58DAE3617C98}_is1', 'InstallLocation', InstallLocation) and
      (InstallLocation <> '') and FileExists(AddBackslash(InstallLocation) + 'Adawat.exe')) or
     (RegQueryStringValue(HKLM, 'Software\Microsoft\Windows\CurrentVersion\Uninstall\{1243CFE4-04B5-4D94-80A5-58DAE3617C98}_is1', 'InstallLocation', InstallLocation) and
      (InstallLocation <> '') and FileExists(AddBackslash(InstallLocation) + 'Adawat.exe')) then
    Result := True
  else
    Result := FileExists(AppExe) or
      RegKeyExists(HKCU, 'Software\Microsoft\Windows\CurrentVersion\Uninstall\{1243CFE4-04B5-4D94-80A5-58DAE3617C98}_is1') or
      RegKeyExists(HKLM, 'Software\Microsoft\Windows\CurrentVersion\Uninstall\{1243CFE4-04B5-4D94-80A5-58DAE3617C98}_is1') or
      RegKeyExists(HKLM32, 'Software\Microsoft\Windows\CurrentVersion\Uninstall\{1243CFE4-04B5-4D94-80A5-58DAE3617C98}_is1');
end;

procedure CurPageChanged(CurPageID: Integer);
begin
  if CurPageID = wpWelcome then
  begin
    if ExistingAdawatInstall then
    begin
      WizardForm.Caption := ExpandConstant('{cm:UpdateTitle}');
      WizardForm.WelcomeLabel1.Caption := ExpandConstant('{cm:UpdateTitle}');
      WizardForm.WelcomeLabel2.Caption := ExpandConstant('{cm:UpdateWelcome}');
    end
    else
    begin
      WizardForm.Caption := ExpandConstant('{cm:FreshTitle}');
      WizardForm.WelcomeLabel1.Caption := ExpandConstant('{cm:FreshTitle}');
      WizardForm.WelcomeLabel2.Caption := ExpandConstant('{cm:FreshWelcome}');
    end;
  end;
end;

function AdawatIsRunning: Boolean;
var
  OutputFile: String;
  Lines: TArrayOfString;
  Code: Integer;
  I: Integer;
begin
  OutputFile := ExpandConstant('{tmp}\adawat-tasklist.txt');
  DeleteFile(OutputFile);
  Exec(ExpandConstant('{cmd}'), '/D /C tasklist.exe /FI "IMAGENAME eq Adawat.exe" /FO CSV /NH > "' + OutputFile + '"',
       '', SW_HIDE, ewWaitUntilTerminated, Code);
  Result := False;
  if LoadStringsFromFile(OutputFile, Lines) then
    for I := 0 to GetArrayLength(Lines) - 1 do
      if Pos('Adawat.exe', Lines[I]) > 0 then
      begin
        Result := True;
        Exit;
      end;
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  Code: Integer;
begin
  if AdawatIsRunning then
  begin
    if MsgBox(ExpandConstant('{cm:RunningPrompt}'), mbConfirmation, MB_YESNO) <> IDYES then
    begin
      Result := ExpandConstant('{cm:RunningAbort}');
      Exit;
    end;
    Exec(ExpandConstant('{sys}\taskkill.exe'), '/im Adawat.exe', '', SW_HIDE, ewWaitUntilTerminated, Code);
    Sleep(500);
    if AdawatIsRunning then
    begin
      Result := ExpandConstant('{cm:RunningAbort}');
      Exit;
    end;
  end;
  Result := '';
end;
