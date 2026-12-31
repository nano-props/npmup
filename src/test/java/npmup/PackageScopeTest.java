package npmup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import niui.App;
import niui.Input;
import niui.Ui;
import org.junit.jupiter.api.Test;

final class PackageScopeTest {
    @Test
    void managerDropdownFiltersSameNamedPackagesAndFallsBackWhenAManagerDisappears() {
        var scope = new PackageScope();
        var messages = new Messages(Settings.Language.ENGLISH);
        var npm = GlobalPackage.installed(PackageManager.NPM, "tool", "1.0.0", false);
        var bun = GlobalPackage.installed(PackageManager.BUN, "tool", "1.0.0", false);
        var inventory = List.of(npm, bun);
        scope.refresh(List.of(PackageManager.NPM, PackageManager.BUN), messages);
        assertEquals(inventory, scope.packages(inventory));

        var ui = new Ui(new FixedFonts());
        ui.reducedMotion(true);
        App app = frame -> frame.column().width(scope.width(frame)).children(() -> scope.show(frame));
        assertTrue(ui.build(app, new Input(), 440, 300));
        key(ui, app, Input.Key.TAB);
        key(ui, app, Input.Key.ENTER);
        key(ui, app, Input.Key.DOWN);
        key(ui, app, Input.Key.DOWN);
        key(ui, app, Input.Key.ENTER);
        assertEquals(List.of(bun), scope.packages(inventory));

        scope.refresh(List.of(PackageManager.BUN), new Messages(Settings.Language.CHINESE));
        assertEquals(List.of(bun), scope.packages(inventory));
        scope.refresh(List.of(PackageManager.NPM), messages);
        assertEquals(inventory, scope.packages(inventory));
    }

    private static void key(Ui ui, App app, Input.Key key) {
        var input = new Input();
        input.key = key;
        assertTrue(ui.build(app, input, 440, 300));
    }
}
