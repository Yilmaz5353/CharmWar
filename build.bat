@echo off
setlocal
chcp 65001 >nul
cd /d "%~dp0"

echo ==========================================
echo           CHARMWAR - BUILD
echo ==========================================

where mvn >nul 2>nul
if errorlevel 1 (
    echo [HATA] Maven bulunamadi.
    echo Maven 3.9+ kurup PATH'e ekle, sonra bu dosyayi yeniden calistir.
    echo Java 25 JDK de kurulu olmali.
    pause
    exit /b 1
)

for /f "tokens=3" %%v in ('java -XshowSettings:properties -version 2^>^&1 ^| findstr /c:"java.specification.version"') do set JAVA_MAJOR=%%v
if not defined JAVA_MAJOR (
    echo [HATA] Java surumu okunamadi.
    pause
    exit /b 1
)
if %JAVA_MAJOR% LSS 25 (
    echo [HATA] Java 25 veya uzeri gerekli. Bulunan ana surum: %JAVA_MAJOR%
    pause
    exit /b 1
)

echo Java ana surumu: %JAVA_MAJOR%
echo Maven ile Spigot 26.2 API bagimliligi indiriliyor ve eklenti derleniyor...
mvn -U clean package
if errorlevel 1 (
    echo.
    echo [HATA] Derleme basarisiz. Yukaridaki Maven hatasini kontrol et.
    pause
    exit /b 1
)

echo.
echo [OK] Plugin hazir:
echo %CD%\target\CharmWar-1.0.0.jar
echo Bu JAR'i sunucunun plugins klasorune koyup sunucuyu yeniden baslat.
pause
