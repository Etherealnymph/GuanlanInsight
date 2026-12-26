#requires -version 5.1
<#
.SYNOPSIS
  Builds, aligns and signs the 观澜 / Insight Space APK without Gradle.

.DESCRIPTION
  Build the application in dist/ with a
  JDK 17 and Android SDK build-tools 34.0.0 / platform android-34.

  The default tool paths point at the _tools folder next to this project. Pass
  -JdkPath and -SdkPath when using Android Studio's bundled JDK/SDK instead.

.EXAMPLE
  powershell -File .\build-apk.ps1

.EXAMPLE
  .\build-apk.ps1 -JdkPath $env:JAVA_HOME `
                  -SdkPath $env:ANDROID_HOME
#>
[CmdletBinding()]
param(
    [string]$JdkPath = '',
    [string]$SdkPath = '',
    [int]$VersionCode = 10,
    [string]$VersionName = '1.4.4'
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

if ([string]::IsNullOrWhiteSpace($JdkPath)) {
    $localJdk = Join-Path $PSScriptRoot '..\_tools\jdk'
    $JdkPath = if ($env:JAVA_HOME) { $env:JAVA_HOME } elseif (Test-Path $localJdk) {
        $localJdk
    } else {
        Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
    }
}
if ([string]::IsNullOrWhiteSpace($SdkPath)) {
    $localSdk = Join-Path $PSScriptRoot '..\_tools\sdk'
    $SdkPath = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } elseif (Test-Path $localSdk) {
        $localSdk
    } else {
        Join-Path $env:LOCALAPPDATA 'Android\Sdk'
    }
}

$projectRoot = $PSScriptRoot
$appRoot = Join-Path $projectRoot 'app\src\main'
$buildRoot = Join-Path $projectRoot 'build\manual'
$distRoot = Join-Path $projectRoot 'dist'
$packageName = 'com.etherealnymph.guanlan'
$buildTools = Join-Path $SdkPath 'build-tools\34.0.0'
$androidJar = Join-Path $SdkPath 'platforms\android-34\android.jar'
$java = Join-Path $JdkPath 'bin\java.exe'
$javac = Join-Path $JdkPath 'bin\javac.exe'
$keytool = Join-Path $JdkPath 'bin\keytool.exe'
$aapt2 = Join-Path $buildTools 'aapt2.exe'
$zipalign = Join-Path $buildTools 'zipalign.exe'
$d8Jar = Join-Path $buildTools 'lib\d8.jar'
$apksignerJar = Join-Path $buildTools 'lib\apksigner.jar'
# Use a separate key for the side-by-side application ID. The keystore
# and its optional Windows DPAPI password are never copied into dist.
$keyDir = Join-Path $env:LOCALAPPDATA 'Guanlan\AndroidSigning\GuanlanInsight'
$keystore = if ($env:APK_KEYSTORE_PATH) { $env:APK_KEYSTORE_PATH } else { Join-Path $keyDir 'next.p12' }
$keyAlias = 'guanlan'

foreach ($required in @($java, $javac, $aapt2, $zipalign, $androidJar, $d8Jar, $apksignerJar)) {
    if (-not (Test-Path $required)) {
        throw "Missing build tool: $required"
    }
}

$env:JAVA_HOME = $JdkPath
$env:Path = "$(Join-Path $JdkPath 'bin');$env:Path"

if (Test-Path $buildRoot) {
    $resolved = (Resolve-Path -LiteralPath $buildRoot).Path
    if ($resolved -ne (Join-Path $PSScriptRoot 'build\manual') -or
        (Get-Item -LiteralPath (Split-Path $resolved), $resolved | Where-Object LinkType)) {
        throw 'Refusing to clean an unexpected build path.'
    }
    Remove-Item -LiteralPath $resolved -Recurse -Force
}
New-Item -ItemType Directory -Force -Path `
    (Join-Path $buildRoot 'gen'), `
    (Join-Path $buildRoot 'classes'), `
    (Join-Path $buildRoot 'dex'), `
    $distRoot | Out-Null

# AGP 8 expects the namespace in build.gradle.kts, not in the source manifest.
# The standalone aapt2 link step still needs a package attribute, so inject it
# into a generated copy of the manifest (the source file stays AGP-compatible).
$manifestText = Get-Content (Join-Path $appRoot 'AndroidManifest.xml') -Encoding UTF8 -Raw
if ($manifestText -notmatch 'package\s*=') {
    $manifestText = $manifestText -replace '<manifest\s', "<manifest package=`"$packageName`" "
}
$manifestFile = Join-Path $buildRoot 'AndroidManifest.xml'
[System.IO.File]::WriteAllText($manifestFile, $manifestText, [System.Text.UTF8Encoding]::new($false))

Write-Host '[1/7] Compiling resources' -ForegroundColor Cyan
& $aapt2 compile --dir (Join-Path $appRoot 'res') -o (Join-Path $buildRoot 'compiled.zip')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile failed' }

