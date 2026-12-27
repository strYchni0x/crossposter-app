# Legt den Upload-Schluessel fuer Google Play an und schreibt keystore.properties (beides steht in .gitignore).
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$jks = Join-Path $root 'crossposter-upload.jks'
$props = Join-Path $root 'keystore.properties'
if ((Test-Path $jks) -or (Test-Path $props)) { throw "Schluessel oder keystore.properties gibt es schon, nichts geaendert." }

function Read-Secret($prompt) { [System.Net.NetworkCredential]::new('', (Read-Host $prompt -AsSecureString)).Password }
$pw = Read-Secret 'Neues Passwort (mindestens 12 Zeichen: Buchstaben, Ziffern, . _ -)'
if ($pw -notmatch '^[A-Za-z0-9._-]{12,}$') { throw 'Bitte mindestens 12 Zeichen, nur Buchstaben, Ziffern, Punkt, Unterstrich, Minus.' }
if ($pw -cne (Read-Secret 'Passwort wiederholen')) { throw 'Die Passwoerter sind verschieden.' }

$javaHome = if ($env:JAVA_HOME) { $env:JAVA_HOME } else { 'C:\Program Files\Android\Android Studio\jbr' }
$env:CP_UPLOAD_PW = $pw
try {
    & "$javaHome\bin\keytool.exe" -genkeypair -keystore $jks -storetype PKCS12 -alias upload -keyalg RSA -keysize 4096 `
        -validity 10950 -dname 'CN=Crossposter' -storepass:env CP_UPLOAD_PW
    if ($LASTEXITCODE -ne 0) { throw "keytool ist gescheitert (Code $LASTEXITCODE)." }
} finally { Remove-Item Env:CP_UPLOAD_PW }
[System.IO.File]::WriteAllText($props, "storeFile=crossposter-upload.jks`nstorePassword=$pw`nkeyAlias=upload`nkeyPassword=$pw`n")
Write-Host "Fertig: $jks"
Write-Host 'Bitte Datei und Passwort ausserhalb dieses Rechners sichern.'
