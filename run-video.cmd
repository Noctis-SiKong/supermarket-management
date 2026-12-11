@echo off
setlocal EnableExtensions
cd /d "%~dp0"
title P2 demo
call run.cmd --demo --db ".\data\video-run-20261211"
endlocal
