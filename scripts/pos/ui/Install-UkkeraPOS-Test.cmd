@echo off
setlocal EnableExtensions

:: 1-click self-signed test installer for Ukkera POS on Windows.
:: Self-elevates once via UAC, trusts UkkeraPOS-Test-Signing.cer, installs UkkeraPOS-Test-Service.msi,
:: configures Private LAN & UDP 47471 discovery firewall rules, and strictly verifies that
:: UkkeraPOSTestMaster reaches and stays in Running status (never reports false success).

net session >nul 2>&1
if %errorlevel% neq 0 (
    echo Requesting Administrator permission to install Ukkera POS...
    set "SCRIPT_PATH=%~f0"
    powershell -NoProfile -ExecutionPolicy Bypass -Command "Start-Process -FilePath $env:SCRIPT_PATH -Verb RunAs"
    exit /b %errorlevel%
)

set "HERE=%~dp0"
set "CERT=%HERE%UkkeraPOS-Test-Signing.cer"
set "MSI=%HERE%UkkeraPOS-Test-Service.msi"

if not exist "%CERT%" (
    echo ERROR: Missing UkkeraPOS-Test-Signing.cer next to this script.
    pause
    exit /b 1
)
if not exist "%MSI%" (
    echo ERROR: Missing UkkeraPOS-Test-Service.msi next to this script.
    pause
    exit /b 1
)

echo [1/4] Trusting Ukkera POS test signing certificate...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$ErrorActionPreference='Stop';" ^
    "$expected='998f39e61839e620384736fab82fec773e827314580fb69bfaccf66446026f6c';" ^
    "$actual=(Get-FileHash -LiteralPath $env:CERT -Algorithm SHA256).Hash.ToLowerInvariant();" ^
    "if ($actual -ne $expected) { throw 'Certificate SHA-256 mismatch: ' + $actual };" ^
    "Import-Certificate -FilePath $env:CERT -CertStoreLocation Cert:\LocalMachine\Root | Out-Null;" ^
    "Import-Certificate -FilePath $env:CERT -CertStoreLocation Cert:\LocalMachine\TrustedPublisher | Out-Null;" ^
    "Import-Certificate -FilePath $env:CERT -CertStoreLocation Cert:\LocalMachine\TrustedPeople | Out-Null;"
if %errorlevel% neq 0 (
    echo ERROR: Failed to import test certificate.
    pause
    exit /b 1
)

echo [2/4] Preparing clean upgrade (preserving store data) and installing Ukkera POS Unified Service Installer...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$svc = Get-Service -Name UkkeraPOSTestMaster -ErrorAction SilentlyContinue;" ^
    "if ($svc -and $svc.Status -ne 'Stopped') { Write-Host 'Stopping existing UkkeraPOSTestMaster service...'; Stop-Service -Name UkkeraPOSTestMaster -Force -ErrorAction SilentlyContinue; try { $svc.WaitForStatus('Stopped', [TimeSpan]::FromSeconds(15)) } catch {} };" ^
    "Get-Process -Name 'UkkeraPOS' -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue;" ^
    "$old = Get-ItemProperty 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\*','HKLM:\SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall\*' -ErrorAction SilentlyContinue | Where-Object { $_.DisplayName -eq 'Ukkera POS Test Service Installer' };" ^
    "foreach ($item in $old) { $code = $item.PSChildName; Write-Host ('Removing previous MSI package ' + $code + ' (store data is preserved)...'); $p = Start-Process msiexec.exe -ArgumentList ('/x ' + $code + ' /qn /norestart') -PassThru; if (-not $p.WaitForExit(90000)) { Write-Warning 'Previous MSI uninstall timed out' } };" ^
    "$pkg = Get-AppxPackage -Name 'Ukkera.POS.Test' -ErrorAction SilentlyContinue;" ^
    "if ($pkg) { Write-Host ('Removing leftover MSIX package ' + $pkg.PackageFullName + '...'); Remove-AppxPackage -Package $pkg.PackageFullName -ErrorAction SilentlyContinue };" ^
    "$marker = Join-Path $env:ProgramFiles 'Ukkera POS Test Service Installer\registered-test-package.txt';" ^
    "if (Test-Path -LiteralPath $marker) { Remove-Item -LiteralPath $marker -Force -ErrorAction SilentlyContinue };"

