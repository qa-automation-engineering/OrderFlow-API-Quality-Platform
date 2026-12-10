import com.sun.source.util.JavacTask;
import javax.tools.*;
import java.nio.file.*;
import java.util.*;
/** Parse Java 21 syntax without pretending unresolved dependencies were compiled. */
public class ParseJava {
    public static void main(String[] args) throws Exception {
        var root=Path.of(args[0]); List<Path> paths;
        try(var stream=Files.walk(root)){paths=stream.filter(p->Files.isRegularFile(p)&&p.toString().endsWith(".java")&&!p.toString().contains("/target/")&&!p.toString().contains("/.build/")).sorted().toList();}
        var compiler=ToolProvider.getSystemJavaCompiler();var diagnostics=new DiagnosticCollector<JavaFileObject>();
        try(var manager=compiler.getStandardFileManager(diagnostics,Locale.ROOT,java.nio.charset.StandardCharsets.UTF_8)){
            var task=(JavacTask)compiler.getTask(null,manager,diagnostics,List.of("--release","21","-proc:none"),null,manager.getJavaFileObjectsFromPaths(paths));
            task.parse().forEach(x->{});
        }
        var errors=diagnostics.getDiagnostics().stream().filter(d->d.getKind()==Diagnostic.Kind.ERROR).toList();errors.forEach(System.err::println);
        System.out.printf("Java syntax: %d source files, %d parse errors (NOT a dependency-resolved compilation)%n",paths.size(),errors.size());
        if(!errors.isEmpty())System.exit(1);
    }
}
