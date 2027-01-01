package npmup;

import static npmup.AppPalette.METRICS;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import niui.App;
import niui.ButtonVariant;
import niui.Container.Alignment;
import niui.Niui;
import niui.Tone;
import niui.Ui;
import niui.icons.Icon;
import niui.icons.Icons;
import npmup.PackageOperations.Operation;
import org.jspecify.annotations.Nullable;

/// A window for reviewing and applying global package updates.
final class MainWindow implements App, AutoCloseable {
    private static final float SUMMARY_HEIGHT = 48, PANEL_GAP = 8, SECTION_HEADING = 26;
    private static final int WINDOW_INSET = 6, WINDOW_BAR_HEIGHT = 40;
    private static final float WORKSPACE_INSET = 14, TRAFFIC_LIGHTS_SPACE = 76;

    private static final Object SEARCH = new Object();

    private final SettingsDialog preferences;
    private final PackageScope scope = new PackageScope();
    private final UpdateConfirmation confirmation = new UpdateConfirmation();
    private final InstalledPackages installed;
    private final PackageUpdates updates;
    private final PackageOperations operations;
    private Messages messages;
    private String search = "";
    private boolean resetScroll;

    MainWindow(Path home, String version) {
        this.operations = new PackageOperations(home, System.getenv(), this::inventoryChanged);
        var paths = new PathDisplay(home);
        this.preferences = new SettingsDialog(Settings.path(home), version);
        this.messages = new Messages(this.preferences.current().language());
        var menus = new PackageMenus(this.messages);
        this.installed = new InstalledPackages(this.messages, menus, paths,
                (ui, item) -> this.confirmation.open(ui, List.of(item)), this.operations::remove);
        this.updates = new PackageUpdates(this.messages, menus, this.confirmation::open, this.installed::inspect);
        this.scope.refresh(List.of(), this.messages);
    }

    void run() {
        var trafficLights = new Niui.TrafficLights(WINDOW_INSET + 14, WINDOW_INSET + WINDOW_BAR_HEIGHT / 2);
        var window = new Niui.WindowOptions("npmup", 1080, 696, 760, 520, Niui.WindowStyle.MATERIAL, trafficLights);
        this.operations.scan();
        Niui.run(window, this);
    }

    @Override
    public void close() {
        this.operations.close();
    }

    private void inventoryChanged(PackageService.Scan report, boolean retainSelection) {
        this.updates.reconcile(report.items(), retainSelection);
        if (!this.operations.hasInventory() || !this.scope.available().equals(report.available())) {
            this.scope.refresh(report.available(), this.messages);
            this.resetScroll = true;
        }
    }

    private String text(String key, @Nullable Object... values) { return this.messages.get(key, values); }

    @Override
    public void ui(Ui ui) {
        this.operations.drainEvents();
        if (this.resetScroll) {
            this.resetPackageScroll(ui);
            this.resetScroll = false;
        }

        var dark = switch (this.preferences.current().appearance()) {
            case SYSTEM -> ui.darkAppearance();
            case LIGHT -> false;
            case DARK -> true;
        };
        var palette = dark ? AppPalette.DARK : AppPalette.LIGHT;
        ui.appearance(this.preferences.current().appearance());
        ui.theme(palette.theme());
        var height = ui.height() - 2 * WINDOW_INSET;
        ui.column().padding(WINDOW_INSET).children(() -> {
            ui.column().height(height).rounded(METRICS.surfaceRadius()).background(ui.theme().surface()).children(() -> {
                var packages = this.scope.packages(this.operations.report().items());
                this.workspaceTitle(ui, packages.size());
                var bodyHeight = height - WINDOW_BAR_HEIGHT;
                ui.column().height(bodyHeight).padding(WORKSPACE_INSET).gap(PANEL_GAP).children(
                        () -> this.showPackages(ui, palette, packages, bodyHeight - 2 * WORKSPACE_INSET));
            });
        });
        this.confirmation.show(ui, this.messages, this.operations.busy(), this.operations::upgrade);
        this.installed.confirmRemoval(ui, this.operations.busy());
        this.preferences.show(ui, this.messages, this::updateMessages);
        this.operations.details().show(ui, this.messages, this.operations.scanError(), this.operations.report().errors());
        if (this.operations.busy()) ui.requestFrameAfter(125);
    }

    private void workspaceTitle(Ui ui, int count) {
        ui.row().height(WINDOW_BAR_HEIGHT).children(() -> {
            ui.space(TRAFFIC_LIGHTS_SPACE);
            var settings = this.text("settings.title");
            var settingsWidth = ui.buttonWidth(settings, Icons.SETTINGS);
            var countLabel = this.text("packages.installedCount", count);
            var countWidth = ui.buttonWidth(countLabel, null);
            ui.spacer();
            if (this.operations.hasInventory()) {
                ui.column().width(countWidth).children(() -> ui.label(countLabel, 12, false,
                        ui.theme().muted(), WINDOW_BAR_HEIGHT));
                ui.space(8);
            }
            ui.column().width(settingsWidth).children(() -> {
                ui.space((WINDOW_BAR_HEIGHT - METRICS.controlHeight()) / 2);
                if (ui.button(settings, ButtonVariant.GHOST, Icons.SETTINGS, true)) this.preferences.open(ui);
            });
            ui.space(WORKSPACE_INSET);
        });
    }

