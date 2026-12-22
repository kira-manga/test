@echo off
setlocal EnableExtensions

:: 1-click self-signed test installer for Ukkera POS on Windows.
:: Self-elevates once via UAC, trusts UkkeraPOS-Test-Signing.cer, installs UkkeraPOS-Test-Service.msi,
:: configures Private LAN & UDP 47471 discovery firewall rules, and strictly verifies that
:: UkkeraPOSTestMaster reaches Running status (never reports false success on silent failure).

net session >nul 2>&1
if %errorlevel% neq 0 (
    echo Requesting Administrator permission to install Ukkera POS...
    powershell -NoProfile -ExecutionPolicy Bypass -Command "Start-Process -FilePath '%~f0' -Verb RunAs"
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
    "$actual=(Get-FileHash -LiteralPath '%CERT%' -Algorithm SHA256).Hash.ToLowerInvariant();" ^
    "if ($actual -ne $expected) { throw 'Certificate SHA-256 mismatch: ' + $actual }" ^
    "Import-Certificate -FilePath '%CERT%' -CertStoreLocation Cert:\LocalMachine\Root | Out-Null;" ^
    "Import-Certificate -FilePath '%CERT%' -CertStoreLocation Cert:\LocalMachine\TrustedPublisher | Out-Null;" ^
    "Import-Certificate -FilePath '%CERT%' -CertStoreLocation Cert:\LocalMachine\TrustedPeople | Out-Null;"
if %errorlevel% neq 0 (
    echo ERROR: Failed to import test certificate.
    pause
    exit /b 1
)

echo [2/4] Installing Ukkera POS Unified Service Installer...
msiexec /i "%MSI%" /qb /norestart
if %errorlevel% neq 0 (
    echo ERROR: Windows Installer exited with code %errorlevel%.
    echo If an older Ukkera POS Test build is installed, uninstall it from Settings - Apps first and re-run this script.
    pause
    exit /b %errorlevel%
)

echo [3/4] Configuring Private LAN profile and LAN auto-discovery firewall (UDP 47471)...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$publicProfiles = Get-NetConnectionProfile -ErrorAction SilentlyContinue | Where-Object { $_.NetworkCategory -eq 'Public' };" ^
    "foreach ($p in $publicProfiles) { try { Set-NetConnectionProfile -InterfaceIndex $p.InterfaceIndex -NetworkCategory Private -ErrorAction Stop; Write-Host ('Switched network to Private: ' + $p.Name) } catch { Write-Warning ('Could not switch network profile ' + $p.Name + ' to Private: ' + $_.Exception.Message) } };" ^
    "if (-not (Get-NetFirewallRule -DisplayName 'Ukkera POS LAN Discovery (UDP 47471)' -ErrorAction SilentlyContinue)) { New-NetFirewallRule -DisplayName 'Ukkera POS LAN Discovery (UDP 47471)' -Direction Inbound -Protocol UDP -LocalPort 47471 -Profile Private -Action Allow | Out-Null };"

echo [4/4] Starting and verifying Ukkera POS Master background service...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$ErrorActionPreference='Stop';" ^
    "$svc = Get-Service -Name UkkeraPOSTestMaster -ErrorAction SilentlyContinue;" ^
    "if (-not $svc) { Write-Error 'UkkeraPOSTestMaster service was not registered by the MSI installer.'; exit 2 };" ^
    "if ($svc.Status -ne 'Running') { Start-Service -Name UkkeraPOSTestMaster -ErrorAction Stop };" ^
    "$deadline = (Get-Date).AddSeconds(15);" ^
    "do { Start-Sleep -Milliseconds 500; $svc.Refresh() } while ($svc.Status -ne 'Running' -and (Get-Date) -lt $deadline);" ^
    "if ($svc.Status -ne 'Running') { Write-Error ('UkkeraPOSTestMaster failed to reach Running state. Current status: ' + $svc.Status); exit 3 };" ^
    "Write-Host 'Verified: UkkeraPOSTestMaster is Running.'"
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
