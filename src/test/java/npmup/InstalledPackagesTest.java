package npmup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import niui.App;
import niui.Cmd;
import niui.Input;
import niui.Ui;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

final class InstalledPackagesTest {
    private static final Path HOME = Path.of("/Users/example");

    @Test
    void npmPageSupportsScopedPackagesInstalledUnderAnAlias() {
        var pm2 = GlobalPackage.installed(PackageManager.NPM, "pm2", "1.0.0", false);
        var alias = GlobalPackage.installed(PackageManager.PNPM, "alias", "1.0.0", true)
                .withDetails(new GlobalPackage.Details(null, null, null, null, List.of(), "@scope/tool"));
        var unsupported = GlobalPackage.installed(PackageManager.BUN, "file:../tool", "1.0.0", true);

        assertEquals(URI.create("https://www.npmjs.com/package/pm2"), pm2.npmPage());
        assertEquals(URI.create("https://www.npmjs.com/package/@scope/tool"), alias.npmPage());
        assertNull(unsupported.npmPage());
    }

    @Test
    @EnabledOnOs(value = OS.MAC, disabledReason = "Niui decodes package logos with macOS native libraries")
    void groupsRowsByManagerThenSortsByName() {
        var messages = new Messages(Settings.Language.ENGLISH);
        var view = new InstalledPackages(messages, new PackageMenus(messages), new PathDisplay(HOME), (_, _) -> {}, _ -> {});
        var rows = List.of(
                GlobalPackage.installed(PackageManager.BUN, "a-bun", "1.0.0", false),
                GlobalPackage.installed(PackageManager.NPM, "z-npm", "1.0.0", false),
                GlobalPackage.installed(PackageManager.PNPM, "a-pnpm", "1.0.0", false),
                GlobalPackage.installed(PackageManager.NPM, "b-npm", "1.0.0", false));
        var ui = new Ui(new FixedFonts());
        var palette = AppPalette.LIGHT;
        assertTrue(ui.build(frame -> {
            frame.theme(palette.theme());
            view.show(frame, palette, rows, rows, 300, false);
        }, new Input(), 520, 480));

        var names = List.of("b-npm", "z-npm", "a-pnpm", "a-bun");
        var labels = ui.commands().stream().map(InstalledPackagesTest::textCommand)
                .filter(line -> line != null && line.x() < 230 && names.contains(line.text()))
                .sorted(Comparator.comparing(Cmd.Text::y)).map(Cmd.Text::text).toList();
        assertEquals(names, labels);
    }

    @Test
    @EnabledOnOs(value = OS.MAC, disabledReason = "Niui decodes package logos with macOS native libraries")
    void descriptionWrapsAndTheWholeRowRemainsInteractive() {
        var messages = new Messages(Settings.Language.ENGLISH);
        var view = new InstalledPackages(messages, new PackageMenus(messages), new PathDisplay(HOME), (_, _) -> {}, _ -> {});
        var first = GlobalPackage.installed(PackageManager.NPM, "first", "1.0.0", false);
        var second = GlobalPackage.installed(PackageManager.BUN, "second", "1.0.0", false)
                .withDetails(new GlobalPackage.Details(Path.of("/bun/node_modules/second"),
                        "A".repeat(50) + " END\nMiddle line\nLast line", null, null, List.of(), null));
        var third = GlobalPackage.installed(PackageManager.BUN, "third", "1.0.0", false);
        var packages = List.of(first, second, third);
        var palette = AppPalette.LIGHT;
        var ui = new Ui(new FixedFonts());
        ui.reducedMotion(true);
        App app = frame -> {
            frame.theme(palette.theme());
            view.show(frame, palette, packages, packages, 180, false);
        };

        assertTrue(ui.build(app, new Input(), 520, 480));
        var lines = ui.commands().stream().map(InstalledPackagesTest::textCommand)
                .filter(line -> line != null && line.x() < 230 && line.text().startsWith("A"))
                .map(Cmd.Text::text).toList();
        assertTrue(lines.size() > 1);
        assertEquals("A".repeat(50) + "END", String.join("", lines).replace(" ", ""));
        var lastLine = command(ui, "Last line");
        assertTrue(lastLine.y() < command(ui, "third").y());

        var rightClick = new Input();
        rightClick.mouseX = lastLine.x() + 2;
        rightClick.mouseY = lastLine.y() + 2;
        rightClick.secondaryPressed = true;
        assertTrue(ui.build(app, rightClick, 520, 480));
        command(ui, "Copy package name");
        var escape = new Input();
        escape.key = Input.Key.ESCAPE;
        assertTrue(ui.build(app, escape, 520, 480));

        click(ui, app, lastLine);
        command(ui, "bun remove -g second");

        var wheel = new Input();
        wheel.mouseX = 70;
        wheel.mouseY = 90;
        wheel.scrollY = -80;
        assertTrue(ui.build(app, wheel, 520, 480));
        assertTrue(command(ui, "Last line").y() < lastLine.y());
    }

