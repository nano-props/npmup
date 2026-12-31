package npmup;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

final class PathDisplayTest {
    private final Path home = Path.of("/Users/example");
    private final PathDisplay paths = new PathDisplay(this.home);

    @Test
    void abbreviatesOnlyTheCurrentHomeAndItsChildren() {
        assertEquals("~", this.paths.format(this.home));
        assertEquals("~/Library/Application Support", this.paths.format(this.home.resolve("Library/Application Support")));
        assertEquals("/Users/example-work/tool", this.paths.format(Path.of("/Users/example-work/tool")));
    }

    @Test
    void abbreviatesPathsInDiagnosticsWithoutChangingOtherPaths() {
        assertEquals("~/npm/tool: cannot move '~/npm/tool' to '/Users/example-work/tool' from ~\n"
                        + "See /Volumes/Backup/Users/example/npm/tool",
                this.paths.formatText("/Users/example/npm/tool: cannot move '/Users/example/npm/tool' to "
                        + "'/Users/example-work/tool' from /Users/example\n"
                        + "See /Volumes/Backup/Users/example/npm/tool"));
    }
}
