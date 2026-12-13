"""Exercise the resident Core through separate TCP client processes on Windows or Unix."""
import json, os, pathlib, socket, subprocess, sys, tempfile, time

root = pathlib.Path(__file__).resolve().parents[1]
repo = pathlib.Path.home() / ".m2" / "repository" / "com" / "fasterxml" / "jackson" / "core"
jars = [next((repo / name / "2.19.4").glob("*.jar")) for name in ("jackson-databind", "jackson-core", "jackson-annotations")]
time_jar = next((repo.parent / "datatype/jackson-datatype-jsr310/2.19.4").glob("*.jar"))
classpath = os.pathsep.join(map(str, [root / "core/target/classes", root / "local-protocol/target/classes", *jars, time_jar]))
client = """import json,socket,sys
with socket.create_connection(('127.0.0.1',int(sys.argv[1])),timeout=5) as s:
 s.sendall((sys.argv[2]+'\\n').encode()); f=s.makefile('r',encoding='utf-8'); print(f.readline())
"""
def request(port, action, **kwargs):
    payload = dict(action=action, **kwargs)
    result = subprocess.run([sys.executable, "-c", client, str(port), json.dumps(payload)], capture_output=True, text=True, check=True, timeout=10)
    response = json.loads(result.stdout)
    assert response["ok"], response
    return response["data"]
def wait_for(fn):
    for _ in range(100):
        value = fn()
        if value: return value
        time.sleep(.05)
    raise AssertionError("timed out")
