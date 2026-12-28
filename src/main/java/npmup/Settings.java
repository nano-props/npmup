package npmup;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import niui.Niui.Appearance;

/// Persistent application preferences. The JSON keys use stable names and language tags.
record Settings(Appearance appearance, Language language) {
    enum Language {
        CHINESE("zh", "简体中文"), ENGLISH("en", "English"), JAPANESE("ja", "日本語"), KOREAN("ko", "한국어");

        final String tag, label;

        Language(String tag, String label) {
            this.tag = tag;
            this.label = label;
        }

        static Language system() { return fromTag(Locale.getDefault().getLanguage(), ENGLISH); }

        static Language fromTag(String tag, Language fallback) {
            for (var language : values()) if (language.tag.equals(tag)) return language;
            return fallback;
        }
    }

    static Path path(Path home) {
        return home.resolve("Library/Application Support/npmup/settings.json");
    }

    static Settings load(Path file) throws IOException {
        var defaults = new Settings(Appearance.SYSTEM, Language.system());
        if (Files.notExists(file)) return defaults;
        try {
            var data = JsonParser.parseString(Files.readString(file));
            if (!data.isJsonObject()) return defaults;
            var json = data.getAsJsonObject();
            var appearance = Appearance.SYSTEM;
            for (var choice : Appearance.values()) {
                if (choice.name().toLowerCase(Locale.ROOT).equals(value(json, "appearance"))) appearance = choice;
            }
            return new Settings(appearance, Language.fromTag(value(json, "language"), defaults.language()));
        } catch (JsonParseException e) {
            return defaults;
        }
    }

    void save(Path file) throws IOException {
        var json = new JsonObject();
        json.addProperty("appearance", this.appearance.name().toLowerCase(Locale.ROOT));
        json.addProperty("language", this.language.tag);
        Files.createDirectories(file.getParent());
        var temp = Files.createTempFile(file.getParent(), "settings-", ".json");
        try {
            Files.writeString(temp, new GsonBuilder().setPrettyPrinting().create().toJson(json) + "\n");
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static String value(JsonObject json, String key) {
        var entry = json.get(key);
        return entry != null && entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString()
                ? entry.getAsString() : "";
    }
}
