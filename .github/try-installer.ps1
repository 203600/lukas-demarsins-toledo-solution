# Installs the app like a student does, opens it twice, and leaves a picture in build/shots.
$ErrorActionPreference = 'Stop'
$name = (Select-String -Path gradle.properties -Pattern '^appName=(.+)$').Matches[0].Groups[1].Value
$msi = (Get-ChildItem build/compose/binaries/main/msi/*.msi)[0].FullName
$install = Start-Process msiexec -ArgumentList "/i `"$msi`" /qn /l*v build/install.log" -Wait -PassThru
if ($install.ExitCode -ne 0) { Get-Content build/install.log -Tail 60; throw "The installer stopped with $($install.ExitCode)" }
$exe = Get-ChildItem $env:LOCALAPPDATA, $env:ProgramFiles -Recurse -Filter "$name.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $exe) { throw 'The app is not where it should be' }
"Installed: $($exe.FullName), $([math]::Round((Get-Item $msi).Length / 1MB)) MB installer"
$app = Start-Process $exe.FullName -PassThru
Start-Sleep 20
if ($app.HasExited) { throw "The app stopped with $($app.ExitCode)" }

Add-Type -AssemblyName System.Windows.Forms, System.Drawing
$area = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
$picture = New-Object System.Drawing.Bitmap $area.Width, $area.Height
[System.Drawing.Graphics]::FromImage($picture).CopyFromScreen(0, 0, 0, 0, $picture.Size)
New-Item -ItemType Directory -Force build/shots | Out-Null
$picture.Save("$PWD/build/shots/installed.png")

# Opening it again shows the window that is already there.
$again = Start-Process $exe.FullName -PassThru
if (-not $again.WaitForExit(20000)) { throw 'The app opened a second time' }
$folder = "$env:LOCALAPPDATA\ToledoSolution"
if (-not (Test-Path "$folder\data")) { throw 'The app has no folder' }
Get-Process | Where-Object { $_.Path -eq $exe.FullName } | Stop-Process -Force
"The app works"
