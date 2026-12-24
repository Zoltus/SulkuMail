@echo off
rem Compiles webview2.cpp and SulkuMail.rc. Arguments: the WebView2 SDK's nupkg file, GraalVM's folder, the dll and res to make, the app's version.
for /f "usebackq delims=" %%i in (`"%ProgramFiles(x86)%\Microsoft Visual Studio\Installer\vswhere.exe" -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath`) do set VS=%%i
if not defined VS echo Visual Studio's C++ tools are needed. & exit /b 1
call "%VS%\VC\Auxiliary\Build\vcvars64.bat" >nul || exit /b 1
"%SystemRoot%\System32\tar.exe" -xf "%~1" build/native || exit /b 1
set VERSION=%~5
rc /nologo /dNUMBERS=%VERSION:.=,% /dTEXT=\"%VERSION%\" /fo "%~4" "%~dp0SulkuMail.rc" || exit /b 1
cl /nologo /LD /O2 /MT /EHsc /W3 /std:c++17 /DUNICODE /I"%~2\include" /I"%~2\include\win32" /I"build\native\include" "%~dp0webview2.cpp" ^
  /link "build\native\x64\WebView2LoaderStatic.lib" "%~2\lib\jawt.lib" user32.lib ole32.lib advapi32.lib shell32.lib shlwapi.lib version.lib /OUT:"%~3"
