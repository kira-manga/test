Ukkera POS — Windows Test Installation (Single Installer)
=========================================================

1. Double-click `Install-UkkeraPOS-Test.cmd` and click "Yes" on the Windows UAC prompt.
   - Automatically trusts `UkkeraPOS-Test-Signing.cer` (required only for pre-release self-signed builds).
   - Installs `UkkeraPOS-Test-Service.msi` (MSIX app + UkkeraPOSTestMaster Windows Service + Private-LAN Firewall rule + Desktop shortcut).
2. Double-click "Ukkera POS" on your Desktop or open it from the Start Menu.

Note: In production builds signed with a commercial Authenticode / Microsoft Store certificate,
store owners double-click the `.msi` directly with zero certificate step.
