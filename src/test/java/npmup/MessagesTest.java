package npmup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.junit.jupiter.api.Test;

final class MessagesTest {
    @Test
    void translationsCoverAllBaseKeysAndResolveByLanguage() throws Exception {
        var base = read("");
        var languages = Settings.Language.values();
        var labels = new String[] {"设置", "Settings", "設定", "설정"};
        for (var language : languages) {
            var translations = language == Settings.Language.ENGLISH ? base : read("_" + language.tag);
            assertEquals(base.keySet(), translations.keySet(), language.tag);
            var messages = new Messages(language);
            assertEquals(labels[language.ordinal()], messages.get("settings.title"));
            var result = messages.get("operation.result", 4, 1);
            assertFalse(result.contains("{"));
            assertTrue(result.contains("4") && result.contains("1"));
        }
    }

    private static Properties read(String suffix) throws Exception {
        var entries = new Properties();
        try (var stream = MessagesTest.class.getResourceAsStream("strings" + suffix + ".properties")) {
            entries.load(new java.io.InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        return entries;
    }
}