set "MSI_LOG=%TEMP%\ukkera-pos-msi-install.log"
msiexec /i "%MSI%" /qb /norestart /l*v "%MSI_LOG%"
set "MSI_RC=%errorlevel%"
if %MSI_RC% neq 0 if %MSI_RC% neq 3010 (
    echo ERROR: Windows Installer exited with code %MSI_RC%.
    echo Recent MSI log lines (%MSI_LOG%):
    powershell -NoProfile -ExecutionPolicy Bypass -Command "if (Test-Path -LiteralPath $env:MSI_LOG) { Get-Content -LiteralPath $env:MSI_LOG | Select-String -Pattern 'Return value 3|Error |Exception|POS_SERVICE' | Select-Object -Last 15 }"
    pause
    exit /b %MSI_RC%
)
if %MSI_RC% equ 3010 (
    echo NOTE: Windows reported a pending reboot after installation (code 3010). Continuing verification...
)

echo [3/4] Configuring Private LAN profile and LAN auto-discovery firewall (UDP 47471)...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$publicProfiles = Get-NetConnectionProfile -ErrorAction SilentlyContinue | Where-Object { $_.NetworkCategory -eq 'Public' };" ^
    "foreach ($p in $publicProfiles) { try { Set-NetConnectionProfile -InterfaceIndex $p.InterfaceIndex -NetworkCategory Private -ErrorAction Stop; Write-Host ('Switched network to Private: ' + $p.Name) } catch { Write-Warning ('Could not switch network profile ' + $p.Name + ' to Private: ' + $_.Exception.Message) } };" ^
    "$rule = Get-NetFirewallRule -DisplayName 'Ukkera POS LAN Discovery (UDP 47471)' -ErrorAction SilentlyContinue;" ^
    "if ($rule) { Enable-NetFirewallRule -DisplayName 'Ukkera POS LAN Discovery (UDP 47471)' -ErrorAction SilentlyContinue | Out-Null } else { New-NetFirewallRule -DisplayName 'Ukkera POS LAN Discovery (UDP 47471)' -Direction Inbound -Protocol UDP -LocalPort 47471 -Profile Private -Action Allow | Out-Null };" ^
    "foreach ($dir in @('C:\ProgramData\UkkeraPOSMaster', 'C:\ProgramData\UkkeraPOSMasterTest')) { try { Add-MpPreference -ExclusionPath $dir -ErrorAction Stop } catch {} };"

echo [4/4] Starting and verifying Ukkera POS Master background service...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$ErrorActionPreference='Stop';" ^
    "$svc = Get-Service -Name UkkeraPOSTestMaster -ErrorAction SilentlyContinue;" ^
    "if (-not $svc) { Write-Host 'ERROR: UkkeraPOSTestMaster service was not registered by the MSI installer.'; exit 2 };" ^
    "if ($svc.Status -ne 'Running') { Start-Service -Name UkkeraPOSTestMaster -ErrorAction Stop };" ^
    "$deadline = (Get-Date).AddSeconds(15);" ^
    "do { Start-Sleep -Milliseconds 500; $svc.Refresh() } while ($svc.Status -ne 'Running' -and (Get-Date) -lt $deadline);" ^
    "if ($svc.Status -ne 'Running') { Write-Host ('ERROR: UkkeraPOSTestMaster failed to reach Running state: ' + $svc.Status); exit 3 };" ^
    "Start-Sleep -Milliseconds 2500; $svc.Refresh();" ^
    "if ($svc.Status -ne 'Running') { Write-Host ('ERROR: UkkeraPOSTestMaster exited right after startup: ' + $svc.Status); exit 4 };" ^
    "Write-Host 'Verified: UkkeraPOSTestMaster is Running and stable.'"
if %errorlevel% neq 0 (
    echo.
    echo ============================================================
    echo  WARNING: Master background service did not stay Running!
    echo  Diagnostic details:
    echo ============================================================
    sc.exe query UkkeraPOSTestMaster
    powershell -NoProfile -ExecutionPolicy Bypass -Command ^
        "Get-WinEvent -FilterHashtable @{LogName='Application'; ProviderName='*Ukkera*','Application Error'; StartTime=(Get-Date).AddMinutes(-5)} -MaxEvents 3 -ErrorAction SilentlyContinue | Format-List TimeCreated,Message"
    echo.
    echo  You can also open Ukkera POS and click "Start Master Service" in built-in Diagnostics.
    pause
    exit /b 1
)

echo.
echo ============================================================
echo  Ukkera POS installed and Master Service verified Running!
echo  Double-click "Ukkera POS" on your Desktop or Start Menu.
echo ============================================================
echo.
pause
exit /b 0
