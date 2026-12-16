"""Run the real application against an isolated MySQL and an in-process SMTP fixture.

Requires MySQL 8, Python 3.11, a Maven-built backend JAR and installed frontend dependencies.
The test opens loopback-only ports and cleans up the temporary instance when it finishes.
"""
import asyncore
import base64
import concurrent.futures
import json
import os
import secrets
import smtpd
import socket
import subprocess
import sys
import tempfile
import threading
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
MYSQL_BIN = Path(os.environ.get("M3_TEST_MYSQL_BIN", r"C:\Program Files\MySQL\MySQL Server 8.0\bin"))
APP = ROOT / "backend/app/target/app-0.1.0-SNAPSHOT.jar"
NODE = ROOT / "frontend/node_modules/vite/bin/vite.js"
CLIENT = urllib.request.build_opener(urllib.request.ProxyHandler({}))
PICTURE = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a234AAAAASUVORK5CYII=")


def free_port():
    with socket.socket() as handle:
        handle.bind(("127.0.0.1", 0))
        return handle.getsockname()[1]


class TestMailbox(smtpd.SMTPServer):
    def __init__(self):
        super().__init__(("127.0.0.1", 0), None, decode_data=True)
        self.received = []
        self.reject_worker = True

    def process_message(self, peer, mailfrom, rcpttos, data, **kwargs):
        if self.reject_worker and "worker01@campus.edu.cn" in rcpttos:
            return "451 Temporary verification failure"
        self.received.extend(rcpttos)
        return None


def wait_for(operation, predicate=bool, seconds=30):
    deadline = time.monotonic() + seconds
    last = None
    while time.monotonic() < deadline:
        try:
            last = operation()
            if predicate(last):
                return last
        except (OSError, subprocess.CalledProcessError) as error:
            last = error
        time.sleep(0.25)
    raise AssertionError(f"Timed out; last value was {last!r}")


def request(base, path, *, token=None, internal=None, payload=None, headers=None, post=False, expected=(200,)):
    request_headers = dict(headers or {})
    if token:
        request_headers["Authorization"] = "Bearer " + token
    if internal:
        request_headers["X-Internal-Token"] = internal
    if payload is not None and not isinstance(payload, bytes):
        request_headers["Content-Type"] = "application/json"
        payload = json.dumps(payload).encode()
    req = urllib.request.Request(base + path, data=payload, headers=request_headers, method="POST" if post else "GET")
    try:
        result = CLIENT.open(req, timeout=8)
    except urllib.error.HTTPError as error:
        result = error
    with result:
        content = result.read()
        if result.code not in expected:
            raise AssertionError(f"{path}: HTTP {result.code}, {content.decode(errors='replace')}")
        if "json" in result.headers.get("Content-Type", ""):
            return json.loads(content)
        return content


