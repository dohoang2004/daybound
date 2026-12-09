# Tạo khoá ký chính thức cho Ngày Đến. Chạy MỘT lần, tự gõ mật khẩu.
# Khoá và mật khẩu nằm ngoài kho code: %USERPROFILE%\.ngayden\
$dir = Join-Path $env:USERPROFILE ".ngayden"
$store = Join-Path $dir "ngayden-release.jks"
$props = Join-Path $dir "release.properties"
if (Test-Path $store) { Write-Host "Đã có khoá ở $store, không tạo lại." -ForegroundColor Yellow; exit 1 }
New-Item -ItemType Directory -Force $dir | Out-Null

$keytool = "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe"
if (-not (Test-Path $keytool)) { $keytool = Join-Path $env:JAVA_HOME "bin\keytool.exe" }

$p1 = Read-Host "Đặt mật khẩu khoá (ít nhất 8 ký tự)" -AsSecureString
$p2 = Read-Host "Gõ lại mật khẩu" -AsSecureString
$plain = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($p1))
$again = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($p2))
if ($plain -ne $again -or $plain.Length -lt 8) { Write-Host "Mật khẩu không khớp hoặc quá ngắn." -ForegroundColor Red; exit 1 }

& $keytool -genkeypair -v -keystore $store -alias ngayden -keyalg RSA -keysize 4096 -validity 36500 `
  -storepass $plain -keypass $plain -dname "CN=Ngay Den, O=dohoang2004, C=VN"
if ($LASTEXITCODE -ne 0) { Write-Host "keytool lỗi." -ForegroundColor Red; exit 1 }

# Gradle đọc tệp này khi build bản release. Dấu \ phải viết thành /.
@"
storeFile=$($store -replace '\\','/')
storePassword=$plain
keyAlias=ngayden
keyPassword=$plain
"@ | Set-Content -Encoding ascii $props

Write-Host ""
Write-Host "Xong. Khoá: $store" -ForegroundColor Green
Write-Host "Hãy chép CẢ thư mục $dir ra USB hoặc Google Drive và ghi nhớ mật khẩu." -ForegroundColor Green
Write-Host "Mất khoá hoặc mật khẩu thì không ra được bản cập nhật cho người đã cài." -ForegroundColor Green
