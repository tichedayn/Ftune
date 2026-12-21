# Ftune: in-place update without the installer.
# Waits for Ftune to exit, mirrors the new files over the install folder, then starts Ftune again.
param(
    [int]$ProcId,
    [string]$Src,
    [string]$Dst,
    [string]$Exe
)

$ErrorActionPreference = 'SilentlyContinue'

# 1. wait until the running Ftune closes (up to 30 s), then make sure no file stays locked
try { Wait-Process -Id $ProcId -Timeout 30 } catch { }
& taskkill.exe /F /T /IM Ftune.exe 2>$null | Out-Null
Start-Sleep -Milliseconds 700

# Safety: /MIR deletes files, so never mirror into a folder that is not a Ftune install
#         (a path cut at a space once turned "C:\Program Files\Ftune" into "C:\Program").
if ($args.Count -gt 0 -or -not (Test-Path (Join-Path $Dst 'Ftune.exe'))) { exit 1 }

# 2. mirror the new version over the old one.
#    The installer's uninstaller (unins*) is kept, so "Uninstall" in Windows keeps working.
$done = $false
for ($i = 0; $i -lt 6 -and -not $done; $i++) {
    & robocopy.exe $Src $Dst /MIR /R:10 /W:1 /NFL /NDL /NJH /NJS /NP /XF 'unins*.exe' 'unins*.dat' 'unins*.msg' | Out-Null
    # robocopy codes below 8 mean success
    if ($LASTEXITCODE -lt 8) { $done = $true } else { Start-Sleep -Seconds 2 }
}

# 3. start Ftune as the normal user (explorer drops the administrator rights of this script)
if (Test-Path $Exe) {
    Start-Process -FilePath 'explorer.exe' -ArgumentList ('"' + $Exe + '"')
}

# 4. clean up
Remove-Item -Recurse -Force $Src
Remove-Item -Force $MyInvocation.MyCommand.Path
