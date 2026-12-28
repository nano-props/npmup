package npmup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

final class CommandLauncherTest {
    @TempDir Path directory;

    @Test
    void findsExecutableAndPassesArgumentsAsWritten() throws IOException, InterruptedException {
        var first = Files.createDirectory(this.directory.resolve("first"));
        Files.writeString(first.resolve("inspect"), "not executable");
        var bin = this.directory.resolve("tools with spaces");
        var inspect = TestCommands.script(bin.resolve("inspect"), """
                printf '%s|%s|%s|%s\n' "$PWD" "$NPMUP_TEST" "$1" "$2"
                printf 'diagnostic\n' >&2
                """);
        var path = first + File.pathSeparator + bin;
        var launcher = new CommandLauncher(this.directory, Map.of("PATH", path, "NPMUP_TEST", "test value"));

        assertEquals(inspect, launcher.findExecutable("inspect").orElseThrow());
        assertTrue(launcher.findExecutable("missing").isEmpty());
        var result = launcher.run(inspect, Duration.ofSeconds(4), "one argument", "$HOME; *");
        assertEquals(this.directory.toRealPath() + "|test value|one argument|$HOME; *", result);
    }

    @Test
    void reportsExitStatusWithStderrOrStdout() throws IOException {
        var launcher = new CommandLauncher(this.directory, Map.of());
        var failing = TestCommands.script(this.directory.resolve("fail"), """
                printf 'standard output\n'
                if [ "$1" = "stderr" ]; then printf 'diagnostic\n' >&2; fi
                exit 7
                """);

        for (var stream : new String[]{"stderr", "stdout"}) {
            var failure = assertThrows(IOException.class,
                    () -> launcher.run(failing, Duration.ofSeconds(4), stream));
            assertTrue(failure.getMessage().contains("7"));
            assertTrue(failure.getMessage().endsWith(stream.equals("stderr") ? "diagnostic" : "standard output"));
        }
    }

    @Test
    @Timeout(6)
    void stopsCommandThatExceedsTimeout() throws Exception {
        var launcher = new CommandLauncher(this.directory, Map.of());
        var waiting = TestCommands.script(this.directory.resolve("wait"), """
                printf '%s\n' "$$" > pid
                exec /bin/sleep 30
                """);

        var failure = assertThrows(IOException.class, () -> launcher.run(waiting, Duration.ofSeconds(1)));
        assertTrue(failure.getMessage().contains("timed out"));
        var pid = Long.parseLong(Files.readString(this.directory.resolve("pid")).strip());
        var process = ProcessHandle.of(pid);
        if (process.isPresent()) process.get().onExit().get(2, TimeUnit.SECONDS);
        assertTrue(ProcessHandle.of(pid).isEmpty());
    }
}
