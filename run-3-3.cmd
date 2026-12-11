@echo off
setlocal EnableExtensions
cd /d "%~dp0"
title P2 demo 3.3
call run.cmd --demo --db ".\data\video-run-3-3"
endlocal
