package npmup;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

public final class Main {
    private Main() {}

    public static void main(String[] args) throws IOException {
        var version = readVersion();
        if (args.length == 1 && args[0].equals("--version")) {
            IO.println(version);
            return;
        }
        launchDesktop(version);
    }

    private static String readVersion() throws IOException {
        try (var resource = Main.class.getResourceAsStream("VERSION")) {
            if (resource == null) throw new IOException("Missing npmup/VERSION");
            return new String(resource.readAllBytes(), StandardCharsets.UTF_8).strip();
        }
    }

    private static void launchDesktop(String version) {
        var home = Path.of(System.getProperty("user.home"));
        try (var window = new MainWindow(home, version)) {
            window.run();
        }
    }
}
