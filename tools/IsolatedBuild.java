import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;

/** JDK 25 source launcher. Keep the original project and old JARs intact. */
class IsolatedBuild {
    static final Path ROOT = Path.of("").toAbsolutePath().normalize();
    static void writable(Path dir) throws IOException {
        Files.createDirectories(dir);
        if (!Files.isWritable(dir) || !dir.toFile().canWrite())
            throw new IOException("JDK reports directory read-only: " + dir);
        Files.delete(Files.createTempFile(dir, "write-probe-", ".tmp"));
    }
    static void copy(Path project, String name) throws IOException {
        try (var paths = Files.walk(ROOT.resolve(name))) {
            for (Path src : paths.toList()) {
                if (Files.isSymbolicLink(src)) throw new IOException("Unexpected symbolic link: " + src);
                Path dest = project.resolve(ROOT.relativize(src));
                if (Files.isDirectory(src)) Files.createDirectories(dest);
                else Files.copy(src, dest);
            }
        }
    }
    static Path gradle(Path project) throws IOException {
        Properties props = new Properties();
        try (var in = Files.newInputStream(project.resolve("gradle/wrapper/gradle-wrapper.properties"))) { props.load(in); }
        var matcher = Pattern.compile("gradle-([0-9.]+)-bin[.]zip$").matcher(props.getProperty("distributionUrl"));
        if (matcher.find()) {
            String name = "gradle-" + matcher.group(1);
            Path dist = Path.of(System.getProperty("user.home"), ".gradle", "wrapper", "dists", name + "-bin");
            if (Files.isDirectory(dist)) try (var dirs = Files.list(dist)) {
                var found = dirs.map(p -> p.resolve(name + "/bin/gradle.bat")).filter(Files::isRegularFile).findFirst();
                if (found.isPresent()) return found.get();
            }
        }
        return project.resolve("gradlew.bat");
    }
    public static void main(String[] args) throws Exception {
        String mode = args[0];
        if (!Set.of("check", "build", "compileJava", "runClient", "clientCheck", "prepareClientRun").contains(mode) || Runtime.version().feature() != 25)
            throw new IllegalArgumentException("Expected JDK 25 and a valid Gradle action");
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"));
        Path output = Files.createDirectories(ROOT.resolve("build/isolated/" + stamp));
        Path log = output.resolve("gradle.log");
        System.out.println("Log: " + log);
        try (var writer = new PrintStream(Files.newOutputStream(log), true, "UTF-8")) {
            try {
                Path base = Path.of(System.getenv("LOCALAPPDATA"), "ChessboardModGit-Build");
                Path home = base.resolve("gradle-home");
                writable(home);
                Path project = Files.createTempDirectory(base, "work-").resolve(ROOT.getFileName());
                writable(project);
                System.out.println("Workspace: " + project);
                writer.println("Workspace: " + project);
                for (String name : List.of("src", "gradle", "gradlew.bat", "gradle.properties", "settings.gradle", "build.gradle")) copy(project,name);
                Path bat = gradle(project);
                var cmd = new ArrayList<>(List.of("cmd.exe", "/d", "/c", "call", bat.toString()));
                if (mode.equals("check")) cmd.add("--version");
                else cmd.addAll(List.of(mode,"--no-configuration-cache","--no-daemon","--console=plain","--stacktrace","-Dorg.gradle.internal.http.connectionTimeout=30000","-Dorg.gradle.internal.http.socketTimeout=90000"));
                if (mode.equals("runClient") || mode.equals("clientCheck") || mode.equals("prepareClientRun")) {
                    if (mode.equals("clientCheck")) {
                        cmd.set(cmd.indexOf(mode), "runClient");
                        cmd.add("--dry-run");
                    }
                    cmd.add("-PchessboardRunDir=" + ROOT.resolve("run"));
                }
                var pb = new ProcessBuilder(cmd).directory(project.toFile()).redirectErrorStream(true);
                pb.environment().put("GRADLE_USER_HOME", home.toString());
                // Respect the caller's proxy settings instead of forcing Windows proxy discovery.
                writer.println(cmd);
                var proc = pb.start();
                try (var in = proc.inputReader(java.nio.charset.StandardCharsets.UTF_8)) {
                    for (String line; (line = in.readLine()) != null;) { writer.println(line); System.out.println(line); }
                }
                int rc = proc.waitFor();
                if (rc != 0) throw new IOException("Gradle exited with " + rc);
                if (mode.equals("build")) {
                    try (var jars = Files.newDirectoryStream(project.resolve("build/libs"), "*.jar")) {
                        int n=0;
                        for (Path jar : jars) { Files.copy(jar,output.resolve(jar.getFileName())); n++; }
                        if (n==0) throw new IOException("No new JAR");
                    }
                    System.out.println("New JARs: " + output);
                }
            } catch (Exception e) { e.printStackTrace(writer); throw e; }
        }
    }
}
