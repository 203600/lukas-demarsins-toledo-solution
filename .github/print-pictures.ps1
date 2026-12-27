# Puts small pictures of the real windows in the log, for who can't download the artifact.
Add-Type -AssemblyName System.Drawing
Get-ChildItem build/shots -Filter *.png | Where-Object { $_.Name -match '^(windows-|installed)' } | ForEach-Object {
    $large = [System.Drawing.Image]::FromFile($_.FullName)
    $small = New-Object System.Drawing.Bitmap $large, 900, ([int](900 * $large.Height / $large.Width))
    $memory = New-Object System.IO.MemoryStream
    $small.Save($memory, [System.Drawing.Imaging.ImageFormat]::Jpeg)
    "PICTURE $($_.Name) " + [Convert]::ToBase64String($memory.ToArray())
}
