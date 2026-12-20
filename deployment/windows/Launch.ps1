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
$java = (Get-Command java.exe -ErrorAction SilentlyContinue | Select-Object -First 1).Source
if (!$java -and $env:JAVA_HOME) { $java=Join-Path $env:JAVA_HOME 'bin/java.exe' }
if (!$java -or !(Test-Path -LiteralPath $java)) { throw 'Install Temurin Java 21 x64 with Add to PATH, then reopen Start.cmd.' }
if (!(Test-Path -LiteralPath 'Aushadhi.jar')) { throw 'Extract the entire ZIP before starting.' }

if ($needsLogin) {
    & $java -jar Aushadhi.jar --set-login
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    if (!(Test-Path -LiteralPath 'application.properties')) { throw 'Login setup cancelled.' }
    if ($SetLogin) { exit 0 }
}
$local = !$env:ORACLE_URL -and !$env:ORACLE_USER
if (!$env:ORACLE_URL) { $env:ORACLE_URL='jdbc:oracle:thin:@//localhost:1521/FREEPDB1' }
if (!$env:ORACLE_USER) { $env:ORACLE_USER='AUSHADHI' }
if ($env:ORACLE_USER -in 'SYS','SYSTEM') { throw 'Use an application schema.' }
$dir=Join-Path $env:LOCALAPPDATA 'Aushadhi-Desktop'
New-Item -ItemType Directory -Force -Path $dir | Out-Null
function Read-AushadhiSecret($file,$prompt,$confirm) {
    $path=Join-Path $dir $file
    if (Test-Path -LiteralPath $path) {
        $secret=Import-Clixml -LiteralPath $path
    } else {
        $secret=Read-Host $prompt -AsSecureString
        if (!$secret.Length) { throw 'Password required.' }
        if ($confirm) {
            if ($secret.Length -lt 12) { throw 'Choose 12 or more characters.' }
            $repeat=Read-Host 'Repeat admin password' -AsSecureString
            if ([Net.NetworkCredential]::new('', $secret).Password -cne [Net.NetworkCredential]::new('', $repeat).Password) { throw 'Passwords do not match.' }
        }
        $secret | Export-Clixml -LiteralPath $path -NoClobber
    }
    return [Net.NetworkCredential]::new('', $secret).Password
}
if (!$env:ORACLE_PASSWORD) {
    if ($local) {
        $env:ORACLE_PASSWORD=Read-AushadhiSecret 'oracle.xml' 'Enter the Oracle AUSHADHI password from database setup' $false
    } else {
        $env:ORACLE_PASSWORD=[Net.NetworkCredential]::new('',(Read-Host 'Enter Oracle application password' -AsSecureString)).Password
    }
}

Write-Host 'After Started Application appears, open http://127.0.0.1:8080 and sign in with your configured username.'
Write-Host 'Keep this console open. Press Ctrl+C to stop.'
& $java -jar Aushadhi.jar '--server.address=127.0.0.1' '--logging.level.org.springframework.boot=INFO' '--logging.level.org.springframework.web.servlet.DispatcherServlet=INFO' '--logging.level.org.hibernate.SQL=INFO' '--logging.level.org.springframework.jdbc.core.JdbcTemplate=INFO'
exit $LASTEXITCODE
