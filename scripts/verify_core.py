"""Run the Core and Java clients as separate processes using ordinary Java classes."""
import json
import os
import pathlib
import socket
import subprocess
import sys
import tempfile
import time

root = pathlib.Path(__file__).resolve().parents[1]
repository = pathlib.Path.home() / ".m2/repository/com/fasterxml/jackson"
jars = [next((repository / "core" / name / "2.19.4").glob("*.jar"))
        for name in ("jackson-databind", "jackson-core", "jackson-annotations")]
jars.append(next((repository / "datatype/jackson-datatype-jsr310/2.19.4").glob("*.jar")))
classpath = os.pathsep.join(map(str, [root / "core/target/classes", root / "local-protocol/target/classes", *jars]))

with tempfile.TemporaryDirectory(prefix="escoria-core-") as temporary:
    directory = pathlib.Path(temporary)
    (directory / "Example.java").write_text("""import java.util.Map;
import org.escoria.core.*;
public class Example {
    public record Input(String text, java.util.List<Integer> numbers) {}
    public record Output(String text, java.util.List<Integer> numbers) {}
    public abstract static class Base<T> extends Operation<T,Output> {}
    public static class Foo extends Base<Input> {
        final String prefix;
        Foo(String prefix) { this.prefix=prefix; }
        public Output execute(Input input) { return new Output(prefix+input.text(),input.numbers()); }
    }
    public static class Routine extends Operation<Input,Output> {
        final Foo foo;
        Routine(Foo foo) { this.foo=foo; }
        public Output execute(Input input) {
            try { Thread.sleep(3000); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            return foo.execute(input);
        }
    }
    public static void main(String[] args) throws Exception {
        Foo foo=new Foo("hello ");
        try (Core core=new Core(Map.of("foo",foo,"routine",new Routine(foo)));
             CoreServer server=new CoreServer(core,Integer.parseInt(args[0]))) {
            Object direct=core.execution(core.execute("foo",new Input("direct",java.util.List.of(1,2)))).join();
            if (!(direct instanceof Output result) || !result.text().equals("hello direct")) throw new AssertionError(direct);
            System.out.println("ready "+server.port()); System.out.flush(); server.serve();
        }
    }
}""", encoding="utf-8")
    (directory / "Client.java").write_text("""import org.escoria.protocol.*;
import static org.escoria.protocol.LocalProtocol.*;
public class Client {
    public static void main(String[] args) throws Exception {
        CoreClient client=new CoreClient(Integer.parseInt(args[0]));
        switch (args[1]) {
            case "operations" -> {
                Response response=client.request(new Request("operations",null,null,null));
                if (!response.success() || !response.value().toString().contains("routine")) throw new AssertionError(response);
                System.out.println("available");
            }
            case "execute" -> {
                Response response=client.request(new Request("execute",args[2],null,new Example.Input(args[3],java.util.List.of(1,2))));
                if (!response.success()) throw new AssertionError(response);
                System.out.println(response.value());
            }
            case "execution" -> {
                Response response=client.request(new Request("execution",null,args[2],null));
                if (!response.success()) throw new AssertionError(response);
                Execution execution=client.convert(response.value(),Execution.class);
                if (!execution.operation().equals(args[3])) throw new AssertionError(execution);
                if (execution.state().equals("completed")) {
                    Example.Output output=client.convert(execution.result(),Example.Output.class);
                    if (!output.numbers().equals(java.util.List.of(1,2))) throw new AssertionError(output);
                    System.out.println(output.text());
                } else System.out.println(execution.state());
            }
        }
    }
}""", encoding="utf-8")
    subprocess.run(["javac", "-cp", classpath, str(directory / "Example.java"), str(directory / "Client.java")], check=True)
    process_classpath = classpath + os.pathsep + str(directory)
    with socket.socket() as available:
        available.bind(("127.0.0.1", 0))
        port = available.getsockname()[1]
    process = subprocess.Popen(["java", "-cp", process_classpath, "Example", str(port)],
                               stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    def client(*args):
        return subprocess.run(["java", "-cp", process_classpath, "Client", str(port), *args],
                              capture_output=True, text=True, timeout=10, check=True).stdout.strip()
    try:
        line = process.stdout.readline()
        if not line.startswith("ready "):
            raise AssertionError((line, process.stderr.read()))
        assert client("operations") == "available"
        first = client("execute", "routine", "first")
        second = client("execute", "foo", "second")
        assert client("execution", second, "foo") == "hello second"
        assert client("execution", first, "routine") == "running"
        for execution, operation, expected in ((second, "foo", "hello second"), (first, "routine", "hello first")):
            for _ in range(50):
                result = client("execution", execution, operation)
                if result != "running": break
                time.sleep(.05)
            assert result == expected, (result, expected)
        print("PASS: independent Java processes, Java records and collections, generic inheritance, direct composition, concurrent work and reconnection")
    finally:
        process.terminate()
        process.wait(timeout=10)

# Exercise the application's own entry point with a separately started client.
with socket.socket() as available:
    available.bind(("127.0.0.1", 0))
    port = available.getsockname()[1]
log_directory = tempfile.TemporaryDirectory(prefix="escoria-log-")
saved = pathlib.Path(log_directory.name) / "routines"
saved.mkdir()
(saved / "Saved.java").write_text("""import org.escoria.core.*;
public class Saved extends Operation<String,String> {
 private final FooOperation foo;
 public Saved(FooOperation foo) { this.foo = foo; }
 public String execute(String value) { return foo.execute(value); }
}""", encoding="utf-8")
process = subprocess.Popen(["java", "-cp", classpath, "org.escoria.core.Main", str(port)],
                           stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, cwd=log_directory.name)
client_code = """import socket,sys
with socket.create_connection(('127.0.0.1',int(sys.argv[1])),timeout=5) as s:
 s.sendall((sys.argv[2]+'\\n').encode()); print(s.makefile('r',encoding='utf-8').readline())
"""
def request(payload):
    result = subprocess.run([sys.executable, "-c", client_code, str(port), json.dumps(payload)],
                            capture_output=True, text=True, timeout=10, check=True)
    response = json.loads(result.stdout)
    assert response["success"], response
    return response["value"]
try:
    assert "Core listening" in process.stdout.readline()
    assert (saved / "Saved.class").exists(), "saved Java source was not compiled"
    runner = pathlib.Path(log_directory.name) / "Runner.java"
    runner.write_text("""import java.util.Map;
import org.escoria.core.*;
public class Runner { public static void main(String[] args) throws Exception {
 var saved = new Saved(new FooOperation());
 try (Core core = new Core(Map.of("saved", saved));
      CoreServer server = new CoreServer(core, Integer.parseInt(args[0]))) {
     System.out.println("ready"); System.out.flush(); server.serve();
 }
}}""", encoding="utf-8")
    saved_classpath = classpath + os.pathsep + str(saved)
    subprocess.run(["javac", "-cp", saved_classpath, str(runner)], check=True)
    with socket.socket() as available:
        available.bind(("127.0.0.1", 0))
        runner_port = available.getsockname()[1]
    runner_process = subprocess.Popen(["java", "-cp", saved_classpath + os.pathsep + log_directory.name,
                                       "Runner", str(runner_port)], cwd=log_directory.name,
                                      stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    def runner_request(payload):
        with socket.create_connection(("127.0.0.1", runner_port), timeout=5) as connection:
            connection.sendall((json.dumps(payload) + "\n").encode())
            response = json.loads(connection.makefile().readline())
            assert response["success"], response
            return response["value"]
    try:
        assert runner_process.stdout.readline().strip() == "ready"
        run = runner_request({"action":"execute", "operation":"saved", "input":"saved"})
        for _ in range(50):
            saved_result = runner_request({"action":"execution", "execution":run})
            if saved_result["state"] != "running": break
            time.sleep(.05)
        assert saved_result["result"] == "Hello saved", saved_result
    finally:
        runner_process.terminate()
        runner_process.wait(timeout=10)
    assert any(item["name"] == "foo" for item in request({"action":"operations"}))
    execution = request({"action":"execute", "operation":"foo", "input":"world"})
    for _ in range(50):
        result = request({"action":"execution", "execution":execution})
        if result["state"] != "running": break
        time.sleep(.05)
    assert result["result"] == "Hello world", result
    print("PASS: application entry point and independent client")
finally:
    process.terminate()
    process.wait(timeout=10)

assert "Foo executed" in (pathlib.Path(log_directory.name) / "escoria.log").read_text(encoding="utf-8")
(saved / "Broken.java").write_text("public class Broken { syntax error }", encoding="utf-8")
process = subprocess.Popen(["java", "-cp", classpath, "org.escoria.core.Main", str(port)],
                           stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, cwd=log_directory.name)
try:
    assert "Core listening" in process.stdout.readline()
finally:
    process.terminate()
    process.wait(timeout=10)
assert "error:" in (pathlib.Path(log_directory.name) / "escoria.log").read_text(encoding="utf-8")
assert (saved / "Broken.java").exists()
log_directory.cleanup()
print("PASS: startup compilation, ordinary Java construction and Core invocation, compiler output and persistent Operation log")
