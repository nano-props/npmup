package npmup;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/// Reads the login shell's exported environment for package discovery and execution.
final class DesktopEnvironment {
    private static final String BEGIN = "\0__npmup_environment__\0";
    private static final String END = "__npmup_environment_end__\0";
    private static final String PRINT_ENVIRONMENT =
            "/usr/bin/printf '\\000__npmup_environment__\\000'; "
                    + "/usr/bin/env -0 && /usr/bin/printf '__npmup_environment_end__\\000'";
    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private DesktopEnvironment() {}

    static Map<String, String> resolve(Path home, Map<String, String> inherited) throws InterruptedException {
        var environment = new HashMap<>(inherited);
        try {
            var shell = Path.of(inherited.getOrDefault("SHELL", "/bin/zsh"));
            if (shell.isAbsolute()) {
                var output = new CommandLauncher(home, inherited).run(shell, TIMEOUT, "-l", "-i", "-c", PRINT_ENVIRONMENT);
                var start = output.indexOf(BEGIN);
                var end = output.indexOf(END, start + BEGIN.length());
                if (start >= 0 && end >= 0) {
                    var snapshot = new HashMap<String, String>();
                    for (var entry : output.substring(start + BEGIN.length(), end).split("\0")) {
                        var separator = entry.indexOf('=');
                        if (separator > 0) snapshot.put(entry.substring(0, separator), entry.substring(separator + 1));
                    }
                    if (snapshot.containsKey("PATH")) environment = snapshot;
                }
            }
        } catch (IOException | IllegalArgumentException ignored) {
            // Shell startup can fail. Use the launch environment in that case.
        }
        environment.put("NO_COLOR", "1");
        environment.put("npm_config_update_notifier", "false");
        return Map.copyOf(environment);
    }
}
