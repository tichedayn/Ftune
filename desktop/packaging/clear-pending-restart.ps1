# Ftune installer helper: drops Windows "replace/delete on next reboot" entries that point into a Ftune folder.
# Inno Setup refuses to install ("previous installation was not completed, restart the computer")
# while such entries exist; removing them lets the install go on without any reboot.
# Only entries whose path contains "\Ftune" (folder) or "\Ftune-update-" (updater temp files) are touched.
$ErrorActionPreference = 'SilentlyContinue'

$regPath = 'HKEY_LOCAL_MACHINE\SYSTEM\CurrentControlSet\Control\Session Manager'
$name = 'PendingFileRenameOperations'
$pattern = '(?i)\\Ftune(\\|-update-|$)'

$ops = [Microsoft.Win32.Registry]::GetValue($regPath, $name, $null)
if ($ops -is [string[]] -and $ops.Length -gt 0) {
    # the value is a list of pairs: source, destination (an empty destination means "delete the source")
    $keep = New-Object 'System.Collections.Generic.List[string]'
    for ($i = 0; $i -lt $ops.Length; $i += 2) {
        $src = $ops[$i]
        $dst = ''
        if ($i + 1 -lt $ops.Length) { $dst = $ops[$i + 1] }
        if (($src -match $pattern) -or ($dst -match $pattern)) { continue }
        $keep.Add($src)
        $keep.Add($dst)
    }
    if ($keep.Count -ne $ops.Length) {
        if ($keep.Count -eq 0) {
            Remove-ItemProperty -Path 'HKLM:\SYSTEM\CurrentControlSet\Control\Session Manager' -Name $name
        } else {
            [Microsoft.Win32.Registry]::SetValue($regPath, $name, [string[]]$keep.ToArray(), [Microsoft.Win32.RegistryValueKind]::MultiString)
        }
    }
}
exit 0
