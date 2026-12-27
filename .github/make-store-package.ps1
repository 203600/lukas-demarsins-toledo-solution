# Makes the package for the Microsoft Store from the app that Gradle built, in out-store/. Microsoft signs it after
# checking it. Then installs a copy with a throwaway certificate, to try it like a student gets it.
$ErrorActionPreference = 'Stop'
function Read-Properties($file) {
    $values = @{}
    Get-Content $file -Encoding utf8 | Where-Object { $_ -match '^([^#=]+)=(.*)$' } | ForEach-Object { $values[$Matches[1]] = $Matches[2] }
    $values
}
$app = Read-Properties gradle.properties
$store = Read-Properties src/main/packaging/store/store.properties
$name = $app.appName
# The Store doesn't take versions that start with 0, and keeps the last number for itself.
$parts = $app.appVersion.Split('.')
$version = "$([int]$parts[0] + 1).$($parts[1]).$($parts[2]).0"
$source = "build/compose/binaries/main/app/$name"
if (-not (Test-Path "$source/$name.exe")) { throw "There is no app in $source" }

$folder = 'build/store'
Remove-Item $folder, out-store -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force out-store, "$folder/Assets" | Out-Null
Copy-Item "$source/*" $folder -Recurse
$manifest = Get-Content src/main/packaging/store/AppxManifest.xml -Raw -Encoding utf8
$values = @{ appName = $name; version = $version; identityName = $store.identityName; identityPublisher = $store.identityPublisher; publisherName = $store.publisherName }
foreach ($key in $values.Keys) { $manifest = $manifest.Replace("@$key@", [System.Security.SecurityElement]::Escape($values[$key])) }
[IO.File]::WriteAllText("$PWD/$folder/AppxManifest.xml", $manifest)

Add-Type -AssemblyName System.Drawing
$icon = [System.Drawing.Image]::FromFile("$PWD/src/main/resources/icon.png")
foreach ($logo in @{ StoreLogo = 50; Square44x44Logo = 44; Square150x150Logo = 150 }.GetEnumerator()) {
    $picture = New-Object System.Drawing.Bitmap $logo.Value, $logo.Value
    $canvas = [System.Drawing.Graphics]::FromImage($picture)
    $canvas.InterpolationMode = 'HighQualityBicubic'
    $canvas.DrawImage($icon, 0, 0, $logo.Value, $logo.Value)
    $picture.Save("$PWD/$folder/Assets/$($logo.Key).png")
}

$kit = Get-ChildItem "${env:ProgramFiles(x86)}\Windows Kits\10\bin\10.*\x64\makeappx.exe" | Sort-Object { [version]$_.Directory.Parent.Name } | Select-Object -Last 1
$package = "out-store/Store-$version.msix"
& $kit.FullName pack /o /d $folder /p $package | Select-Object -Last 5
if ($LASTEXITCODE) { throw "makeappx stopped with $LASTEXITCODE" }
"Package: $package, $([math]::Round((Get-Item $package).Length / 1MB)) MB"

# From here on only the try-out, on a computer that GitHub throws away afterwards.
if (-not $env:CI) { return }
$test = 'build/store-test.msix'
Copy-Item $package $test -Force
$certificate = New-SelfSignedCertificate -Type Custom -FriendlyName test -Subject $store.identityPublisher -KeyUsage DigitalSignature -CertStoreLocation Cert:\CurrentUser\My -TextExtension '2.5.29.37={text}1.3.6.1.5.5.7.3.3', '2.5.29.19={text}'
Export-Certificate -Cert $certificate -FilePath build/store-test.cer | Out-Null
Import-Certificate -FilePath build/store-test.cer -CertStoreLocation Cert:\LocalMachine\TrustedPeople | Out-Null
& "$($kit.DirectoryName)\signtool.exe" sign /fd SHA256 /sha1 $certificate.Thumbprint $test
if ($LASTEXITCODE) { throw "signtool stopped with $LASTEXITCODE" }
Get-Process | Where-Object Name -eq $name | Stop-Process -Force
# Windows PowerShell, because the newer one can't always load these commands.
powershell -NoProfile -Command "`$ErrorActionPreference='Stop'; Add-AppxPackage '$PWD\build\store-test.msix'"
if ($LASTEXITCODE) { throw 'The Store package does not install' }
$family = powershell -NoProfile -Command "(Get-AppxPackage '$($store.identityName)').PackageFamilyName"
"Installed: $family"
Start-Process explorer.exe "shell:AppsFolder\$family!App"
Start-Sleep 25
$running = Get-Process | Where-Object { $_.Name -eq $name -and $_.Path -like '*\WindowsApps\*' -and $_.MainWindowHandle -ne 0 }
Add-Type -AssemblyName System.Windows.Forms
$area = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
$picture = New-Object System.Drawing.Bitmap $area.Width, $area.Height
[System.Drawing.Graphics]::FromImage($picture).CopyFromScreen(0, 0, 0, 0, $picture.Size)
New-Item -ItemType Directory -Force build/shots | Out-Null
$picture.Save("$PWD/build/shots/store.png")
if (-not $running) { throw 'The app from the Store package has no window' }
# Where other programs can open the files too.
$data = "$env:LOCALAPPDATA\Packages\$family\LocalState\ToledoSolution"
if (Test-Path "$data\errors.txt") { Get-Content "$data\errors.txt"; throw 'The app from the Store package noted an error' }
if (-not (Test-Path "$data\data")) { throw "The app from the Store package has no folder in $data" }
$running | Stop-Process -Force
"The Store package works"
