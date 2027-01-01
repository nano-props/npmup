package npmup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import niui.App;
import niui.Cmd;
import niui.Input;
import niui.Ui;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

@EnabledOnOs(value = OS.MAC, disabledReason = "Niui decodes package logos with macOS native libraries")
final class PackageUpdatesTest {
    @Test
    void refreshingTheQueueDoesNotCarryASelectionToANewTargetVersion() {
        var first = update("changed", "1.1.0", Version.UpdateKind.MINOR);
        var replacement = update("changed", "2.0.0", Version.UpdateKind.MAJOR);
        var unchanged = update("unchanged", "1.0.1", Version.UpdateKind.PATCH);
        var requests = new ArrayList<List<GlobalPackage>>();
        var messages = new Messages(Settings.Language.ENGLISH);
        var updates = new PackageUpdates(messages, new PackageMenus(messages), (_, items) -> requests.add(items), (_, _) -> {});
        updates.reconcile(List.of(first, unchanged), false);
        updates.reconcile(List.of(replacement, unchanged), true);

        var ui = new Ui(new FixedFonts());
        var palette = AppPalette.LIGHT;
        App app = frame -> {
            frame.theme(palette.theme());
            updates.show(frame, palette, List.of(replacement, unchanged), 400, false);
        };
        assertTrue(ui.build(app, new Input(), 760, 520));
        click(ui, app, find(ui, messages.get("selection.upgrade")));
        assertEquals(List.of(List.of(unchanged)), requests);
    }

    @Test
    void updateAllAndConfirmationUseOnlyCandidatesInTheFilteredList() {
        var minor = update("visible-minor", "1.1.0", Version.UpdateKind.MINOR);
        var major = update("visible-major", "2.0.0", Version.UpdateKind.MAJOR);
        var hidden = update("hidden-patch", "1.0.1", Version.UpdateKind.PATCH);
        var installed = GlobalPackage.installed(PackageManager.NPM, "current", "1.0.0", false);
        var requests = new ArrayList<List<GlobalPackage>>();
        var messages = new Messages(Settings.Language.ENGLISH);
        var updates = new PackageUpdates(messages, new PackageMenus(messages), (_, items) -> requests.add(items), (_, _) -> {});
        updates.reconcile(List.of(minor, major, hidden, installed), false);

        var ui = new Ui(new FixedFonts());
        ui.reducedMotion(true);
        var palette = AppPalette.LIGHT;
        App app = frame -> {
            frame.theme(palette.theme());
            updates.show(frame, palette, List.of(minor, major, installed), 400, false);
        };
        assertTrue(ui.build(app, new Input(), 760, 520));
        var apply = messages.get("selection.upgrade");
        click(ui, app, find(ui, apply));
        assertEquals(List.of(List.of(minor)), requests);

        var heading = find(ui, messages.get("column.package"));
        click(ui, app, heading.x() - 24, heading.y() + heading.h() / 2);
        click(ui, app, find(ui, apply));
        assertEquals(List.of(List.of(minor), List.of(minor, major)), requests);
    }

    private static GlobalPackage update(String name, String version, Version.UpdateKind kind) {
        return GlobalPackage.installed(PackageManager.NPM, name, "1.0.0", false).checked(version, kind);
    }

    private static Cmd.Text find(Ui ui, String label) {
        for (var command : ui.commands()) {
            while (command instanceof Cmd.Clipped clip) command = clip.content();
            if (command instanceof Cmd.Text text && text.text().equals(label)) return text;
        }
        throw new AssertionError("Missing control: " + label);
    }

    private static void click(Ui ui, App app, Cmd.Text text) {
        click(ui, app, text.x() + text.w() / 2, text.y() + text.h() / 2);
    }

    private static void click(Ui ui, App app, float x, float y) {
        var input = new Input();
        input.mouseX = x;
        input.mouseY = y;
        input.down = input.pressed = true;
        assertTrue(ui.build(app, input, 760, 520));
        input.down = input.pressed = false;
        input.released = true;
        assertTrue(ui.build(app, input, 760, 520));
        assertTrue(ui.build(app, new Input(), 760, 520));
    }
}
