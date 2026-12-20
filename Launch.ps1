param([switch]$SetLogin, [switch]$InteractiveWindow)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot

# VS Code Output redirects the console handles. Java Console.readPassword needs a real terminal.
$needsLogin = $SetLogin -or !(Test-Path -LiteralPath 'application.properties')
if ($needsLogin -and ([Console]::IsInputRedirected -or [Console]::IsOutputRedirected)) {
    if ($InteractiveWindow) {
        throw 'Open Windows Terminal in the Aushadhi folder and run .\Set-Login.cmd.'
    }
    $arguments = @('-NoProfile','-NoExit','-ExecutionPolicy','RemoteSigned','-File',('"' + $PSCommandPath + '"'),'-InteractiveWindow')
    if ($SetLogin) { $arguments += '-SetLogin' }
    Start-Process -FilePath "$PSHOME\powershell.exe" -ArgumentList $arguments -WorkingDirectory $PSScriptRoot -WindowStyle Normal
    Write-Host 'Continue in the new PowerShell window. Passwords are hidden while you type.'
    exit 42
}
$java = Get-Command java.exe -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty Source
if ($env:JAVA_HOME) { $java = Join-Path $env:JAVA_HOME 'bin/java.exe' }
if (!$java) {
    $java = Get-ChildItem "$HOME\.vscode\extensions\redhat.java-*\jre\*\bin\java.exe" | Sort-Object FullName -Descending | Select-Object -First 1 -ExpandProperty FullName
}
if (!$java) { throw 'Install a JDK (17 or newer) or set JAVA_HOME.' }
if (!(Test-Path target/Aushadhi.jar)) {
    $env:JAVA_HOME=Split-Path (Split-Path $java)
    & .\mvnw.cmd package
    if ($LASTEXITCODE) { throw 'Maven build failed' }
}

if (Test-Path -LiteralPath target/Aushadhi-next.jar) {
    Move-Item -LiteralPath target/Aushadhi-next.jar -Destination target/Aushadhi.jar -Force
}
if ($needsLogin) {
    & $java -jar target/Aushadhi.jar --set-login
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    if (!(Test-Path -LiteralPath 'application.properties')) { throw 'Login setup cancelled.' }
    if ($SetLogin) { exit 0 }
}
if (!$env:ORACLE_USER) { $env:ORACLE_USER='AUSHADHI' }
if ($env:ORACLE_USER -in 'SYS','SYSTEM') { throw 'Use a dedicated application schema' }
if (!$env:ORACLE_PASSWORD) {
    $dbFile=Join-Path $env:LOCALAPPDATA 'Aushadhi-Oracle.xml'
    if ((!$env:ORACLE_URL -or $env:ORACLE_URL -eq 'jdbc:oracle:thin:@//localhost:1521/FREEPDB1') -and $env:ORACLE_USER -eq 'AUSHADHI' -and (Test-Path $dbFile)) {
        $dbSecret=Import-Clixml -Path $dbFile
    } else {
        $dbSecret=Read-Host 'Oracle application password' -AsSecureString
    }
    $env:ORACLE_PASSWORD=[System.Net.NetworkCredential]::new('', $dbSecret).Password
}
Write-Host 'Spring Boot logs appear here and in logs\aushadhi.log.'
Write-Host 'After startup, visit http://127.0.0.1:8080 and sign in with your configured username. Press Ctrl+C to stop.'

& $java -jar target/Aushadhi.jar


exit $LASTEXITCODE