def launch(data,port):
    process = subprocess.Popen(["java", "-cp", classpath, "org.escoria.core.Main", str(data), str(port)], stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    line = process.stdout.readline()
    assert "listening" in line, (line, process.stderr.read())
    return process
with tempfile.TemporaryDirectory(prefix="escoria-core-") as temp:
    data = pathlib.Path(temp); routines=data/"routines"; routines.mkdir()
    (routines/"Ask.java").write_text("""import org.escoria.core.*;
public class Ask extends Operation<String,String> {
 public String execute(String input) { return new FooOperation().execute(input) + ":" + Owner.ask(input); }
} """, encoding="utf-8")
    (routines/"Records.java").write_text("""import org.escoria.core.*;
public class Records extends Operation<Records.Input,Records.Output> {
 public record Input(String name, int count) {}
 public record Output(String message) {}
 public Output execute(Input in) { return new Output(in.name().repeat(in.count())); }
} """, encoding="utf-8")
    (routines/"Fail.java").write_text("""import org.escoria.core.*;
public class Fail extends Operation<String,String> {
 public String execute(String in) { throw new IllegalStateException("test failure"); }
} """, encoding="utf-8")
    (routines/"Generic.java").write_text("""import org.escoria.core.*;
class Parent<T> extends Operation<T,String> {
 public String execute(T value) { return value.getClass().getName() + ":" + value; }
}
public class Generic extends Parent<Integer> {}""", encoding="utf-8")
    (routines/"Time.java").write_text("""import org.escoria.core.*;
public class Time extends Operation<java.time.Instant,java.time.Instant> {
 public java.time.Instant execute(java.time.Instant value) { return value.plusSeconds(1); }
}""", encoding="utf-8")
    version = routines/"Version.java"
    version.write_text("""import org.escoria.core.*;
public class Version extends Operation<String,String> {
 public String execute(String value) { return "before"; }
}""", encoding="utf-8")
    collision = routines/"org/escoria/core/FooOperation.java"
    collision.parent.mkdir(parents=True)
    collision.write_text("""package org.escoria.core;
public class FooOperation extends Operation<String,String> {
 public String execute(String value) { return value; }
}""", encoding="utf-8")
    (routines/"Bad.java").write_text("public class Bad { broken }",encoding="utf-8")
    with socket.socket() as s:
        s.bind(("127.0.0.1",0)); port=s.getsockname()[1]
    proc=launch(data,port)
    try:
        assert "ERROR" in (data/"routine-diagnostics.txt").read_text(encoding="utf-8")
        assert "Ask" in {x["id"] for x in request(port,"operations")}
        run=request(port,"execute",operation="Version",value="x")
        done=wait_for(lambda: (e if (e:=request(port,"execution",execution=run))["status"]=="completed" else None))
        assert done["result"] == "before", done
        assert "Cannot register" in (data/"routine-diagnostics.txt").read_text(encoding="utf-8")
    finally: proc.terminate(); proc.wait(timeout=10)
    (routines/"Bad.java").unlink()
    version.write_text(version.read_text(encoding="utf-8").replace("before", "after"), encoding="utf-8")
    proc=launch(data,port)
    try:
        ops=request(port,"operations"); assert {x["id"] for x in ops} >= {"Ask","org.escoria.core.FooOperation"}, ops
        run=request(port,"execute",operation="Version",value="x")
        done=wait_for(lambda: (e if (e:=request(port,"execution",execution=run))["status"]=="completed" else None))
        assert done["result"] == "after", done
        generic=next(op for op in ops if op["id"] == "Generic")
        assert generic["inputType"] == "java.lang.Integer", generic
        run=request(port,"execute",operation="Generic",value=42)
        done=wait_for(lambda: (e if (e:=request(port,"execution",execution=run))["status"]=="completed" else None))
        assert done["result"] == "java.lang.Integer:42", done
        run=request(port,"execute",operation="Time",value="2026-12-13T00:00:00Z")
        done=wait_for(lambda: (e if (e:=request(port,"execution",execution=run))["status"]=="completed" else None))
        assert done["result"] == "2026-12-13T00:00:01Z", done
        client_java = data/"ClientProbe.java"
        client_java.write_text("""import org.escoria.protocol.*;
public class ClientProbe { public static void main(String[] args) throws Exception {
 var r = new CoreClient(Integer.parseInt(args[0])).request(new LocalProtocol.Request("operations",null,null,null,null));
 if (!r.ok() || r.data().size() < 3) throw new AssertionError(r);
}}""",encoding="utf-8")
        subprocess.run(["javac", "-cp", classpath, str(client_java)], check=True)
        subprocess.run(["java", "-cp", classpath+os.pathsep+str(data), "ClientProbe", str(port)], check=True)
        rec=request(port,"execute",operation="Records",value={"name":"ab","count":2})
        result=wait_for(lambda: (e if (e:=request(port,"execution",execution=rec))["status"]=="completed" else None))
        assert result["result"] == {"message":"abab"}, result
        failed=request(port,"execute",operation="Fail",value="x")
        failure=wait_for(lambda: (e if (e:=request(port,"execution",execution=failed))["status"]=="failed" else None))
        assert "test failure" in failure["error"], failure
        one=request(port,"execute",operation="Ask",value="one")
        two=request(port,"execute",operation="Ask",value="two")
        questions=wait_for(lambda: (q if len(q:=request(port,"questions"))==2 else None))
        foo=request(port,"execute",operation="org.escoria.core.FooOperation",value="other")
        done=wait_for(lambda: (e if (e:=request(port,"execution",execution=foo))["status"]=="completed" else None))
        assert done["result"] == "Foo: other", done
        for q in reversed(questions): request(port,"answer",question=q["id"],value="answer-"+q["prompt"])
        for run,expected in [(one,"Foo: one:answer-one"),(two,"Foo: two:answer-two")]:
            done=wait_for(lambda: (e if (e:=request(port,"execution",execution=run))["status"]=="completed" else None))
            assert done["result"]==expected, done
        assert not request(port,"questions")
        print("PASS: independent clients, reconnect, concurrent questions, composition, records, generics, Java time, failures, Java CoreClient, startup isolation, restart, diagnostics and results")
    finally: proc.terminate(); proc.wait(timeout=10)
    assert "completed" in (data/"core.log").read_text()
    print("PASS: execution log persists after Core termination")
