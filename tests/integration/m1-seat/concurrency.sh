#!/usr/bin/env bash
# M1-002. Run from a checkout with JDK 17, Maven and Docker. Requires local port 18089.
set -euo pipefail
cd "$(dirname "$0")/../../.."
if [[ -x /usr/libexec/java_home ]]; then
    JAVA_HOME=$(/usr/libexec/java_home -v 17)
    export JAVA_HOME
fi
export DB_USERNAME=campus
DB_PASSWORD=$(openssl rand -hex 16)
export DB_PASSWORD
cid=$(docker run -d --rm -p 127.0.0.1::3306 \
    -e MYSQL_DATABASE=m1_concurrency_test -e MYSQL_RANDOM_ROOT_PASSWORD=yes \
    -e MYSQL_USER="$DB_USERNAME" -e MYSQL_PASSWORD="$DB_PASSWORD" mysql:8.0)
trap 'docker stop "$cid" >/dev/null || true' EXIT
endpoint=$(docker port "$cid" 3306/tcp)
[[ "$endpoint" =~ ^127\.0\.0\.1:[0-9]+$ ]]
suffix='/m1_concurrency_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai'
docker run --rm --network "container:$cid" -v "$PWD/database:/flyway/sql:ro" \
    -e FLYWAY_USER="$DB_USERNAME" -e FLYWAY_PASSWORD="$DB_PASSWORD" flyway/flyway:10 \
    "-url=jdbc:mysql://127.0.0.1:3306$suffix" -connectRetries=60 \
    -locations=filesystem:/flyway/sql/migration,filesystem:/flyway/sql/seed migrate
export DB_URL="jdbc:mysql://$endpoint$suffix"
export M1_TEST_CONCURRENCY_DB=true
mvn -B -f backend/pom.xml -pl app -am -Dtest=M1ConcurrencyIntegrationTest,M1ReminderIntegrationTest \
    -Dsurefire.failIfNoSpecifiedTests=false test
grep -F 'Tests run: 7, Failures: 0, Errors: 0, Skipped: 0' \
    backend/app/target/surefire-reports/com.campus.app.M1ConcurrencyIntegrationTest.txt
grep -F 'Tests run: 2, Failures: 0, Errors: 0, Skipped: 0' \
    backend/app/target/surefire-reports/com.campus.d.notifyaudit.M1ReminderIntegrationTest.txt
