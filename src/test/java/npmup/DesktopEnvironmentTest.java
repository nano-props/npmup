package npmup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class DesktopEnvironmentTest {
    @TempDir Path home;

    @Test
    void usesTheSameShellEnvironmentForDiscoveryAndExecution() throws Exception {
        assumeTrue(Files.isExecutable(Path.of("/bin/zsh")), "Requires /bin/zsh");
        Files.writeString(this.home.resolve(".zshrc"), """
                printf 'startup banner\n'
                export PNPM_HOME="$ZDOTDIR/tools with spaces"
                export PATH="$PNPM_HOME:$PATH"
                export NPMUP_TEST='first=line
                second line'
                unset NPMUP_REMOVED
                """);
        var pnpm = TestCommands.script(this.home.resolve("tools with spaces/pnpm"), """
                printf '%s|%s' "$PNPM_HOME" "$NPMUP_TEST"
                """);

        var environment = DesktopEnvironment.resolve(this.home, Map.of(
                "SHELL", "/bin/zsh", "PATH", "/usr/bin:/bin", "ZDOTDIR", this.home.toString(), "NPMUP_REMOVED", "yes"));
        var launcher = new CommandLauncher(this.home, environment);
        assertEquals(pnpm, launcher.findExecutable("pnpm").orElseThrow());
        assertEquals(pnpm.getParent() + "|first=line\nsecond line", launcher.run(pnpm, Duration.ofSeconds(3)));
        assertFalse(environment.containsKey("NPMUP_REMOVED"));
    }

    @Test
    void keepsTheLaunchEnvironmentWhenShellFails() throws Exception {
        var shell = TestCommands.script(this.home.resolve("broken-shell"), "exit 2");
        var environment = DesktopEnvironment.resolve(this.home,
                Map.of("SHELL", shell.toString(), "PATH", "/inherited", "PNPM_HOME", "/pnpm"));
        assertEquals("/inherited", environment.get("PATH"));
        assertEquals("/pnpm", environment.get("PNPM_HOME"));
    }
}
