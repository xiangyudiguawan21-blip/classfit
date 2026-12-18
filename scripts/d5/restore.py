"""Isolated full backup + binlog recovery drill; never use a production database."""
import argparse
import json
import re
import subprocess
import sys
import time
import uuid
from pathlib import Path


def connection(tool, host, port, login):
    return [tool,"--login-path="+login,"--host="+host,"--port="+str(port)]


def mysql(endpoint, sql, database=None):
    cmd=connection("mysql",*endpoint)+["--batch","--skip-column-names","--execute="+sql]
    if database:
        cmd += ["--database="+database]
    return subprocess.check_output(cmd,text=True,stderr=subprocess.DEVNULL).strip()


def file_command(cmd, path):
    with path.open("wb") as output:
        subprocess.run(cmd,stdout=output,stderr=subprocess.DEVNULL,check=True)


def restore(endpoint, database, path):
    with path.open("rb") as data:
        subprocess.run(connection("mysql",*endpoint)+["--database="+database],
                       stdin=data,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,check=True)


def coordinates(endpoint):
    for sql in ("SHOW BINARY LOG STATUS","SHOW MASTER STATUS"):
        try:
            row=mysql(endpoint,sql).split("\t")
            if len(row)>=2:
                return row[0],int(row[1])
        except subprocess.CalledProcessError:
            continue
    raise RuntimeError("binary log not enabled")


def main():
    p=argparse.ArgumentParser(description=__doc__)
    for name in ("source","target"):
        p.add_argument("--"+name+"-host",required=True)
        p.add_argument("--"+name+"-port",type=int,required=True)
        p.add_argument("--"+name+"-login-path",required=True)
    p.add_argument("--database",required=True)
    p.add_argument("--output-dir",required=True,type=Path)
    p.add_argument("--confirm-isolated",action="store_true")
    a=p.parse_args()
    if not a.confirm_isolated or not re.fullmatch(r"classfit_d5_[A-Za-z0-9_]+",a.database):
        p.error("disposable classfit_d5_* database required")
    src=(a.source_host,a.source_port,a.source_login_path)
    dst=(a.target_host,a.target_port,a.target_login_path)
    if src[:2]==dst[:2]:
        p.error("source and restore target must be distinct MySQL instances")
    a.output_dir.mkdir(parents=True,exist_ok=False)
    result={"scenario":"full-plus-binlog","passed":False}
    try:
        if mysql(src,"SELECT @@server_uuid")==mysql(dst,"SELECT @@server_uuid"):
            raise RuntimeError("same MySQL instance")
        if mysql(dst,"SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name='"+a.database+"'")!="0":
            raise RuntimeError("restore database must not already exist")
        # Use synthetic fixtures only. Quiesce other test traffic before running this drill.
        marker="d5_"+uuid.uuid4().hex
        mysql(src,"CREATE TABLE IF NOT EXISTS d5_restore_marker (id VARCHAR(64) PRIMARY KEY, marker_us BIGINT NOT NULL)",a.database)
        dump=a.output_dir/"full.sql"
        file_command(connection("mysqldump",*src)+["--single-transaction","--source-data=2",
                      "--set-gtid-purged=OFF","--no-tablespaces",a.database],dump)
        with dump.open(encoding="utf-8",errors="replace") as stream:
            header="".join(next(stream,"") for _ in range(100))
        match=re.search(r"(?:SOURCE|MASTER)_LOG_FILE='([^']+)'.*?(?:SOURCE|MASTER)_LOG_POS=(\d+)",header)
        if not match:
            raise RuntimeError("dump did not include a binlog position")
        log,start=match.group(1),int(match.group(2))
        mysql(src,"INSERT INTO d5_restore_marker VALUES ('"+marker+"', CAST(UNIX_TIMESTAMP(UTC_TIMESTAMP(6))*1000000 AS UNSIGNED))",a.database)
        marker_us=int(mysql(src,"SELECT marker_us FROM d5_restore_marker WHERE id='"+marker+"'",a.database))
        stop_log,stop=coordinates(src)
        if stop_log!=log:
            raise RuntimeError("binlog rotated; repeat with a dedicated source")
        delta=a.output_dir/"delta.sql"
        file_command(connection("mysqlbinlog",*src)+["--read-from-remote-server","--database="+a.database,
                     "--start-position="+str(start),"--stop-position="+str(stop),log],delta)
        recovery_start=time.monotonic()
        mysql(dst,"CREATE DATABASE "+a.database+" CHARACTER SET utf8mb4")
        restore(dst,a.database,dump)
        if mysql(dst,"SELECT COUNT(*) FROM d5_restore_marker WHERE id='"+marker+"'",a.database)!="0":
            raise RuntimeError("incremental marker unexpectedly present in full backup")
        restore(dst,a.database,delta)
        recovered=int(mysql(dst,"SELECT marker_us FROM d5_restore_marker WHERE id='"+marker+"'",a.database))
        table_query = ("SELECT table_name FROM information_schema.tables WHERE table_schema='"
                       + a.database + "' AND table_type='BASE TABLE' ORDER BY table_name")
        source_names = mysql(src,table_query).splitlines()
        target_names = mysql(dst,table_query).splitlines()
        source_tables, target_tables = len(source_names), len(target_names)
        matching_rows = source_names == target_names
        mismatches = []
        for name in source_names:
            identifier = chr(96) + name.replace(chr(96),chr(96)*2) + chr(96)
            if name not in target_names or mysql(src,"SELECT COUNT(*) FROM "+identifier,a.database) != mysql(dst,"SELECT COUNT(*) FROM "+identifier,a.database):
                mismatches.append(name)
        matching_rows = matching_rows and not mismatches
        result.update({"rpo_seconds":max(0,(marker_us-recovered)/1e6),
                       "rto_seconds":round(time.monotonic()-recovery_start,3),
                       "checkpoint_marker_recovered":recovered==marker_us,
                       "source_table_count":source_tables,"target_table_count":target_tables,
                       "row_count_mismatches":mismatches,
                       "passed":recovered==marker_us and matching_rows,
                       "rpo_scope":"dedicated checkpoint marker; no production RPO claim"})
    except Exception as e:
        result["error_type"]=type(e).__name__
    (a.output_dir/"result.json").write_text(json.dumps(result,indent=2),encoding="utf-8")
    print(json.dumps(result))
    return 0 if result["passed"] else 1


if __name__=="__main__":
    sys.exit(main())
