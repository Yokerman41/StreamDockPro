; =============================================================================
; Stream Dock Pro - Instalador Oficial Inno Setup 6
; Compatible con:
;   - Firma local (Certum SimplySign / OV / signtool) via /Ssigntool=...
;   - Firma en la nube con SignPath Foundation (GitHub Actions)
; =============================================================================

#ifndef AppVersion
  #define AppVersion "3.0.0"
#endif

#ifndef SourceDir
  #define SourceDir "..\..\dist\inno_stage"
#endif

#ifndef OutputDirPath
  #define OutputDirPath "..\..\dist"
#endif

#define AppName "Stream Dock Pro"
#define AppPublisher "Yokerman41 (Stream Dock Pro)"
#define AppURL "https://yokerman41.github.io/StreamDockPro/"
#define AppExeName "StreamDockPro.exe"

[Setup]
AppId={{8F6C2B51-4A1E-4D63-9C84-6E2F9A3B1D07}
AppName={#AppName}
AppVersion={#AppVersion}
AppVerName={#AppName} v{#AppVersion}
AppPublisher={#AppPublisher}
AppPublisherURL={#AppURL}
AppSupportURL=https://github.com/Yokerman41/StreamDockPro/issues
AppUpdatesURL=https://github.com/Yokerman41/StreamDockPro/releases
DefaultDirName={localappdata}\Programs\StreamDockPro
DefaultGroupName={#AppName}
DisableProgramGroupPage=yes
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir={#OutputDirPath}
OutputBaseFilename=StreamDockPro_Setup_{#AppVersion}
SetupIconFile=..\..\pc-companion-winui\StreamDockWinUI\app_icon.ico
UninstallDisplayIcon={app}\{#AppExeName}
UninstallDisplayName={#AppName}
LicenseFile=..\..\LICENSE
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
CloseApplications=force
CloseApplicationsFilter=*.exe
#ifdef UseSignTool
SignTool=signtool
SignedUninstaller=yes
#endif

[Languages]
Name: "spanish"; MessagesFile: "compiler:Languages\Spanish.isl"
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"
Name: "autostart"; Description: "Iniciar Stream Dock Pro minimizado al encender Windows"; GroupDescription: "Opciones de inicio:"; Flags: unchecked

[Files]
; Binarios principales (ya firmados previamente de adentro hacia afuera)
Source: "{#SourceDir}\StreamDockPro.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "{#SourceDir}\pc-companion-rust.exe"; DestDir: "{app}"; Flags: ignoreversion
; ADB oficial de Google (si está disponible en la carpeta de staging; ya viene firmado por Google)
Source: "{#SourceDir}\adb\*"; DestDir: "{app}\adb"; Flags: ignoreversion recursesubdirs createallsubdirs skipifsourcedoesntexist

[Icons]
Name: "{group}\{#AppName}"; Filename: "{app}\{#AppExeName}"
Name: "{group}\Desinstalar {#AppName}"; Filename: "{uninstallexe}"
Name: "{autodesktop}\{#AppName}"; Filename: "{app}\{#AppExeName}"; Tasks: desktopicon

[Registry]
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: string; ValueName: "StreamDockPro"; ValueData: """{app}\{#AppExeName}"" --minimized"; Flags: uninsdeletevalue; Tasks: autostart

[Run]
Filename: "{app}\{#AppExeName}"; Description: "{cm:LaunchProgram,{#StringChange(AppName, '&', '&&')}}"; Flags: nowait postinstall skipifsilent

[Code]
procedure StopRunningStreamDock();
var
  ResultCode: Integer;
begin
  Exec(ExpandConstant('{sys}\taskkill.exe'), '/F /IM StreamDockPro.exe', '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
  Exec(ExpandConstant('{sys}\taskkill.exe'), '/F /IM StreamDockWinUI.exe', '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
  Exec(ExpandConstant('{sys}\taskkill.exe'), '/F /IM pc-companion-rust.exe', '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
end;

function InitializeSetup(): Boolean;
begin
  StopRunningStreamDock();
  Result := True;
end;

function InitializeUninstall(): Boolean;
begin
  StopRunningStreamDock();
  Result := True;
end;
