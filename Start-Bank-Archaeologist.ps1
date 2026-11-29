param([switch]$Check, [switch]$Offline)

$ErrorActionPreference = 'Stop'
$savedJavaHome = $env:JAVA_HOME
$savedGradleHome = $env:GRADLE_USER_HOME
$savedDebug = $env:DEBUG
Push-Location $PSScriptRoot
try {
    $env:DEBUG = ''
    # Reuse the existing development tools when available; installed JDKs work too.
    $toolsDirectory = Join-Path (Split-Path $PSScriptRoot -Parent) '.kawaii-tools'
    $jdkDirectory = Join-Path $toolsDirectory 'jdk'
    if (Test-Path -LiteralPath $jdkDirectory) {
        $compiler = Get-ChildItem -LiteralPath $jdkDirectory -Directory |
            Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName 'bin\javac.exe') } |
            Select-Object -First 1
        if ($compiler) {
            $env:JAVA_HOME = $compiler.FullName
            $env:GRADLE_USER_HOME = Join-Path $toolsDirectory 'gradle-cache'
        }
    }
    if (!$env:JAVA_HOME -or !(Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin\javac.exe'))) {
        throw 'Set JAVA_HOME to a Java 11 JDK and try again. Install a Java 11 JDK if one is not available.'
    }
    $gradleArguments = @('--no-daemon', '--console=plain')
    if ($Offline) { $gradleArguments += '--offline' }
    if ($Check) { $gradleArguments += @('test', 'jar') }
    else { $gradleArguments += 'run' }
    & .\gradlew.bat @gradleArguments
    if ($LASTEXITCODE -ne 0) { throw "Gradle exited with code $LASTEXITCODE" }
} finally {
    $env:JAVA_HOME = $savedJavaHome
    $env:GRADLE_USER_HOME = $savedGradleHome
    $env:DEBUG = $savedDebug
    Pop-Location
}
