@echo off
call "%~dp0run.cmd" --grading %*
exit /b %errorlevel%
