package npmup;

import java.nio.file.Path;
import java.util.regex.Pattern;

/// Abbreviates the current user's home directory in UI text.
final class PathDisplay {
    private final Path home;
    private final Pattern homeInText;

    PathDisplay(Path home) {
        this.home = home;
        this.homeInText = Pattern.compile("(^|[\\s'\"`(\\[=])" + Pattern.quote(home.toString())
                + "(?=/|$|[\\s'\"`):,\\]])");
    }

    String format(Path path) {
        if (path.equals(this.home)) return "~";
        if (path.startsWith(this.home)) return "~/" + path.subpath(this.home.getNameCount(), path.getNameCount());
        return path.toString();
    }

    String formatText(String text) {
        return this.homeInText.matcher(text).replaceAll("$1~");
    }
}
