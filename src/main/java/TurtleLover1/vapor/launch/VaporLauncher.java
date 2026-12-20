package TurtleLover1.vapor.launch;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class VaporLauncher {
    private static final String RUNTIME = "/META-INF/vapor-runtime/";
    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");
    private static final String JAVA = WINDOWS ? "java.exe" : "java";

    private VaporLauncher() {}

    public static void main(String[] arguments) {
        try {
            System.exit(run(arguments));
        } catch (IOException | InterruptedException | URISyntaxException failure) {
            System.err.println("Vapor could not start: " + failure.getMessage());
            if (failure instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            System.exit(1);
        }
    }

    private static int run(String[] arguments) throws IOException, InterruptedException, URISyntaxException {
        Path java = java8();
        Path self = Paths.get(VaporLauncher.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path directory = Files.createTempDirectory("vapor-runtime-");
        directory.toFile().deleteOnExit();
        List<String> classpath = new ArrayList<>();
        classpath.add(self.toString());

        try (BufferedReader entries = new BufferedReader(new InputStreamReader(
                resource("classpath.txt"), StandardCharsets.UTF_8))) {
            for (String name; (name = entries.readLine()) != null;) {
                if (name.isEmpty()) {
                    continue;
                }
                Path target = directory.resolve(Paths.get(name).getFileName());
                target.toFile().deleteOnExit();
                try (InputStream input = resource(name)) {
                    Files.copy(input, target);
                }
                classpath.add(target.toString());
            }
        }

        List<String> command = new ArrayList<>();
        command.add(java.toString());
        for (String option : ManagementFactory.getRuntimeMXBean().getInputArguments()) {
            if (option.startsWith("-Xmx") || option.startsWith("-Xms")
                    || option.startsWith("-Xss") || option.startsWith("-D")) {
                command.add(option);
            }
        }
        command.add("-cp");
        command.add(String.join(File.pathSeparator, classpath));
        command.add("cpw.mods.fml.relauncher.ServerLaunchWrapper");
        command.addAll(Arrays.asList(arguments));

        Process server = new ProcessBuilder(command).inheritIO().start();
        try {
            return server.waitFor();
        } catch (InterruptedException interrupted) {
            server.destroy();
            throw interrupted;
        }
    }

    private static InputStream resource(String name) throws IOException {
        InputStream input = VaporLauncher.class.getResourceAsStream(RUNTIME + name);
        if (input == null) {
            throw new IOException("The jar is missing its embedded runtime entry " + name + ".");
        }
        return input;
    }

    private static Path java8() throws IOException {
        if ("1.8".equals(System.getProperty("java.specification.version"))) {
            return Paths.get(System.getProperty("java.home"), "bin", JAVA);
        }

        for (String variable : Arrays.asList("VAPOR_JAVA8_HOME", "JAVA8_HOME", "JAVA_HOME")) {
            String value = System.getenv(variable);
            if (value != null && !value.isEmpty()) {
                Path home = Paths.get(value);
                if (isJava8(home)) {
                    return home.resolve("bin").resolve(JAVA);
                }
            }
        }

        List<Path> installRoots = new ArrayList<>();
        if (WINDOWS) {
            for (String variable : Arrays.asList("ProgramFiles", "ProgramFiles(x86)")) {
                String value = System.getenv(variable);
                if (value != null) {
                    for (String vendor : Arrays.asList("Eclipse Adoptium", "Java", "Microsoft",
                            "Amazon Corretto", "Zulu", "BellSoft")) {
                        installRoots.add(Paths.get(value, vendor));
                    }
                }
            }
        } else {
            installRoots.add(Paths.get("/usr/lib/jvm"));
            installRoots.add(Paths.get("/Library/Java/JavaVirtualMachines"));
        }

        for (Path root : installRoots) {
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (Stream<Path> entries = Files.list(root)) {
                List<Path> homes = entries.sorted(Comparator.reverseOrder()).collect(Collectors.toList());
                for (Path home : homes) {
                    Path candidate = home.toString().toLowerCase(Locale.ROOT).endsWith(".jdk")
                            ? home.resolve("Contents").resolve("Home") : home;
                    if (isJava8(candidate)) {
                        return candidate.resolve("bin").resolve(JAVA);
                    }
                }
            }
        }
        throw new IOException("Forge 1.7.10 requires Java 8. Run with Java 8 or set VAPOR_JAVA8_HOME to its installation.");
    }

    private static boolean isJava8(Path home) {
        Path release = home.resolve("release");
        if (!Files.isRegularFile(home.resolve("bin").resolve(JAVA)) || !Files.isRegularFile(release)) {
            return false;
        }
        try (Stream<String> lines = Files.lines(release, StandardCharsets.UTF_8)) {
            return lines.anyMatch(line -> line.startsWith("JAVA_VERSION=\"1.8.") || line.startsWith("JAVA_VERSION=\"8."));
        } catch (IOException exception) {
            return false;
        }
    }
}
