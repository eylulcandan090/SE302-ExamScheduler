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

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "Create a &desktop shortcut"; GroupDescription: "Additional shortcuts:"

[Files]
Source: "..\target\exam-scheduler.jar"; DestDir: "{app}"; Flags: ignoreversion
Source: "ExamScheduler.vbs"; DestDir: "{app}"; Flags: ignoreversion
; The user manual is added here when it exists (Help menu, FR11):
; Source: "..\docs\UserManual.pdf"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{group}\Exam Scheduler"; Filename: "{sys}\wscript.exe"; Parameters: """{app}\ExamScheduler.vbs"""; WorkingDir: "{app}"
Name: "{group}\Uninstall Exam Scheduler"; Filename: "{uninstallexe}"
Name: "{autodesktop}\Exam Scheduler"; Filename: "{sys}\wscript.exe"; Parameters: """{app}\ExamScheduler.vbs"""; WorkingDir: "{app}"; Tasks: desktopicon

[Run]
Filename: "{sys}\wscript.exe"; Parameters: """{app}\ExamScheduler.vbs"""; Description: "Start Exam Scheduler"; Flags: nowait postinstall skipifsilent

[UninstallDelete]
; The database in %APPDATA%\ExamScheduler is the user's data and is kept on purpose.
Type: filesandordirs; Name: "{app}"

[Code]
function InitializeSetup(): Boolean;
var
  ResultCode: Integer;
begin
  Result := True;
  if not Exec(ExpandConstant('{cmd}'), '/C java -version', '', SW_HIDE, ewWaitUntilTerminated, ResultCode)
     or (ResultCode <> 0) then
  begin
    Result := MsgBox('Java was not found on this computer. Exam Scheduler needs Java 21 or newer.' + #13#10 +
      'You can install the setup now and install Java afterwards. Continue?',
      mbConfirmation, MB_YESNO) = IDYES;
  end;
end;
```[cite: 34]

### macOS Terminal'de Dosyayı Oluşturma ve Commit Komutları

```bash
mkdir -p installer
cat << 'EOF' > installer/ExamScheduler.iss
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

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "Create a &desktop shortcut"; GroupDescription: "Additional shortcuts:"

[Files]
Source: "..\target\exam-scheduler.jar"; DestDir: "{app}"; Flags: ignoreversion
Source: "ExamScheduler.vbs"; DestDir: "{app}"; Flags: ignoreversion
; The user manual is added here when it exists (Help menu, FR11):
; Source: "..\docs\UserManual.pdf"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{group}\Exam Scheduler"; Filename: "{sys}\wscript.exe"; Parameters: """{app}\ExamScheduler.vbs"""; WorkingDir: "{app}"
Name: "{group}\Uninstall Exam Scheduler"; Filename: "{uninstallexe}"
Name: "{autodesktop}\Exam Scheduler"; Filename: "{sys}\wscript.exe"; Parameters: """{app}\ExamScheduler.vbs"""; WorkingDir: "{app}"; Tasks: desktopicon

[Run]
Filename: "{sys}\wscript.exe"; Parameters: """{app}\ExamScheduler.vbs"""; Description: "Start Exam Scheduler"; Flags: nowait postinstall skipifsilent

[UninstallDelete]
; The database in %APPDATA%\ExamScheduler is the user's data and is kept on purpose.
Type: filesandordirs; Name: "{app}"

[Code]
function InitializeSetup(): Boolean;
var
  ResultCode: Integer;
begin
  Result := True;
  if not Exec(ExpandConstant('{cmd}'), '/C java -version', '', SW_HIDE, ewWaitUntilTerminated, ResultCode)
     or (ResultCode <> 0) then
  begin
    Result := MsgBox('Java was not found on this computer. Exam Scheduler needs Java 21 or newer.' + #13#10 +
      'You can install the setup now and install Java afterwards. Continue?',
      mbConfirmation, MB_YESNO) = IDYES;
  end;
end;
EOF

git add installer/ExamScheduler.iss
git commit -m "Add Inno Setup script for Exam Scheduler"
git push
```[cite: 34]

* **Doğrulama:** `cat installer/ExamScheduler.iss` çalıştırdığında satırların eksiksiz yazıldığını ve `git status` çıktısında dosyanın stage'lenip commit'lendiğini görürsün.

<FollowUp label="Want me to write ExamScheduler.vbs for copy-paste as well?" query="Write the ExamScheduler.vbs script so I can copy and paste it into the installer folder."/>