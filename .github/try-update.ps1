# Installs this app with an old version number, and clicks on the bar that says there is a new version. The app then
# has to replace itself with the latest release, and open again.
$ErrorActionPreference = 'Stop'
$name = (Select-String -Path gradle.properties -Pattern '^appName=(.+)$').Matches[0].Groups[1].Value
$answer = curl.exe -s -o build/release.json -w '%{http_code}' https://api.github.com/repos/203600/lukas-demarsins-toledo-solution/releases/latest
if ($answer -ne '200') { "::warning::GitHub answered $answer, so updating is not tested"; exit 0 }
$latest = (Get-Content build/release.json -Raw | ConvertFrom-Json).tag_name.TrimStart('v')
function Get-Installed { @(Get-ItemProperty HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*, HKLM:\Software\Microsoft\Windows\CurrentVersion\Uninstall\* -ErrorAction SilentlyContinue | Where-Object DisplayName -eq $name) }

foreach ($app in Get-Installed) { Start-Process msiexec -ArgumentList "/x $($app.PSChildName) /qn" -Wait }
$msi = (Get-ChildItem build/compose/binaries/main/msi/*0.1.0*.msi)[0].FullName
$install = Start-Process msiexec -ArgumentList "/i `"$msi`" /qn" -Wait -PassThru
if ($install.ExitCode -ne 0) { throw "The installer stopped with $($install.ExitCode)" }
if ((Get-Installed).DisplayVersion -ne '0.1.0') { throw "Not the old version: $((Get-Installed).DisplayVersion)" }
$exe = (Get-ChildItem $env:LOCALAPPDATA, $env:ProgramFiles -Recurse -Filter "$name.exe" -ErrorAction SilentlyContinue | Select-Object -First 1).FullName
Start-Process $exe
Start-Sleep 20

Add-Type -AssemblyName System.Windows.Forms, System.Drawing
Add-Type -Namespace Up -Name Api -MemberDefinition @'
[DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
[DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
[DllImport("user32.dll")] public static extern void mouse_event(uint flags, uint x, uint y, uint data, System.UIntPtr extra);
[DllImport("user32.dll")] public static extern bool ClientToScreen(System.IntPtr window, ref System.Drawing.Point point);
'@ -ReferencedAssemblies System.Drawing, System.Drawing.Primitives
[Up.Api]::SetProcessDPIAware() | Out-Null
function Save-Screen($file) {
    $area = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
    $picture = New-Object System.Drawing.Bitmap $area.Width, $area.Height
    [System.Drawing.Graphics]::FromImage($picture).CopyFromScreen(0, 0, 0, 0, $picture.Size)
    $picture.Save("$PWD/build/shots/$file.png")
}
Save-Screen 'update-before'
$window = (Get-Process | Where-Object { $_.Path -eq $exe -and $_.MainWindowHandle -ne 0 } | Select-Object -First 1).MainWindowHandle
if (-not $window) { throw 'The old version has no window' }
$old = @(Get-Process | Where-Object Path -eq $exe).Id
$point = New-Object System.Drawing.Point 400, 24
[Up.Api]::ClientToScreen($window, [ref]$point) | Out-Null
[Up.Api]::SetCursorPos($point.X, $point.Y) | Out-Null
[Up.Api]::mouse_event(2, 0, 0, 0, [UIntPtr]::Zero)
[Up.Api]::mouse_event(4, 0, 0, 0, [UIntPtr]::Zero)
Start-Sleep 2
Save-Screen 'update-clicked'

$end = (Get-Date).AddMinutes(3)
do {
    Start-Sleep 3
    $new = @(Get-Process | Where-Object { $_.Path -eq $exe -and $_.Id -notin $old -and $_.MainWindowHandle -ne 0 })
} until (((Get-Installed).DisplayVersion -eq $latest -and $new) -or (Get-Date) -gt $end)
Start-Sleep 5
Save-Screen 'update-after'
if ((Get-Installed).DisplayVersion -ne $latest) { throw "Still version $((Get-Installed).DisplayVersion) instead of $latest" }
if (-not $new) { throw 'The app did not open again' }
if (Test-Path "$env:LOCALAPPDATA\ToledoSolution\errors.txt") { Get-Content "$env:LOCALAPPDATA\ToledoSolution\errors.txt"; throw 'The app noted an error' }
if (Get-ChildItem $env:TEMP -Filter 'ToledoSolution*') { throw 'The installer is still there' }
$new | Stop-Process -Force
"Updated itself from 0.1.0 to $latest"
