param(
    [Parameter(Mandatory = $true)][string]$IdeHome,
    [Parameter(Mandatory = $true)][string]$JdkHome,
    [string]$JunitJar,
    [string]$HamcrestJar
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
Push-Location $projectRoot
try {
    [xml]$manifest = Get-Content src/main/resources/META-INF/plugin.xml
    $version = $manifest.'idea-plugin'.version
    $output = Join-Path $projectRoot "build/local-plugin-$version"
    $classes = Join-Path $output 'classes'
    New-Item -ItemType Directory -Force $classes | Out-Null
    $jars = Get-ChildItem (Join-Path $IdeHome 'lib') -Filter '*.jar' |
        Where-Object Name -ne 'forms_rt.jar'
    $classPath = $jars.FullName -join ';'
    $sources = (Get-ChildItem src/main/java -Recurse -Filter '*.java').FullName
    $compilerArgs = @('-proc:none', '-classpath', ('"' + $classPath.Replace('\', '/') + '"'),
        '-d', ('"' + $classes.Replace('\', '/') + '"')) +
        ($sources | ForEach-Object { '"' + $_.Replace('\', '/') + '"' })
    $argFile = Join-Path $output 'javac.args'
    $compilerArgs | Set-Content $argFile -Encoding UTF8
    & (Join-Path $JdkHome 'bin/javac.exe') "@$argFile"
    if ($LASTEXITCODE -ne 0) { throw 'Plugin compilation failed.' }

    if ($JunitJar -and $HamcrestJar) {
        $testClasses = Join-Path $output 'test-classes'
        New-Item -ItemType Directory -Force $testClasses | Out-Null
        $testClassPath = "$classes;$classPath;$JunitJar;$HamcrestJar"
        $testSources = (Get-ChildItem src/test/java -Recurse -Filter '*.java').FullName
        $testArgs = @('-proc:none', '-classpath', ('"' + $testClassPath.Replace('\', '/') + '"'),
            '-d', ('"' + $testClasses.Replace('\', '/') + '"')) +
            ($testSources | ForEach-Object { '"' + $_.Replace('\', '/') + '"' })
        $testArgs | Set-Content $argFile -Encoding UTF8
        & (Join-Path $JdkHome 'bin/javac.exe') "@$argFile"
        if ($LASTEXITCODE -ne 0) { throw 'Test compilation failed.' }
        @('-classpath', ('"' + "$testClasses;$testClassPath".Replace('\', '/') + '"'),
            'org.junit.runner.JUnitCore', 'com.victrix.plugins.RemoteProjectGroupsTest') |
            Set-Content $argFile -Encoding UTF8
        & (Join-Path $JdkHome 'bin/java.exe') "@$argFile"
        if ($LASTEXITCODE -ne 0) { throw 'Tests failed.' }
    }

    $pluginFolder = Join-Path $output 'RemoteGroups'
    $pluginLib = Join-Path $pluginFolder 'lib'
    New-Item -ItemType Directory -Force $pluginLib | Out-Null
    $pluginJar = Join-Path $pluginLib 'RemoteGroups.jar'
    & (Join-Path $JdkHome 'bin/jar.exe') --create --file $pluginJar -C $classes . -C src/main/resources .
    if ($LASTEXITCODE -ne 0) { throw 'JAR packaging failed.' }
    New-Item -ItemType Directory -Force build/distributions | Out-Null
    $archive = Join-Path $projectRoot "build/distributions/RemoteGroups-$version.zip"
    Compress-Archive -Path $pluginFolder -DestinationPath $archive -Force
    Write-Output $archive
} finally {
    Pop-Location
}