    @Test
    @EnabledOnOs(value = OS.MAC, disabledReason = "Niui decodes package logos with macOS native libraries")
    void removalConfirmationUsesTheInspectedManagerAndRequiresConfirmation() {
        var removed = new ArrayList<GlobalPackage>();
        var messages = new Messages(Settings.Language.ENGLISH);
        var view = new InstalledPackages(messages, new PackageMenus(messages), new PathDisplay(HOME), (_, _) -> {}, removed::add);
        var npm = GlobalPackage.installed(PackageManager.NPM, "tool", "1.0.0", false)
                .withDetails(new GlobalPackage.Details(HOME.resolve("npm/tool"), null, null, null, List.of(), null));
        var bun = GlobalPackage.installed(PackageManager.BUN, "tool", "2.0.0", false)
                .withDetails(new GlobalPackage.Details(Path.of("/bun/node_modules/tool"), null, null, null, List.of(), null));
        var items = List.of(npm, bun);
        var palette = AppPalette.LIGHT;
        var ui = new Ui(new FixedFonts());
        ui.reducedMotion(true);
        App app = frame -> {
            frame.theme(palette.theme());
            view.show(frame, palette, items, items, 470, false);
            view.confirmRemoval(frame, false);
        };

        assertTrue(ui.build(app, new Input(), 520, 480));
        command(ui, "~/npm/tool");
        command(ui, "npm uninstall -g tool");
        command(ui, "View on npm");
        click(ui, app, 30, 65);
        command(ui, "bun remove -g tool");
        command(ui, "/bun/node_modules/tool");

        click(ui, app, command(ui, "Uninstall"));
        command(ui, "Uninstall tool?");
        assertTrue(removed.isEmpty());
        click(ui, app, command(ui, "Cancel"));
        assertTrue(removed.isEmpty());

        click(ui, app, command(ui, "Uninstall"));
        // The first matching button is in the modal, above the inspector footer.
        click(ui, app, command(ui, "Uninstall"));
        assertEquals(List.of(bun), removed);
    }

    private static Cmd.Text command(Ui ui, String text) {
        return ui.commands().stream()
                .map(InstalledPackagesTest::textCommand)
                .filter(command -> command != null && command.text().equals(text))
                .min(Comparator.comparing(Cmd.Text::y)).orElseThrow(() -> new AssertionError(text));
    }

    private static Cmd.Text textCommand(Cmd command) {
        while (command instanceof Cmd.Clipped clip) command = clip.content();
        return command instanceof Cmd.Text text ? text : null;
    }

    private static void click(Ui ui, App app, Cmd.Text text) {
        click(ui, app, text.x() + text.w() / 2, text.y() + text.h() / 2);
    }

    private static void click(Ui ui, App app, float x, float y) {
        var input = new Input();
        input.mouseX = x;
        input.mouseY = y;
        input.down = input.pressed = true;
        assertTrue(ui.build(app, input, 520, 480));
        input.down = input.pressed = false;
        input.released = true;
        assertTrue(ui.build(app, input, 520, 480));
        assertTrue(ui.build(app, new Input(), 520, 480));
    }
}