Write-Host '[2/7] Linking resources and generating R.java' -ForegroundColor Cyan
& $aapt2 link `
    -o (Join-Path $buildRoot 'app-unsigned.apk') `
    -I $androidJar `
    --manifest $manifestFile `
    --java (Join-Path $buildRoot 'gen') `
    --proguard (Join-Path $buildRoot 'resources.pro') `
    --min-sdk-version 29 `
    --target-sdk-version 34 `
    --rename-manifest-package "$packageName.next" `
    --version-code $VersionCode `
    --version-name $VersionName `
    --auto-add-overlay `
    (Join-Path $buildRoot 'compiled.zip')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link failed' }

Write-Host '[3/7] Compiling Java sources' -ForegroundColor Cyan
$javaFiles = @(
    Get-ChildItem (Join-Path $appRoot 'java') -Recurse -Filter '*.java' |
        ForEach-Object { $_.FullName }
    Get-ChildItem (Join-Path $buildRoot 'gen') -Recurse -Filter '*.java' |
        ForEach-Object { $_.FullName }
)
& $javac `
    -encoding UTF-8 `
    --release 11 `
    -classpath $androidJar `
    -d (Join-Path $buildRoot 'classes') `
    @javaFiles
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

Write-Host '[4/7] Optimizing and dexing classes' -ForegroundColor Cyan
$classFiles = @(
    Get-ChildItem (Join-Path $buildRoot 'classes') -Recurse -Filter '*.class' |
        ForEach-Object { $_.FullName }
)
& $java -cp $d8Jar com.android.tools.r8.R8 `
    --pg-conf (Join-Path $buildRoot 'resources.pro') `
    --pg-conf (Join-Path $projectRoot 'app\proguard-rules.pro') `
    --lib $androidJar `
    --min-api 29 `
    --release `
    --output (Join-Path $buildRoot 'dex') `
    @classFiles
if ($LASTEXITCODE -ne 0) { throw 'R8 failed' }

Write-Host '[5/7] Packaging classes.dex' -ForegroundColor Cyan
Add-Type -AssemblyName System.IO.Compression.FileSystem -ErrorAction SilentlyContinue
$apkPath = Join-Path $buildRoot 'app-unsigned.apk'
$dexPath = Join-Path $buildRoot 'dex\classes.dex'
$zip = [System.IO.Compression.ZipFile]::Open($apkPath, 'Update')
try {
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
        $zip,
        $dexPath,
        'classes.dex',
        [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
} finally {
    $zip.Dispose()
}

Write-Host '[6/7] Aligning APK' -ForegroundColor Cyan
$aligned = Join-Path $buildRoot 'app-aligned.apk'
& $zipalign -p -f 4 $apkPath $aligned
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

Write-Host '[7/7] Signing APK' -ForegroundColor Cyan
$clearPassword = $false
try {
    if (-not $env:APK_KEYSTORE_PASSWORD) {
        $protected = Join-Path $keyDir 'password.dpapi'
        if ($env:APK_KEYSTORE_PATH -or -not (Test-Path -LiteralPath $protected) -or -not (Test-Path -LiteralPath $keystore)) {
            throw 'Set APK_KEYSTORE_PASSWORD before creating or signing an APK.'
        }
        Add-Type -AssemblyName System.Security
        $bytes = [Security.Cryptography.ProtectedData]::Unprotect(
            [IO.File]::ReadAllBytes($protected), $null, [Security.Cryptography.DataProtectionScope]::CurrentUser)
        $clearPassword = $true
        try { $env:APK_KEYSTORE_PASSWORD = [Text.Encoding]::UTF8.GetString($bytes) }
        finally { [Array]::Clear($bytes, 0, $bytes.Length) }
    }
    if (-not (Test-Path -LiteralPath $keystore)) {
        New-Item -ItemType Directory -Force -Path (Split-Path $keystore) | Out-Null
        & $keytool -genkeypair `
            -keystore $keystore `
            -storepass:env APK_KEYSTORE_PASSWORD `
            -alias $keyAlias `
            -keypass:env APK_KEYSTORE_PASSWORD `
            -dname 'CN=Guanlan Insight, O=Ethereal Nymph, C=CN' `
            -keyalg RSA `
            -keysize 2048 `
            -validity 10000 `
            -noprompt
        if ($LASTEXITCODE -ne 0) { throw 'keytool failed' }
    }

    $output = Join-Path $distRoot "GuanlanInsight-$VersionName.apk"
    & $java -jar $apksignerJar sign `
        --ks $keystore `
        --ks-pass env:APK_KEYSTORE_PASSWORD `
        --key-pass env:APK_KEYSTORE_PASSWORD `
        --ks-key-alias $keyAlias `
        --v1-signing-enabled false `
        --v2-signing-enabled true `
        --v3-signing-enabled true `
        --out $output `
        $aligned
    if ($LASTEXITCODE -ne 0) { throw 'apksigner failed' }

} finally {
    if ($clearPassword) { Remove-Item Env:APK_KEYSTORE_PASSWORD -ErrorAction SilentlyContinue }
}

& $java -jar $apksignerJar verify --verbose $output
if ($LASTEXITCODE -ne 0) { throw 'APK verification failed' }

$size = (Get-Item $output).Length
Write-Host ''
Write-Host "Built: $output" -ForegroundColor Green
Write-Host ("Size : {0:N0} bytes" -f $size) -ForegroundColor Green
