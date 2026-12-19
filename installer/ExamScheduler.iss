; Inno Setup script for Exam Scheduler (https://jrsoftware.org/isinfo.php)
; Build: iscc /DAppVersion=1.0.0 ExamScheduler.iss   (see build.bat)

#ifndef AppVersion
  #define AppVersion "1.0.0"
#endif

[Setup]
AppId={{6F3C1B52-8D0E-4B7A-9A41-5E2D7C0B1E93}
AppName=Exam Scheduler
AppVersion={#AppVersion}
AppPublisher=SE302 Section 2 Team 3
DefaultDirName={autopf}\ExamScheduler
DefaultGroupName=Exam Scheduler
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
OutputDir=output
OutputBaseFilename=ExamScheduler-Setup-{#AppVersion}
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
UninstallDisplayName=Exam Scheduler
DisableProgramGroupPage=yes
SetupIconFile=app.ico
UninstallDisplayIcon={app}\ExamScheduler.exe

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "Create a &desktop shortcut"; GroupDescription: "Additional shortcuts:"

[Files]
; Application folder made by jpackage (contains ExamScheduler.exe and its own Java 21 runtime)
Source: "..\target\dist\ExamScheduler\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs
; The user manual is added here when it exists (Help menu, FR11):
; Source: "..\docs\UserManual.pdf"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{group}\Exam Scheduler"; Filename: "{app}\ExamScheduler.exe"; WorkingDir: "{app}"
Name: "{group}\Uninstall Exam Scheduler"; Filename: "{uninstallexe}"
Name: "{autodesktop}\Exam Scheduler"; Filename: "{app}\ExamScheduler.exe"; WorkingDir: "{app}"; Tasks: desktopicon

[Run]
Filename: "{app}\ExamScheduler.exe"; Description: "Start Exam Scheduler"; Flags: nowait postinstall skipifsilent

[UninstallDelete]
; The database in %APPDATA%\ExamScheduler is the user's data and is kept on purpose.
Type: filesandordirs; Name: "{app}"
