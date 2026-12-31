package npmup;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.PropertyResourceBundle;
import java.util.ResourceBundle;
import org.jspecify.annotations.Nullable;

/// Formats text using the language chosen in the application.
final class Messages {
    private final Locale locale;
    private final ResourceBundle bundle;

    Messages(Settings.Language language) {
        this.locale = Locale.forLanguageTag(language.tag);
        var resource = language == Settings.Language.ENGLISH ? "strings.properties" : "strings_" + language.tag + ".properties";
        try (var input = Objects.requireNonNull(Messages.class.getResourceAsStream(resource), resource)) {
            this.bundle = new PropertyResourceBundle(input);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not load " + resource, e);
        }
    }

    String get(String key, @Nullable Object... values) {
        var text = this.bundle.getString(key);
        return values.length == 0 ? text : new MessageFormat(text, this.locale).format(values);
    }
}
