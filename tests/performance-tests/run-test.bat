@echo off
if "%1"=="" (
  echo usage: run-test.bat smoke^|load^|stress^|spike^|endurance
  exit /b 1
)
set K6_WEB_DASHBOARD=true
set K6_WEB_DASHBOARD_EXPORT=reports\%1-report.html
k6 run --summary-export reports\%1-summary.json tests\%1-test.js