    private void updateMessages() {
        this.messages = new Messages(this.preferences.current().language());
        var menus = new PackageMenus(this.messages);
        this.scope.refresh(this.operations.report().available(), this.messages);
        this.installed.localize(this.messages, menus);
        this.updates.localize(this.messages, menus);
    }

    private void showPackages(Ui ui, AppPalette palette, List<GlobalPackage> packages, float height) {
        ui.row().fillWidth().gap(8).alignItems(Alignment.CENTER).children(() -> this.packageToolbar(ui));
        var listHeight = height - METRICS.controlHeight() - PANEL_GAP;
        var status = this.status();
        if (status != null) {
            this.showStatus(ui, palette, status);
            listHeight -= SUMMARY_HEIGHT + PANEL_GAP;
        }

        var rows = this.visiblePackages(packages);
        var updateHeight = this.updates.show(ui, palette, rows, listHeight, this.operations.busy());
        if (updateHeight > 0) listHeight -= updateHeight + PANEL_GAP;

        ui.label(this.text("packages.installed"), 14, true, ui.theme().text(), SECTION_HEADING);
        if (rows.isEmpty()) this.emptyList(ui);
        else this.installed.show(ui, palette, rows, this.operations.report().items(),
                listHeight - SECTION_HEADING - PANEL_GAP, this.operations.busy());
    }

    private void resetPackageScroll(Ui ui) {
        this.updates.resetScroll(ui);
        this.installed.resetListScroll(ui);
    }

    private void packageToolbar(Ui ui) {
        ui.column().width(this.scope.width(ui)).children(() -> {
            if (this.scope.show(ui)) {
                this.resetPackageScroll(ui);
                ui.requestFrameAfter(1);
            }
        });
        var edit = ui.textInput(SEARCH, this.search, this.text("packages.search"), Icons.SEARCH);
        this.search = edit.text();
        if (edit.changed()) this.resetPackageScroll(ui);
        if (ui.button(this.text("packages.scan"), ButtonVariant.GHOST, Icons.REFRESH, !this.operations.busy())) {
            this.operations.scan();
        }
    }

    private boolean hasOperationDetails() {
        return !this.operations.scanError().isEmpty() || !this.operations.report().errors().isEmpty() || this.operations.details().hasContent();
    }

    private record Status(String title, String detail, Icon icon) {}

    private @Nullable Status status() {
        switch (this.operations.operation()) {
            case SCANNING -> {
                return new Status(this.text("summary.scanning"), this.text("summary.scanningDetail"), Icons.REFRESH);
            }
            case UPGRADING -> {
                return new Status(this.text("summary.upgrading"),
                        this.operations.details().latestLine(this.text("summary.verifying")), Icons.ARROW_UP);
            }
            case REMOVING -> {
                return new Status(this.text("remove.running"), this.operations.details().latestLine(""), Icons.TRASH);
            }
            case IDLE -> {}
        }
        var result = this.operations.details().result();
        var failed = this.operations.report().errors().size() + (this.operations.scanError().isEmpty() ? 0 : 1);
        if (failed > 0) {
            var detail = result == null ? this.text("summary.failedChecks", failed) : result.text(this.messages);
            return new Status(this.text("summary.scanIssue"), detail, Icons.WARNING);
        }
        if (this.operations.hasInventory() && this.operations.report().available().isEmpty()) {
            return new Status(this.text("summary.noManagers"), this.text("summary.addToPath"), Icons.WARNING);
        }
        return result == null ? null : new Status(result.text(this.messages), "",
                result.tone() == Tone.SUCCESS ? Icons.CHECK : Icons.WARNING);
    }

    private void showStatus(Ui ui, AppPalette palette, Status status) {
        ui.row().height(SUMMARY_HEIGHT).padding(8).gap(8).rounded(6).background(palette.well()).children(() -> {
            var ink = status.icon() == Icons.WARNING ? palette.gold() : palette.blue();
            ui.column().width(32).height(32).rounded(6).padding(8).background(palette.highlight()).children(() -> {
                if (this.operations.operation() == Operation.SCANNING) ui.spinningIcon(status.icon(), 16, ink, 1.15);
                else ui.icon(status.icon(), 16, ink);
            });
            var details = this.text("operation.open");
            ui.column().fillWidth().children(() -> {
                ui.label(status.title(), 13, true, ui.theme().text(), status.detail().isEmpty() ? 32 : 17);
                if (!status.detail().isEmpty()) ui.label(status.detail(), 12, false, ui.theme().muted(), 15);
            });
            if (this.hasOperationDetails()) {
                ui.column().width(ui.buttonWidth(details, null)).children(() -> {
                    ui.space((32 - METRICS.controlHeight()) / 2);
                    if (ui.button(details, ButtonVariant.SECONDARY)) this.operations.details().open(ui);
                });
            }
        });
    }

    private void emptyList(Ui ui) {
        var message = this.operations.operation() == Operation.SCANNING ? this.text("empty.scanning")
                : !this.search.isBlank() ? this.text("empty.search") : this.text("empty.installed");
        ui.label(message, 13, false, ui.theme().muted(), SUMMARY_HEIGHT);
    }

    private List<GlobalPackage> visiblePackages(List<GlobalPackage> packages) {
        var query = this.search.strip().toLowerCase(Locale.ROOT);
        if (query.isEmpty()) return packages;
        return packages.stream().filter(item -> item.name().toLowerCase(Locale.ROOT).contains(query)
                || item.details().description() != null && item.details().description().toLowerCase(Locale.ROOT).contains(query))
                .toList();
    }
}
