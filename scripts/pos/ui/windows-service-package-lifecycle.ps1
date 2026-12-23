param(
    [Parameter(Mandatory)][ValidateSet('Install','Remove')][string]$Mode,
    [Parameter(Mandatory)][string]$Package
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$name = 'Ukkera.POS.Test'
$family = 'Ukkera.POS.Test_n9kkbga0qmnm6'
$appId = 'UkkeraPOS'
$service = 'UkkeraPOSTestMaster'
$firewallRuleName = 'Ukkera POS Master Service (Private LAN)'
$shortcutName = 'Ukkera POS.lnk'
$verifiedPackage = (Resolve-Path -LiteralPath $Package).Path
if ((Split-Path -Leaf $verifiedPackage) -ne 'UkkeraPOS-Test.msix' -or
    (Split-Path -Parent $verifiedPackage) -ne $PSScriptRoot) { throw 'Unexpected signed payload location' }
$marker = Join-Path $PSScriptRoot 'registered-test-package.txt'

function Resolve-DesktopShortcutPaths {
    $paths = @()
    $common = [Environment]::GetFolderPath('CommonDesktopDirectory')
    if (![string]::IsNullOrWhiteSpace($common)) { $paths += (Join-Path $common $shortcutName) }
    $user = [Environment]::GetFolderPath('Desktop')
    if (![string]::IsNullOrWhiteSpace($user)) { $paths += (Join-Path $user $shortcutName) }
    return @($paths | Select-Object -Unique)
}

function Register-PosFirewallAndShortcut([string]$installLocation) {
    $exePath = Join-Path $installLocation 'UkkeraPOS.exe'
    if (Test-Path -LiteralPath $exePath) {
        try {
            Get-NetFirewallRule -DisplayName $firewallRuleName -ErrorAction SilentlyContinue |
                Remove-NetFirewallRule -ErrorAction SilentlyContinue
            New-NetFirewallRule `
                -DisplayName $firewallRuleName `
                -Direction Inbound `
                -Action Allow `
                -Profile Private `
                -Program $exePath `
                -Enabled True | Out-Null
            Write-Output 'POS_FIREWALL_RULE_REGISTERED'
        } catch {
            Write-Warning "Firewall rule registration skipped: $($_.Exception.Message)"
        }
    }
    $shortcutDir = [Environment]::GetFolderPath('CommonDesktopDirectory')
    if ([string]::IsNullOrWhiteSpace($shortcutDir) -or !(Test-Path -LiteralPath $shortcutDir)) {
        $shortcutDir = [Environment]::GetFolderPath('Desktop')
    }
    if (![string]::IsNullOrWhiteSpace($shortcutDir) -and (Test-Path -LiteralPath $shortcutDir)) {
        try {
            $shortcutPath = Join-Path $shortcutDir $shortcutName
            $wsh = New-Object -ComObject WScript.Shell
            $shortcut = $wsh.CreateShortcut($shortcutPath)
            $shortcut.TargetPath = Join-Path $env:WINDIR 'explorer.exe'
            $shortcut.Arguments = "shell:AppsFolder\$family!$appId"
            $shortcut.Description = 'Ukkera POS'
            if (Test-Path -LiteralPath $exePath) {
                $shortcut.IconLocation = "$exePath,0"
            }
            $shortcut.Save()
            Write-Output 'POS_DESKTOP_SHORTCUT_CREATED'
        } catch {
            Write-Warning "Desktop shortcut creation skipped: $($_.Exception.Message)"
        }
    }
}

function Unregister-PosFirewallAndShortcut {
    try {
        Get-NetFirewallRule -DisplayName $firewallRuleName -ErrorAction SilentlyContinue |
            Remove-NetFirewallRule -ErrorAction SilentlyContinue
        Write-Output 'POS_FIREWALL_RULE_REMOVED'
    } catch {
        Write-Warning "Firewall rule removal skipped: $($_.Exception.Message)"
    }
    foreach ($shortcutPath in (Resolve-DesktopShortcutPaths)) {
        if (Test-Path -LiteralPath $shortcutPath) {
            Remove-Item -LiteralPath $shortcutPath -Force -ErrorAction SilentlyContinue
            Write-Output 'POS_DESKTOP_SHORTCUT_REMOVED'
        }
    }
}

if ($Mode -eq 'Install') {
    if ((Test-Path -LiteralPath $marker) -or (Get-AppxPackage -Name $name) -or
        (Get-Service -Name $service -ErrorAction SilentlyContinue)) {
        throw 'A POS package or service is already installed. This fresh-install control will retain it.'
    }
    try {
        # Windows verifies the existing signed package and installs its actual
        # service using the original service manifest and executable identity.
        Add-AppxPackage -Path $verifiedPackage
        $app = Get-AppxPackage -Name $name
        if (!$app -or $app.PackageFamilyName -ne $family -or
            $null -eq (Get-Service -Name $service -ErrorAction SilentlyContinue)) {
            throw 'The native app and service registration did not complete'
        }
        Register-PosFirewallAndShortcut -installLocation $app.InstallLocation
        [IO.File]::WriteAllText($marker, $app.PackageFullName)
        Write-Output 'POS_SERVICE_PACKAGE_REGISTERED'
    } catch {
        # Preflight guaranteed there was no existing same-name package here.
        # Only undo a registration positively observed on this installing user.
        Unregister-PosFirewallAndShortcut
        $partial = Get-AppxPackage -Name $name
        if ($partial -and $partial.PackageFamilyName -eq $family) {
            Remove-AppxPackage -Package $partial.PackageFullName
        }
        throw
    }
} else {
    if (!(Test-Path -LiteralPath $marker)) { throw 'The original MSI registration record is missing' }
    $saved = (Get-Content -LiteralPath $marker -Raw).Trim()
    $app = Get-AppxPackage -Name $name
    Unregister-PosFirewallAndShortcut
    # Stop running service and UI processes with bounded timeout before Remove-AppxPackage
    # so AppXSvc never hangs waiting on open service/GUI handles (prevents 10-minute Error 1603).
    $svc = Get-Service -Name $service -ErrorAction SilentlyContinue
    if ($svc -and $svc.Status -ne 'Stopped') {
        try {
            Stop-Service -Name $service -Force -ErrorAction SilentlyContinue
            $svc.WaitForStatus('Stopped', [TimeSpan]::FromSeconds(15))
        } catch {
            Write-Warning "Bounded wait for $service stop elapsed: $($_.Exception.Message)"
        }
    }
    Get-Process -Name 'UkkeraPOS' -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
    if ($app -and $app.PackageFamilyName -eq $family -and $app.PackageFullName -eq $saved) {
        Remove-AppxPackage -Package $saved
    } elseif ($app -or (Get-Service -Name $service -ErrorAction SilentlyContinue)) {
        throw 'The installed package no longer matches this MSI registration. Original data is unchanged.'
    }
    Remove-Item -LiteralPath $marker
    Write-Output 'POS_SERVICE_PACKAGE_UNREGISTERED'
}
