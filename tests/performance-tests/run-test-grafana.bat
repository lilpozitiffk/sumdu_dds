@echo off
if "%1"=="" (
  echo usage: run-test-grafana.bat smoke^|load^|stress^|spike^|endurance^|isolation [k6 options]
  exit /b 1
)
set K6_PROMETHEUS_RW_SERVER_URL=http://localhost:9090/api/v1/write
set K6_PROMETHEUS_RW_TREND_STATS=p(95),p(99),avg,max
set K6_PROMETHEUS_RW_TREND_AS_NATIVE_HISTOGRAM=true
set K6_WEB_DASHBOARD=true
set K6_WEB_DASHBOARD_EXPORT=reports\%1-report.html
k6 run -o experimental-prometheus-rw --tag testid=%1 --summary-export reports\%1-summary.json %2 %3 %4 %5 %6 %7 %8 %9 tests\%1-test.js
