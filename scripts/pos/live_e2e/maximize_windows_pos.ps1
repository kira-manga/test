$ErrorActionPreference = "SilentlyContinue"
Add-Type -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
public static class PosWin32 {
    [DllImport("user32.dll")]
    public static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);
}
"@
for ($i = 0; $i -lt 50; $i++) {
    $proc = Get-Process | Where-Object { $_.MainWindowTitle -like '*Ukkera*' -and $_.MainWindowHandle -ne 0 } | Select-Object -First 1
    if ($proc) {
        [PosWin32]::ShowWindow($proc.MainWindowHandle, 3) | Out-Null
        Start-Sleep -Milliseconds 300
        exit 0
    }
    Start-Sleep -Milliseconds 400
}
exit 0
