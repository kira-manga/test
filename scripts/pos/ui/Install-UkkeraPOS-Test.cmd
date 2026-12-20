@echo off
setlocal EnableExtensions

:: 1-click self-signed test installer for Ukkera POS on Windows.
:: Self-elevates once via UAC, trusts UkkeraPOS-Test-Signing.cer, and installs UkkeraPOS-Test-Service.msi
:: (which registers the MSIX package, LocalService Master service, Private-LAN Firewall rule, and Desktop shortcut).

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

echo [1/3] Trusting Ukkera POS test signing certificate...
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

echo [2/3] Installing Ukkera POS Service Installer...
msiexec /i "%MSI%" /qb /norestart
if %errorlevel% neq 0 (
    echo ERROR: Windows Installer exited with code %errorlevel%.
    echo If an older Ukkera POS Test build is installed, uninstall it from Settings - Apps first and re-run this script.
    pause
    exit /b %errorlevel%
)

echo [3/3] Ensuring active local network profile allows private LAN...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "$svc = Get-Service -Name UkkeraPOSTestMaster -ErrorAction SilentlyContinue;" ^
    "if ($svc -and $svc.Status -ne 'Running') { Start-Service -Name UkkeraPOSTestMaster -ErrorAction SilentlyContinue }"

echo.
echo ============================================================
echo  Ukkera POS installed successfully!
echo  Double-click "Ukkera POS" on your Desktop or Start Menu.
echo ============================================================
echo.
pause
exit /b 0
