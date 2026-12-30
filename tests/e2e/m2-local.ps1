# Run from repository root using PowerShell 7. Supply a local M1 + M2 Spring Boot jar.
param([Parameter(Mandatory)][string]$Jar)
$ErrorActionPreference='Stop'
if (!$env:M2_DEMO_PASSWORD) { throw 'Set M2_DEMO_PASSWORD to the local demo seed password' }
$Jar=(Resolve-Path $Jar).Path
$root=Join-Path $env:TEMP ('m2integration'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory $root | Out-Null
mysqld.exe --no-defaults --initialize-insecure "--datadir=$root"
if($LASTEXITCODE){throw 'init'}
if(Test-NetConnection 127.0.0.1 -Port 18317 -InformationLevel Quiet -WarningAction SilentlyContinue){throw 'App port busy'}
$server=Start-Process mysqld.exe -ArgumentList "--no-defaults --datadir=$root --port=33957 --bind-address=127.0.0.1 --mysqlx=0 --default-time-zone=+00:00" -WindowStyle Hidden -PassThru
$argsDb=@('--no-defaults','--host=127.0.0.1','--port=33957','-uroot')
try {
Start-Sleep 5
if($server.HasExited){throw 'startup'}
$actual=mysql.exe @argsDb -N -e 'SELECT @@datadir'
if ($LASTEXITCODE -or [IO.Path]::GetFullPath($actual).TrimEnd('\') -ne $root) { throw 'Unexpected MySQL instance' }
mysql.exe @argsDb -e 'CREATE DATABASE m2check'
if($LASTEXITCODE){throw 'db'}
foreach($file in Get-ChildItem database/migration/*.sql,database/seed/*.sql){mysql.exe @argsDb --default-character-set=utf8mb4 m2check -e "source $((Resolve-Path -Relative $file.FullName).Replace('\','/'))"; if($LASTEXITCODE){throw 'schema'}}
$env:DB_URL='jdbc:mysql://127.0.0.1:33957/m2check?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai'
$env:DB_USERNAME='root'
$env:M2_TEST_DEMO_DB='true'
@'

                INSERT INTO d_room(id,room_code,room_name,campus,building,room_type,capacity)
                VALUES(8801,'M2TEST','联调教室','测试校区','实验楼','CLASSROOM',30)
                ;

                INSERT INTO d_room_opening_time(room_id,weekday,open_time,close_time)
                VALUES(8801,1,'08:00','20:00')
                ;

                INSERT INTO d_room_opening_time(room_id,weekday,open_time,close_time)
                VALUES(8801,2,'08:00','20:00')
                ;

                INSERT INTO d_room_opening_time(room_id,weekday,open_time,close_time)
                VALUES(8801,3,'08:00','20:00')
                ;

                INSERT INTO d_room_opening_time(room_id,weekday,open_time,close_time)
                VALUES(8801,4,'08:00','20:00')
                ;

                INSERT INTO d_room_opening_time(room_id,weekday,open_time,close_time)
                VALUES(8801,5,'08:00','20:00')
                ;

                INSERT INTO d_room_opening_time(room_id,weekday,open_time,close_time)
                VALUES(8801,6,'08:00','20:00')
                ;

                INSERT INTO d_room_opening_time(room_id,weekday,open_time,close_time)
                VALUES(8801,7,'08:00','20:00')
                ;
'@ | mysql.exe @argsDb --default-character-set=utf8mb4 m2check
if($LASTEXITCODE){throw 'fixture'}
$env:WEBROOT=(Resolve-Path frontend/dist).Path
$app=Start-Process "$env:JAVA_HOME/bin/java.exe" -ArgumentList "-jar `"$Jar`" --server.address=127.0.0.1 --server.port=18317 --spring.datasource.password= --m2.sync.delay=800 --m2.delivery.delay=800 --m2.expiry.delay=800" -WindowStyle Hidden -PassThru -RedirectStandardOutput "$root/app.log" -RedirectStandardError "$root/app.err"
try {
for($i=0;$i -lt 55;$i++){if($app.HasExited){Get-Content "$root/app.log" -Tail 5;throw 'startup'}; if((curl.exe --noproxy '*' -s -o NUL -w '%{http_code}' http://127.0.0.1:18317/api/v1/health) -eq '200'){break}; Start-Sleep 1}
if ($app.HasExited -or $i -ge 55) { throw 'App not ready' }
node.exe tests/e2e/m2-flow.cjs
if ($LASTEXITCODE) { throw 'Browser flow failed' }
# Wait for the final pending task before advancing the clock. Otherwise the
# delivery worker correctly suppresses the obsolete reminder after expiry.
for ($n=0; $n -lt 30; $n++) {
    $sent=mysql.exe @argsDb -N m2check -e "SELECT COUNT(*) FROM d_notification WHERE source_module='M2' AND business_id='3' AND notification_type LIKE 'TODO-%'"
    if (!$LASTEXITCODE -and $sent -eq 1) { break }
    Start-Sleep 1
}
if ($n -eq 30) { throw 'Pending reminder missing before simulated expiry' }
mysql.exe @argsDb m2check -e "UPDATE m2_classroom_application SET deadline_at=UTC_TIMESTAMP()+INTERVAL 8 HOUR WHERE id=3"
if ($LASTEXITCODE) { throw 'Failed to simulate deadline' }
$check=@'
SELECT
  (SELECT GROUP_CONCAT(status ORDER BY id) FROM m2_classroom_application)='已撤销,已驳回,超时撤销'
  AND (SELECT COUNT(*) FROM m2_resource_sync WHERE status='已成功')=2
  AND (SELECT COUNT(*) FROM m1_seat_constraint WHERE source_module='M2' AND status='RELEASED')=1
  AND (SELECT COUNT(*) FROM m2_event_outbox WHERE status='已接收')=24
  AND (SELECT COUNT(*) FROM m2_event_outbox WHERE status<>'已接收')=0
  AND (SELECT COUNT(*) FROM d_notification)=9
  AND (SELECT COUNT(*) FROM d_audit_log WHERE business_type='APPROVAL_RULE')=5
'@
for ($n=0; $n -lt 30; $n++) {
    $ok=mysql.exe @argsDb --default-character-set=utf8mb4 -N m2check -e $check
    if (!$LASTEXITCODE -and $ok -eq '1') { break }
    Start-Sleep 1
}
if ($n -eq 30) { throw 'Database assertions failed' }
Write-Output 'M2 browser and database assertions passed'
}finally{if(!$app.HasExited){Stop-Process -Id $app.Id}}
}finally{if(!$server.HasExited){if ($actual -and [IO.Path]::GetFullPath($actual).TrimEnd('\') -eq $root) { mysqladmin.exe @argsDb shutdown } else { Stop-Process -Id $server.Id }}}
