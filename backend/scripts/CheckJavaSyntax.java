import javax.tools.*;

import com.sun.source.util.JavacTask;

import java.nio.file.*;
import java.util.*;

// Dependency-free parse check for restricted environments. Does not replace Maven compilation/tests.
class CheckJavaSyntax {
    public static void main(String[] args) throws Exception {
        var files = new ArrayList<java.io.File>();
        try (var paths = Files.walk(Path.of(args.length == 0 ? "src" : args[0]))) {
            paths.filter(p -> p.toString().endsWith(".java")).filter(p -> {
                try {
                    return Files.size(p) > 0;
                } catch (Exception e) {
                    return false;
                }
            }).forEach(p -> files.add(p.toFile()));
        }
        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var manager = compiler.getStandardFileManager(diagnostics, null,
                java.nio.charset.StandardCharsets.UTF_8)) {
            var task = (JavacTask) compiler.getTask(null, manager, diagnostics,
                    List.of("-proc:none", "--release", "21"), null, manager.getJavaFileObjectsFromFiles(files));
            task.parse();
            var errors = diagnostics.getDiagnostics().stream().filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                    .toList();
            errors.forEach(System.out::println);
            System.out.println(
                    "Parsed " + files.size() + " Java files; " + errors.size() + " syntax errors. Not a full compile.");
            if (!errors.isEmpty())
                System.exit(1);
        }
    }
}
