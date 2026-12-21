; Установщик Ftune для Windows (Inno Setup 6.6+, тёмная тема).
; Сборка: iscc /DAppVersion=1.0.10 /DSourceDir=<папка app-image> /DOutDir=<куда> ftune.iss
; app-image даёт Gradle: ./gradlew createDistributable (build/compose/binaries/main/app/Ftune)

#ifndef AppVersion
  #define AppVersion "0.0.0"
#endif
#ifndef SourceDir
  #define SourceDir "..\build\compose\binaries\main\app\Ftune"
#endif
#ifndef OutDir
  #define OutDir "..\build\installer"
#endif

#define AppName "Ftune"
#define AppExe "Ftune.exe"
; UpgradeCode прежнего MSI-установщика (см. build.gradle.kts → upgradeUuid)
#define OldMsiUpgradeCode "{002C6F9B-9184-3427-AF3D-D1498C53A8E0}"

[Setup]
AppId={{B3E5A0C4-6D7F-4E21-9A58-3F0C2D9E7A14}
AppName={#AppName}
AppVersion={#AppVersion}
AppPublisher=Ftune
AppPublisherURL=https://github.com/tichedayn/Ftune
AppSupportURL=https://github.com/tichedayn/Ftune/issues
DefaultDirName={autopf}\{#AppName}
DefaultGroupName={#AppName}
DisableProgramGroupPage=yes
UninstallDisplayIcon={app}\{#AppExe}
UninstallDisplayName={#AppName}
SetupIconFile=icon.ico
OutputDir={#OutDir}
OutputBaseFilename=Ftune-Setup-{#AppVersion}
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
Compression=lzma2/max
SolidCompression=yes
; Тёмное оформление мастера (нужен Inno Setup 6.6+); на более старом компиляторе — обычное «modern», чтобы сборка не падала
#if Ver >= 0x06060000
WizardStyle=modern dark polar
#else
WizardStyle=modern
#endif
; Боковая картинка приветствия/завершения и значок в шапке (тёмные, генерируются make_wizard_images.py)
WizardImageFile=wizard-large-164.bmp,wizard-large-246.bmp,wizard-large-328.bmp
WizardSmallImageFile=wizard-small-55.bmp,wizard-small-83.bmp,wizard-small-110.bmp
; Все страницы мастера включены: приветствие, выбор папки, подтверждение, завершение
DisableWelcomePage=no
DisableDirPage=no
DisableReadyPage=no
DisableFinishedPage=no
; Restart Manager не используется: Ftune закрываем сами (taskkill ниже), поэтому перезагрузки ПК нет совсем
CloseApplications=no
RestartApplications=no
; Никаких перезагрузок ПК: ни по итогам [Run], ни из-за отложенных операций
RestartIfNeededByRun=no
AlwaysRestart=no

[Languages]
Name: "russian"; MessagesFile: "compiler:Languages\Russian.isl"
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[Files]
; Скрипт очистки «отложенных операций до перезагрузки» (нужен только во время установки)
Source: "clear-pending-restart.ps1"; Flags: dontcopy
Source: "{#SourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\{#AppName}"; Filename: "{app}\{#AppExe}"
Name: "{autodesktop}\{#AppName}"; Filename: "{app}\{#AppExe}"; Tasks: desktopicon

[Run]
; Галочка «Запустить Ftune» на последней странице мастера
Filename: "{app}\{#AppExe}"; Description: "{cm:LaunchProgram,{#AppName}}"; Flags: nowait postinstall skipifsilent
; Тихая установка (если запущена с /SILENT): запускаем Ftune сами
Filename: "{app}\{#AppExe}"; Flags: nowait runasoriginaluser; Check: WizardSilent

[Code]
// Прежние версии ставились через MSI. Чтобы не получить две копии рядом, старая удаляется
// перед установкой (данные библиотеки лежат в профиле пользователя и не затрагиваются).
function MsiEnumRelatedProductsW(UpgradeCode: String; Reserved: DWORD; Index: DWORD; ProductBuf: String): UINT;
  external 'MsiEnumRelatedProductsW@msi.dll stdcall';

procedure RemoveOldMsi();
var
  Buf: String;
  ResultCode: Integer;
begin
  // Любая ошибка при удалении старого MSI не должна ломать установку
  try
    SetLength(Buf, 39);
    if MsiEnumRelatedProductsW('{#OldMsiUpgradeCode}', 0, 0, Buf) = 0 then
    begin
      SetLength(Buf, 38);
      Exec(ExpandConstant('{sys}\msiexec.exe'), '/x ' + Buf + ' /qn /norestart', '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
    end;
  except
  end;
end;

// Windows хранит «заменить/удалить файл при следующей перезагрузке» (PendingFileRenameOperations).
// Если там висят файлы Ftune (их оставляет, например, удаление старого MSI), Inno Setup отказывается
// ставить и требует перезагрузку. Убираем такие записи сами — перезагрузка не нужна.
procedure ClearPendingRestart();
var
  ResultCode: Integer;
begin
  try
    ExtractTemporaryFile('clear-pending-restart.ps1');
    Exec(ExpandConstant('{sys}\WindowsPowerShell\v1.0\powershell.exe'),
      '-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File "' + ExpandConstant('{tmp}\clear-pending-restart.ps1') + '"',
      '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
  except
  end;
end;

// Выполняется до проверки «предыдущая установка не завершена»
function InitializeSetup(): Boolean;
begin
  ClearPendingRestart();
  Result := True;
end;

// Гарантированно закрываем Ftune (вместе с дочерними процессами), чтобы ни один файл не был занят.
procedure KillApp();
var
  ResultCode: Integer;
begin
  Exec(ExpandConstant('{sys}\taskkill.exe'), '/F /T /IM {#AppExe}', '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
  Sleep(1000);
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  KillApp();
  Result := '';
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep = ssInstall then
  begin
    KillApp();
    RemoveOldMsi();
    // удаление старого MSI могло снова отложить удаление файлов до перезагрузки — это снесло бы новые файлы
    ClearPendingRestart();
  end;
end;