def repair_flow(api, sql, mailbox, internal):
    def login(username):
        return request(api, "/api/v1/auth/login", post=True,
                       payload={"username": username, "password": "Demo@123"})["accessToken"]

    student, other, ops, worker = map(login, ("student01", "student02", "ops01", "worker01"))
    root = "/api/v1/repair-orders"
    assert any(room["id"] == 801 for room in request(api, "/api/v1/repair-rooms", token=student))

    def upload(token, stage):
        boundary = "repair-test-fixture"
        fields = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"stage\"\r\n\r\n{stage}\r\n"
                  f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"fixture.png\"\r\n"
                  "Content-Type: image/png\r\n\r\n").encode()
        data = fields + PICTURE + f"\r\n--{boundary}--\r\n".encode()
        return request(api, "/api/v1/repair-attachments", token=token, post=True, payload=data,
                       headers={"Content-Type": "multipart/form-data; boundary=" + boundary})["id"]

    photo = upload(student, "REPORT")
    report = {"roomId": 801, "seatId": 901, "title": "灯具故障", "category": "LIGHTING",
              "locationDetail": "东侧", "description": "灯具无法开启", "contact": "15500000000",
              "requestId": "integration-report-1", "attachmentIds": [photo]}
    first = request(api, root, token=student, post=True, payload=report)
    assert first["status"] == "PENDING_DISPATCH"
    one = first["id"]
    assert request(api, root, token=student, post=True, payload=report)["id"] == one
    request(api, root, token=student, post=True, payload={**report, "description": "其他"}, expected=(409,))
    request(api, root, token=student, post=True, payload={**report, "roomId": 802, "requestId": "wrong-seat"}, expected=(400,))
    assert request(api, f"{root}/{one}/attachments/{photo}", token=student) == PICTURE
    request(api, f"{root}/{one}/attachments/{photo}", token=other, expected=(404,))
    request(api, f"{root}/{one}", token=other, expected=(404,))
    assert "15500000000" not in sql(f"SELECT contact_cipher FROM m3_repair_order WHERE id={one}")
    print("PASS M3-001/002 report, idempotency, seat validation, private attachment and work order scope")

    def action(order, command, token, data=None, expected=(200,)):
        return request(api, f"{root}/{order}/{command}", token=token, post=True, payload=data, expected=expected)

    assign = {"workerId": 106, "note": "排查故障"}
    action(one, "assign", student, assign, expected=(403,))
    action(one, "assign", ops, {**assign, "workerId": 204})
    action(one, "assign", ops, assign)
    work_order = request(api, f"{root}/{one}", token=ops)
    assert "REASSIGN" in [event["action"] for event in work_order["timeline"]]
    assert work_order["contact"] == "15500000000"
    assert "contact" not in request(api, f"{root}/{one}", token=student)

    def notices():
        return request(api, f"/api/v1/notifications?sourceModule=M3&businessId={one}", token=ops)["items"]

    failure = wait_for(lambda: next((n for n in notices()
                       if n["receiverId"] == 106 and n["status"] == "FAILED"), None))
    retry_path = f"/api/v1/notifications/{failure['id']}/retry"
    headers = {"Idempotency-Key": "integration-retry"}
    request(api, retry_path, token=ops, post=True, expected=(400,))
    request(api, retry_path, token=student, headers=headers, post=True, expected=(403,))
    mailbox.reject_worker = False
    first_retry = request(api, retry_path, token=ops, headers=headers, post=True, expected=(202,))
    assert request(api, retry_path, token=ops, headers=headers, post=True, expected=(202,)) == first_retry
    wait_for(lambda: any(n["id"] == failure["id"] and n["status"] == "SENT" and n["retryCount"] == 1 for n in notices()))
    request(api, retry_path, token=ops, headers={"Idempotency-Key": "integration-retry-new"}, post=True, expected=(409,))
    request(api, "/api/v1/notifications", token=student, expected=(403,))
    request(api, "/api/v1/notifications/me", token=student)
    assert "worker01@campus.edu.cn" in mailbox.received
    print("PASS M3-003 and D-N-002/003: dispatch/reassign, SMTP failure injection, retry replay and scope")

    two = request(api, root, token=student, post=True, payload={**report, "requestId": "integration-report-2",
                                                              "attachmentIds": []})["id"]
    action(two, "assign", ops, assign)

    def order(order_id, status):
        return wait_for(lambda: request(api, f"{root}/{order_id}", token=student), lambda x: x["status"] == status)

    for order_id in [one, two]:
        action(order_id, "start", worker)
        order(order_id, "PROCESSING")
    action(one, "cancel", student, {"reason": "已开工"}, expected=(409,))
    action(one, "progress", worker, {"note": "完成检测"})
    action(one, "complete", worker, {"result": ""}, expected=(400,))
    proof = upload(worker, "RESULT")
    action(one, "complete", worker, {"result": "更换灯具并通电", "attachmentIds": [proof]})
    action(one, "acceptance", worker, {"passed": True}, expected=(403,))
    action(one, "acceptance", student, {"passed": False, "note": "仍有闪烁"})
    assert sql(f"SELECT status FROM m1_seat_constraint WHERE source_module='M3' AND source_id='{one}'") == "ACTIVE"
    action(one, "complete", worker, {"result": "重新固定接线"})
    action(one, "acceptor", ops, {"acceptorId": 105, "reason": "管理员接管验收"})
    action(one, "acceptance", student, {"passed": True}, expected=(403,))
    action(one, "acceptance", ops, {"passed": True})
    wait_for(lambda: sql(f"SELECT status FROM m1_seat_constraint WHERE source_module='M3' AND source_id='{one}'"),
             lambda value: value == "RELEASED")
    assert sql(f"SELECT status FROM m1_seat_constraint WHERE source_module='M3' AND source_id='{two}'") == "ACTIVE"
    action(one, "evaluation", other, {"score": 5}, expected=(403,))
    action(one, "evaluation", student, {"score": 0}, expected=(400,))
    action(one, "evaluation", student, {"score": 5, "comment": "已经可用"})
    action(one, "evaluation", student, {"score": 5}, expected=(409,))
    print("PASS M3-004/006/007/008/010: two restrictions, progress, evidence, rework, takeover, release and scoring")

    sql(f"UPDATE m3_repair_order SET phase_started_at=NOW()-INTERVAL 2 HOUR,deadline_at=NOW()-INTERVAL 1 HOUR WHERE id={two}")
    wait_for(lambda: sql(f"SELECT COUNT(*) FROM m3_repair_escalation WHERE order_id={two}"), lambda count: count == "1")
    time.sleep(1.3)
    assert sql(f"SELECT COUNT(*) FROM m3_repair_escalation WHERE order_id={two}") == "1"
    three = request(api, root, token=student, post=True, payload={**report, "requestId": "integration-cancel",
                                                                "attachmentIds": []})["id"]
    action(three, "cancel", other, {"reason": "他人"}, expected=(403,))
    action(three, "cancel", student, {"reason": "误报"})
    assert order(three, "CANCELLED")["status"] == "CANCELLED"
    audits = wait_for(lambda: request(api, f"/api/v1/audit-logs?sourceModule=M3&businessId={one}", token=ops)["items"],
                      lambda rows: {"ASSIGN", "REWORK", "ACCEPT", "EVALUATE"} <= {row["action"] for row in rows})
    assert not any("15500000000" in str(row) for row in audits)
    request(api, "/api/v1/audit-logs", token=student, expected=(403,))
    assert request(api, "/api/v1/audit-logs?createdFrom=2024-01-01T00%3A00%3A00Z", token=ops)["total"] >= len(audits)
    print("PASS M3-005/009/011 and D-A-002: escalation dedupe, cancellation, outbox audit and query filters")

    event = {"sourceModule": "M3", "requestKey": "integration-internal-notification", "businessType": "REPAIR_ORDER",
             "businessId": str(one), "roomId": 801, "receiverIds": [101, 105],
             "notificationType": "ACCEPT", "content": "联调消息"}
    endpoint = "/internal/v1/notifications"
    request(api, endpoint, post=True, payload=event, expected=(401,))
    request(api, endpoint, post=True, internal=internal, payload={**event, "sourceModule": "M1"}, expected=(403,))
    def send_same_event(_):
        return request(api, endpoint, post=True, internal=internal, payload=event, expected=(202,))
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        results = list(pool.map(send_same_event, range(4)))
    assert all(result == results[0] for result in results) and len(results[0]["notificationIds"]) == 2
    request(api, endpoint, post=True, internal=internal, payload={**event, "receiverIds": [106]}, expected=(409,))
    audit = {"sourceModule": "M3", "requestKey": "integration-internal-audit", "businessType": "REPAIR_ORDER",
             "businessId": str(one), "roomId": 801, "operatorId": 105, "action": "CHECK", "result": "SUCCESS",
             "occurredAt": "2026-12-15T13:00:00+08:00"}
    endpoint = "/internal/v1/audit-logs"
    result = request(api, endpoint, post=True, internal=internal, payload=audit, expected=(201,))
    assert request(api, endpoint, post=True, internal=internal, payload=audit, expected=(200,)) == result
    request(api, endpoint, post=True, internal=internal, payload={**audit, "action": "UPDATE"}, expected=(409,))
    print("PASS D-N-001/D-A-001: internal credentials, source ownership, durable receipts and conflicts")


