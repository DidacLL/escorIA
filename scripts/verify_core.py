"""Run the Core and Java clients as separate processes using ordinary Java classes."""
import os
import pathlib
import socket
import subprocess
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
    public record Input(String text) {}
    public record Output(String text) {}
    public static class Foo extends Operation<Input,Output> {
        final String prefix;
        Foo(String prefix) { this.prefix=prefix; }
        public Output execute(Input input) { return new Output(prefix+input.text()); }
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
            Object direct=core.execution(core.execute("foo",new Input("direct"))).join();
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
                Response response=client.request(new Request("execute",args[2],null,new Example.Input(args[3])));
                if (!response.success()) throw new AssertionError(response);
                System.out.println(response.value());
            }
            case "execution" -> {
                Response response=client.request(new Request("execution",null,args[2],null));
                if (!response.success()) throw new AssertionError(response);
                Execution execution=client.convert(response.value(),Execution.class);
                if (execution.state().equals("completed")) {
                    Example.Output output=client.convert(execution.result(),Example.Output.class);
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
        assert client("execution", second) == "hello second"
        assert client("execution", first) == "running"
        for execution, expected in ((second, "hello second"), (first, "hello first")):
            for _ in range(50):
                result = client("execution", execution)
                if result != "running": break
                time.sleep(.05)
            assert result == expected, (result, expected)
        print("PASS: independent Java processes, Java records, direct composition, concurrent work and reconnection")
    finally:
        process.terminate()
        process.wait(timeout=10)
