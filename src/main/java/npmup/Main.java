package npmup;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

public final class Main {
    private Main() {}

    public static void main(String[] args) throws IOException {
        String version;
        try (var resource = Main.class.getResourceAsStream("VERSION")) {
            if (resource == null) throw new IOException("Missing npmup/VERSION");
            version = new String(resource.readAllBytes(), StandardCharsets.UTF_8).strip();
        }
        if (args.length == 1 && args[0].equals("--version")) {
            IO.println(version);
            return;
        }
        try (var window = new MainWindow(Path.of(System.getProperty("user.home")), version)) {
            window.run();
        }
    }
}
