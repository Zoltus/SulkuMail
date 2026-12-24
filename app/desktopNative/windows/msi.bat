@echo off
rem Makes the installer. Arguments: WiX's folder, the app's folder, its version, the msi to make.
"%~1\heat" dir "%~2" -nologo -ag -srd -sreg -scom -sfrag -suid -cg Files -dr INSTALLDIR -var var.App -out Files.wxs || exit /b 1
"%~1\candle" -nologo -arch x64 "-dApp=%~2" "-dVersion=%~3" "%~dp0SulkuMail.wxs" Files.wxs || exit /b 1
rem The checks left out are against installing for one user, and against updating to the same version.
"%~1\light" -nologo -ext "%~1\WixUtilExtension.dll" -sice:ICE38 -sice:ICE61 -sice:ICE64 -sice:ICE91 -dcl:low -spdb -out "%~4" SulkuMail.wixobj Files.wixobj
