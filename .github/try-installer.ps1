# Installs the app like a student does, opens it twice, and leaves a picture in build/shots.
$ErrorActionPreference = 'Stop'
$name = (Select-String -Path gradle.properties -Pattern '^appName=(.+)$').Matches[0].Groups[1].Value
$msi = (Get-ChildItem build/compose/binaries/main/msi/*.msi)[0].FullName
# The version that students have now, to see that the new one replaces it, also after a change of the name.
$version = (Select-String -Path gradle.properties -Pattern '^appVersion=(.+)$').Matches[0].Groups[1].Value
$releases = 'https://github.com/203600/lukas-demarsins-toledo-solution/releases'
curl.exe -sSfL -o build/latest.msi "$releases/latest/download/Toledo-solution.msi"
if ($LASTEXITCODE) { throw 'The latest release does not download' }
$latest = (New-Object -ComObject WindowsInstaller.Installer).OpenDatabase("$PWD\build\latest.msi", 0)
$view = $latest.OpenView("SELECT Value FROM Property WHERE Property='ProductVersion'")
$view.Execute()
$old = $view.Fetch().StringData(1)
$view.Close()
$latest = $view = $null
if ([version]$old -lt [version]$version) {
    $first = Start-Process msiexec -ArgumentList "/i `"$PWD\build\latest.msi`" /qn" -Wait -PassThru
    if ($first.ExitCode -ne 0) { throw "The installer of $old stopped with $($first.ExitCode)" }
    "Installed first: $old"
}
$install = Start-Process msiexec -ArgumentList "/i `"$msi`" /qn /l*v build/install.log" -Wait -PassThru
if ($install.ExitCode -ne 0) { Get-Content build/install.log -Tail 60; throw "The installer stopped with $($install.ExitCode)" }
$exe = Get-ChildItem $env:LOCALAPPDATA, $env:ProgramFiles -Recurse -Filter "$name.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $exe) { throw 'The app is not where it should be' }
$apps = @(Get-ItemProperty HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*, HKLM:\Software\Microsoft\Windows\CurrentVersion\Uninstall\* -ErrorAction SilentlyContinue | Where-Object DisplayName -like "Lukas Demarsin*")
if ($apps.Count -ne 1 -or $apps[0].DisplayName -ne $name) { throw "Windows has these apps: $($apps.DisplayName -join ', ')" }
"Installed: $($exe.FullName), $([math]::Round((Get-Item $msi).Length / 1MB)) MB installer"
$app = Start-Process $exe.FullName -PassThru
Start-Sleep 20
if ($app.HasExited) { throw "The app stopped with $($app.ExitCode)" }

# The shortcut on the desktop, wherever Windows keeps the desktop.
$shortcut = Join-Path ([Environment]::GetFolderPath('Desktop')) "$name.lnk"
if (-not (Test-Path $shortcut)) {
    Get-ChildItem $env:USERPROFILE, $env:PUBLIC, $env:APPDATA -Recurse -Filter "*.lnk" -ErrorAction SilentlyContinue | Where-Object Name -like "*$name*" | ForEach-Object FullName
    throw "There is no shortcut on the desktop: $shortcut"
}
"Shortcut: $shortcut"

Add-Type -AssemblyName System.Windows.Forms, System.Drawing
Add-Type -Namespace Win -Name Api -MemberDefinition @'
[DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
[DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
[DllImport("user32.dll")] public static extern void mouse_event(uint flags, uint x, uint y, uint data, System.UIntPtr extra);
[DllImport("user32.dll")] public static extern bool ClientToScreen(System.IntPtr window, ref System.Drawing.Point point);
'@ -ReferencedAssemblies System.Drawing, System.Drawing.Primitives
[Win.Api]::SetProcessDPIAware() | Out-Null
$area = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
New-Item -ItemType Directory -Force build/shots | Out-Null
function Save-Screen($file) {
    $picture = New-Object System.Drawing.Bitmap $area.Width, $area.Height
    [System.Drawing.Graphics]::FromImage($picture).CopyFromScreen(0, 0, 0, 0, $picture.Size)
    $picture.Save("$PWD/build/shots/$file.png")
}
$folder = "$env:LOCALAPPDATA\ToledoSolution"
function Test-App($where) {
    if (-not (Get-Process | Where-Object { $_.Path -eq $exe.FullName -and $_.MainWindowHandle -ne 0 })) { throw "The window is gone after $where" }
    if (Test-Path "$folder\errors.txt") { Get-Content "$folder\errors.txt"; throw "The app noted an error after $where" }
}
Save-Screen 'installed'
Test-App 'the start'

# Clicks through all screens of the app itself, because the tests don't run with the installed parts.
$window = (Get-Process | Where-Object { $_.Path -eq $exe.FullName -and $_.MainWindowHandle -ne 0 } | Select-Object -First 1).MainWindowHandle
$screens = [ordered]@{ exams = 100; toledo = 40 }
foreach ($screen in $screens.Keys) {
    $point = New-Object System.Drawing.Point 56, $screens[$screen]
    [Win.Api]::ClientToScreen($window, [ref]$point) | Out-Null
    [Win.Api]::SetCursorPos($point.X, $point.Y) | Out-Null
    [Win.Api]::mouse_event(2, 0, 0, 0, [UIntPtr]::Zero)
    [Win.Api]::mouse_event(4, 0, 0, 0, [UIntPtr]::Zero)
    Start-Sleep 5
    Save-Screen "installed-$screen"
    Test-App $screen
    "Fine: $screen"
}

# Opening it again shows the window that is already there.
$again = Start-Process $exe.FullName -PassThru
if (-not $again.WaitForExit(20000)) { throw 'The app opened a second time' }
if (-not (Test-Path "$folder\data")) { throw 'The app has no folder' }
Get-Process | Where-Object { $_.Path -eq $exe.FullName } | Stop-Process -Force
"The app works"
