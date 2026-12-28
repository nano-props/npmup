package npmup;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/// Finds and runs commands with a fixed working directory and environment.
final class CommandLauncher {
    private final Path directory;
    private final Map<String, String> environment;
    private final List<Path> searchPath;

    CommandLauncher(Path directory, Map<String, String> environment) {
        this.directory = directory.toAbsolutePath();
        this.environment = Map.copyOf(environment);
        String path = this.environment.getOrDefault("PATH", "");
        this.searchPath = Arrays.stream(path.split(Pattern.quote(File.pathSeparator)))
                .filter(entry -> !entry.isBlank())
                .map(entry -> this.directory.resolve(entry))
                .toList();
    }

    Optional<Path> findExecutable(String name) {
        return this.searchPath.stream().map(entry -> entry.resolve(name))
                .filter(file -> Files.isRegularFile(file) && Files.isExecutable(file))
                .findFirst();
    }

    String run(Path executable, Duration timeout, String... arguments) throws IOException, InterruptedException {
        if (timeout.isZero() || timeout.isNegative()) throw new IllegalArgumentException("timeout must be positive");
        var command = new ArrayList<String>();
        command.add(executable.toString());
        command.addAll(List.of(arguments));
        var builder = new ProcessBuilder(command).directory(this.directory.toFile());
        builder.environment().clear();
        builder.environment().putAll(this.environment);

        try (var output = new OutputFiles()) {
            if (Thread.interrupted()) throw new InterruptedException();
            var process = builder.redirectOutput(output.stdout.toFile()).redirectError(output.stderr.toFile()).start();
            try {
                process.getOutputStream().close();
                if (!process.waitFor(timeout.toNanos(), TimeUnit.NANOSECONDS)) {
                    throw new IOException(executable.getFileName() + " timed out");
                }
                if (process.exitValue() != 0) {
                    String message = Files.readString(output.stderr).strip();
                    if (message.isEmpty()) message = Files.readString(output.stdout).strip();
                    if (message.isEmpty()) message = "No command output";
                    throw new IOException("%s exited with code %d: %s".formatted(executable.getFileName(), process.exitValue(),
                            message.substring(Math.max(0, message.length() - 1200))));
                }
                return Files.readString(output.stdout).strip();
            } finally {
                if (process.isAlive()) {
                    process.descendants().forEach(ProcessHandle::destroyForcibly);
                    process.destroyForcibly().waitFor(1, TimeUnit.SECONDS);
                }
            }
        }
    }

    // Redirecting both streams to disk avoids pipe backpressure from verbose commands.
    private static final class OutputFiles implements AutoCloseable {
        private final Path directory;
        private final Path stdout;
        private final Path stderr;

        private OutputFiles() throws IOException {
            this.directory = Files.createTempDirectory("npmup-");
            this.stdout = this.directory.resolve("stdout");
            this.stderr = this.directory.resolve("stderr");
        }

        @Override
        public void close() throws IOException {
            try {
                Files.deleteIfExists(this.stdout);
            } finally {
                try {
                    Files.deleteIfExists(this.stderr);
                } finally {
                    Files.delete(this.directory);
                }
            }
        }
    }
}
