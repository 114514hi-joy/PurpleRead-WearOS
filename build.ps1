$ErrorActionPreference = 'Stop'

$proj = 'd:\gemini\purple-reader'
$sdk = 'D:\dev\android-sdk'
$bt = "$sdk\build-tools\34.0.0"
$androidJar = "$sdk\platforms\android-34\android.jar"
$jdk = 'D:\dev\jdk17\jdk-17.0.20+8\bin'
$build = "$proj\build"
$out = "$proj\outputs"
$finalApk = "$out\PurpleRead-wear-armv7.apk"

Remove-Item -Recurse -Force $build -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path "$build\compiled", "$build\gen", "$build\classes", "$build\dex" | Out-Null
New-Item -ItemType Directory -Force -Path $out | Out-Null

Write-Host '[1/6] aapt2 compile...'
& "$bt\aapt2.exe" compile --dir "$proj\res" -o "$build\compiled\res.zip"
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile failed' }

Write-Host '[2/6] aapt2 link...'
& "$bt\aapt2.exe" link `
    -o "$build\base.apk" `
    -I $androidJar `
    --manifest "$proj\AndroidManifest.xml" `
    --java "$build\gen" `
    "$build\compiled\res.zip"
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link failed' }

Write-Host '[3/6] javac...'
$libs = Get-ChildItem -Filter '*.jar' "$proj\libs" -ErrorAction SilentlyContinue | ForEach-Object { $_.FullName }
$cp = ($androidJar, $libs | Where-Object { $_ }) -join ';'
$sources = Get-ChildItem -Recurse -Filter '*.java' "$proj\src", "$build\gen" | ForEach-Object { $_.FullName }
& "$jdk\javac.exe" -encoding UTF-8 --release 11 -cp $cp -d "$build\classes" $sources
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

Write-Host '[4/6] d8...'
$classFiles = Get-ChildItem -Recurse -Filter '*.class' "$build\classes" | ForEach-Object { $_.FullName }
$d8Inputs = @($classFiles) + @($libs)
$env:JAVA_HOME = 'D:\dev\jdk17\jdk-17.0.20+8'
& "$bt\d8.bat" --min-api 26 --lib $androidJar --output "$build\dex" $d8Inputs
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }

Write-Host '[5/6] package dex + native libs + zipalign...'
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
Copy-Item "$build\base.apk" "$build\unsigned.apk" -Force
$zip = [System.IO.Compression.ZipFile]::Open("$build\unsigned.apk", [System.IO.Compression.ZipArchiveMode]::Update)
try {
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$build\dex\classes.dex", 'classes.dex', [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
    Get-ChildItem "$proj\lib\armeabi-v7a\*.so" | ForEach-Object {
        $entryName = "lib/armeabi-v7a/$($_.Name)"
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $_.FullName, $entryName, [System.IO.Compression.CompressionLevel]::NoCompression) | Out-Null
    }
    $assetsRoot = "$proj\assets"
    Get-ChildItem -Recurse -File $assetsRoot | ForEach-Object {
        $rel = $_.FullName.Substring($assetsRoot.Length + 1).Replace('\', '/')
        $entryName = "assets/$rel"
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $_.FullName, $entryName, [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
    }
} finally {
    $zip.Dispose()
}

& "$bt\zipalign.exe" -f -p 4 "$build\unsigned.apk" "$build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

Write-Host '[6/6] sign...'
$keystore = "$proj\purplereader-debug.p12"
if (-not (Test-Path $keystore)) {
    & "$jdk\keytool.exe" -genkeypair `
        -keystore $keystore `
        -storetype PKCS12 `
        -storepass android `
        -alias purplereader `
        -keyalg RSA `
        -keysize 2048 `
        -validity 10000 `
        -dname 'CN=PurpleRead,O=Gemini,C=CN'
    if ($LASTEXITCODE -ne 0) { throw 'keytool failed' }
}

& "$bt\apksigner.bat" sign `
    --ks $keystore `
    --ks-type PKCS12 `
    --ks-pass pass:android `
    --ks-key-alias purplereader `
    --out $finalApk `
    "$build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'apksigner failed' }

& "$bt\apksigner.bat" verify --verbose $finalApk | Select-Object -First 8
Get-Item $finalApk | Select-Object FullName, Length, LastWriteTime
