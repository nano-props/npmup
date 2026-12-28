package npmup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import niui.Niui.Appearance;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class SettingsTest {
    @TempDir Path home;

    @Test
    void createsApplicationSupportAndSavesStableJson() throws Exception {
        var path = Settings.path(this.home);
        var settings = new Settings(Appearance.DARK, Settings.Language.JAPANESE);
        settings.save(path);
        assertEquals(this.home.resolve("Library/Application Support/npmup/settings.json"), path);
        assertEquals(settings, Settings.load(path));
        assertTrue(Files.readString(path).contains("\"language\": \"ja\""));

        var next = new Settings(Appearance.LIGHT, Settings.Language.KOREAN);
        next.save(path);
        assertEquals(next, Settings.load(path));
        try (var siblings = Files.list(path.getParent())) {
            assertEquals(1, siblings.count());
        }
    }

    @Test
    void defaultsMissingAndInvalidValuesIndependently() throws Exception {
        var path = Settings.path(this.home);
        var defaults = Settings.load(path);
        assertEquals(Appearance.SYSTEM, defaults.appearance());
        assertEquals(Settings.Language.system(), defaults.language());

        Files.createDirectories(path.getParent());
        Files.writeString(path, "{");
        assertEquals(defaults, Settings.load(path));
        Files.writeString(path, """
                {"appearance":"dark","language":"xx"}
                """);
        assertEquals(new Settings(Appearance.DARK, defaults.language()), Settings.load(path));
        Files.writeString(path, """
                {"appearance":false,"language":"zh"}
                """);
        assertEquals(new Settings(Appearance.SYSTEM, Settings.Language.CHINESE), Settings.load(path));
    }
}