def launch():
    if not APP.is_file() or not NODE.is_file():
        raise SystemExit("Build the backend and install frontend dependencies before running the smoke test")
    java_settings = subprocess.run(["java", "-XshowSettings:properties", "-version"],
                                   capture_output=True, check=True, text=True, errors="replace")
    java_home = next(line.split("=", 1)[1].strip() for line in java_settings.stderr.splitlines()
                     if line.strip().startswith("java.home ="))
    java = Path(java_home) / "bin" / ("java.exe" if os.name == "nt" else "java")
    port = free_port()
    mailbox = TestMailbox()
    threading.Thread(target=asyncore.loop, kwargs={"timeout": 0.1}, daemon=True).start()
    smtp_port = mailbox.socket.getsockname()[1]
    internal = secrets.token_hex(32)

    with tempfile.TemporaryDirectory(prefix="campus-m3-smoke-", ignore_cleanup_errors=True) as temp:
        path = Path(temp)
        def sql(statement):
            proc = subprocess.run([MYSQL_BIN / "mysql.exe", "--no-defaults", "--skip-password", "--host=127.0.0.1",
                                   f"--port={port}", "--user=root", "--default-character-set=utf8mb4", "-N", "-B"],
                                  input=statement.encode(), capture_output=True, check=True, timeout=10)
            return proc.stdout.decode().strip()

        def schema(statement):
            return sql("USE campus_m3_smoke;\n" + statement)

        subprocess.run([MYSQL_BIN / "mysqld.exe", "--no-defaults", f"--datadir={path}", "--initialize-insecure"],
                              capture_output=True, timeout=30, check=True)
        workers = []
        logs = []
        try:
            def spawn(name, args, **kwargs):
                log = (path / (name + ".log")).open("wb")
                logs.append(log)
                process = subprocess.Popen(args, stdout=log, stderr=subprocess.STDOUT, **kwargs)
                workers.append(process)
                return process

            spawn("mysql", [MYSQL_BIN / "mysqld.exe", "--no-defaults", f"--datadir={path}", "--mysqlx=OFF",
                            "--bind-address=127.0.0.1", f"--port={port}", "--console"])
            wait_for(lambda: sql("SELECT VERSION();"))
            sql("CREATE DATABASE campus_m3_smoke CHARACTER SET utf8mb4;")
            for directory, prefix in [("migration", "V"), ("seed", "R")]:
                for script in sorted((ROOT / "database" / directory).glob(prefix + "*.sql")):
                    schema(script.read_text(encoding="utf-8"))
            schema("""
                INSERT INTO d_room(id,room_code,room_name,campus,room_type,capacity) VALUES
                    (801,'M3-A','联调自习室','测试校区','LIBRARY_STUDY',30),
                    (802,'M3-B','另一间测试室','测试校区','CLASSROOM',50);
                INSERT INTO d_seat(id,room_id,seat_no) VALUES(901,801,'001');
            """)
            app_env = {**os.environ, "SERVER_PORT": "8080", "SERVER_ADDRESS": "127.0.0.1", "DB_USERNAME": "root",
                       "DB_PASSWORD": "", "JWT_SECRET": secrets.token_hex(32),
                       "DB_URL": f"jdbc:mysql://127.0.0.1:{port}/campus_m3_smoke?sslMode=DISABLED&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai",
                       "SPRING_MAIL_HOST": "127.0.0.1", "SPRING_MAIL_PORT": str(smtp_port),
                       "NOTIFY_MAIL_FROM": "fixture@example.test", "D_INTERNAL_M3_TOKEN": internal,
                       "APP_REPAIR_ESCALATION_MS": "800", "APP_REPAIR_POLL_MS": "400", "APP_MAIL_POLL_MS": "400",
                       "M3_ATTACHMENT_DIR": str(path / "attachments")}
            spawn("backend", [str(java), "-jar", str(APP)], cwd=ROOT, env=app_env)
            api = "http://127.0.0.1:8080"
            wait_for(lambda: request(api, "/actuator/health", expected=(200, 503)), lambda r: r.get("status") == "UP")
            front = free_port()
            spawn("frontend", ["node", str(NODE), "--host", "127.0.0.1", "--port", str(front), "--strictPort"],
                  cwd=ROOT / "frontend", env={**os.environ, "VITE_USE_MOCK": "false", "NODE_OPTIONS": "--dns-result-order=ipv4first"})
            base = f"http://127.0.0.1:{front}"
            wait_for(lambda: request(base, "/api/v1/health"))
            assert b'<div id="app">' in request(base, "/repairs/new")
            print("PASS Spring Boot health and live Vite API proxy")
            repair_flow(api, schema, mailbox, internal)
        except BaseException as error:
            if isinstance(error, subprocess.CalledProcessError) and error.stderr:
                print(error.stderr.decode(errors="replace"))
            for name in ("backend", "frontend", "mysql"):
                log = path / (name + ".log")
                if log.exists():
                    print("\n".join(log.read_text(encoding="utf-8", errors="replace").splitlines()[-40:]))
            raise
        finally:
            mailbox.close()
            for child in reversed(workers):
                if child.poll() is None:
                    child.terminate()
                    child.wait(timeout=10)
            for log in logs:
                log.close()


if __name__ == "__main__":
    sys.stdout.reconfigure(errors="backslashreplace")
    sys.stderr.reconfigure(errors="backslashreplace")
    launch()
