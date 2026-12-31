package npmup;

import static npmup.AppPalette.METRICS;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import niui.App;
import niui.Container.Alignment;
import niui.ButtonVariant;
import niui.Niui;
import niui.Tone;
import niui.Ui;
import niui.icons.Icon;
import niui.icons.Icons;
import org.jspecify.annotations.Nullable;

/// A window for reviewing and applying global package updates.
public final class Npmup implements App {
    private enum Operation { IDLE, SCANNING, UPGRADING, REMOVING }

    private static final float SUMMARY_HEIGHT = 48, PANEL_GAP = 8, SECTION_HEADING = 26;
    private static final int WINDOW_INSET = 6, WINDOW_BAR_HEIGHT = 40;
    private static final float WORKSPACE_INSET = 14, TRAFFIC_LIGHTS_SPACE = 76;

    private final Path home;
    // Owned by the worker. Upgrades reuse the command environment from the preceding scan.
    private @Nullable PackageService packageService;
    private final SettingsDialog preferences;
    private final PackageScope scope = new PackageScope();
    private final OperationDetails operationDetails;
    private Messages messages;
    private final ExecutorService worker;
    private final ConcurrentLinkedQueue<Runnable> events = new ConcurrentLinkedQueue<>();
    private static final Object CONFIRMATION_ITEMS = new Object();
    private static final Object SEARCH = new Object();
    private String search = "";
    private static final Object CONFIRMATION = new Object();
    private final InstalledPackages installed;
    private final PackageUpdates updates;

    private PackageService.@Nullable Scan lastScan;
    private Operation operation = Operation.IDLE;
    private List<GlobalPackage> pendingUpdates = List.of();
    private String scanError = "";
    private boolean resetScroll;

    private Npmup(Path home, ExecutorService worker, String version) {
        this.home = home;
        this.worker = worker;
        var paths = new PathDisplay(home);
        this.operationDetails = new OperationDetails(paths);
        this.preferences = new SettingsDialog(Settings.path(home), version);
        this.messages = new Messages(this.preferences.current().language());
        var menus = new PackageMenus(this.messages);
        this.installed = new InstalledPackages(this.messages, menus, paths,
                (ui, item) -> this.confirmUpdates(ui, List.of(item)), this::remove);
        this.updates = new PackageUpdates(this.messages, menus, this::confirmUpdates, this.installed::inspect);
        this.scope.refresh(List.of(), this.messages);
    }

    public static void main(String[] args) throws IOException {
        String version;
        try (var resource = Npmup.class.getResourceAsStream("VERSION")) {
            if (resource == null) throw new IOException("Missing npmup/VERSION");
            version = new String(resource.readAllBytes(), StandardCharsets.UTF_8).strip();
        }
        if (args.length == 1 && args[0].equals("--version")) {
            IO.println(version);
            return;
        }
        try (var worker = Executors.newSingleThreadExecutor()) {
            var home = Path.of(System.getProperty("user.home"));
            var app = new Npmup(home, worker, version);
            var trafficLights = new Niui.TrafficLights(WINDOW_INSET + 14, WINDOW_INSET + WINDOW_BAR_HEIGHT / 2);
            var window = new Niui.WindowOptions("npmup", 1080, 696, 760, 520, Niui.WindowStyle.MATERIAL, trafficLights);
            try {
                app.scan();
                Niui.run(window, app);
            } finally {
                // Let confirmed package changes finish after the window closes.
                if (app.operation != Operation.UPGRADING && app.operation != Operation.REMOVING) worker.shutdownNow();
            }
        }
    }

    private String text(String key, @Nullable Object... values) { return this.messages.get(key, values); }

    @Override
    public void ui(Ui ui) {
        for (Runnable event; (event = this.events.poll()) != null; ) event.run();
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
                var packages = this.scope.packages(this.report().items());
                this.workspaceTitle(ui, packages.size());
                var bodyHeight = height - WINDOW_BAR_HEIGHT;
                ui.column().height(bodyHeight).padding(WORKSPACE_INSET).gap(PANEL_GAP).children(
                        () -> this.showPackages(ui, palette, packages, bodyHeight - 2 * WORKSPACE_INSET));
            });
        });
        this.confirm(ui);
        this.installed.confirmRemoval(ui, this.busy());
        this.preferences.show(ui, this.messages, this::updateMessages);
        this.operationDetails.show(ui, this.messages, this.scanError, this.report().errors());
        if (this.busy()) ui.requestFrameAfter(125);
    }

    private void workspaceTitle(Ui ui, int count) {
        ui.row().height(WINDOW_BAR_HEIGHT).children(() -> {
            ui.space(TRAFFIC_LIGHTS_SPACE);
            var settings = this.text("settings.title");
            var settingsWidth = ui.buttonWidth(settings, Icons.SETTINGS);
            var countLabel = this.text("packages.installedCount", count);
            var countWidth = ui.buttonWidth(countLabel, null);
            ui.spacer();
            if (this.lastScan != null) {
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
        this.scope.refresh(this.report().available(), this.messages);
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
        var updateHeight = this.updates.show(ui, palette, rows, listHeight, this.busy());
        if (updateHeight > 0) listHeight -= updateHeight + PANEL_GAP;

        ui.label(this.text("packages.installed"), 14, true, ui.theme().text(), SECTION_HEADING);
        if (rows.isEmpty()) this.emptyList(ui);
        else this.installed.show(ui, palette, rows, this.report().items(),
                listHeight - SECTION_HEADING - PANEL_GAP, this.busy());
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
        if (ui.button(this.text("packages.scan"), ButtonVariant.GHOST, Icons.REFRESH, !this.busy())) {
            this.operationDetails.begin();
            this.scan();
        }
    }

    private boolean hasOperationDetails() {
        return !this.scanError.isEmpty() || !this.report().errors().isEmpty() || this.operationDetails.hasContent();
    }

    private record Status(String title, String detail, Icon icon) {}

    private @Nullable Status status() {
        switch (this.operation) {
            case SCANNING -> {
                return new Status(this.text("summary.scanning"), this.text("summary.scanningDetail"), Icons.REFRESH);
            }
            case UPGRADING -> {
                return new Status(this.text("summary.upgrading"),
                        this.operationDetails.latestLine(this.text("summary.verifying")), Icons.ARROW_UP);
            }
            case REMOVING -> {
                return new Status(this.text("remove.running"), this.operationDetails.latestLine(""), Icons.TRASH);
            }
            case IDLE -> {}
        }
        var result = this.operationDetails.result();
        var failed = this.report().errors().size() + (this.scanError.isEmpty() ? 0 : 1);
        if (failed > 0) {
            var detail = result == null ? this.text("summary.failedChecks", failed) : result.text(this.messages);
            return new Status(this.text("summary.scanIssue"), detail, Icons.WARNING);
        }
        if (this.lastScan != null && this.report().available().isEmpty()) {
            return new Status(this.text("summary.noManagers"), this.text("summary.addToPath"), Icons.WARNING);
        }
        return result == null ? null : new Status(result.text(this.messages), "",
                result.tone() == Tone.SUCCESS ? Icons.CHECK : Icons.WARNING);
    }

    private void showStatus(Ui ui, AppPalette palette, Status status) {
        ui.row().height(SUMMARY_HEIGHT).padding(8).gap(8).rounded(6).background(palette.well()).children(() -> {
            var ink = status.icon() == Icons.WARNING ? palette.gold() : palette.blue();
            ui.column().width(32).height(32).rounded(6).padding(8).background(palette.highlight()).children(() -> {
                if (this.operation == Operation.SCANNING) ui.spinningIcon(status.icon(), 16, ink, 1.15);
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
                    if (ui.button(details, ButtonVariant.SECONDARY)) this.operationDetails.open(ui);
                });
            }
        });
    }

    private void emptyList(Ui ui) {
        var message = this.operation == Operation.SCANNING ? this.text("empty.scanning")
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

    private void confirmUpdates(Ui ui, List<GlobalPackage> items) {
        this.pendingUpdates = items;
        ui.scrollTo(CONFIRMATION_ITEMS, 0);
        ui.openDialog(CONFIRMATION);
    }

    private void confirm(Ui ui) {
        if (!ui.isDialogOpen(CONFIRMATION)) {
            this.pendingUpdates = List.of();
            return;
        }
        var items = this.pendingUpdates;
        ui.dialog(CONFIRMATION, this.text("confirm.title", items.size()), () -> {
            long majors = items.stream().filter(item -> item.kind() == Version.UpdateKind.MAJOR).count();
            if (majors > 0) ui.badge(this.text("confirm.major", majors), Tone.WARNING);
            var rowHeight = 44;
            ui.virtualList(CONFIRMATION_ITEMS, Math.min(176, rowHeight * items.size()), rowHeight,
                    items.size(), index -> items.get(index).key(), index -> {
                        var item = items.get(index);
                        ui.column().width(ui.availableWidth() - 16).children(() -> {
                            ui.label(item.name(), 13, true, ui.theme().text(), 21);
                            ui.label(item.manager().command + "    " + item.current() + " → " + item.latest(),
                                    13, false, ui.theme().muted(), 19);
                        });
                        if (index + 1 < items.size()) ui.separator();
                    });
            ui.row().fillWidth().gap(8).children(() -> {
                ui.spacer();
                if (ui.button(this.text("confirm.cancel"), ButtonVariant.SECONDARY)) ui.closeDialog(CONFIRMATION);
                if (ui.button(this.text("confirm.apply"), ButtonVariant.PRIMARY, !this.busy() && !items.isEmpty())) {
                    ui.closeDialog(CONFIRMATION);
                    this.upgrade(items);
                }
            });
        });
    }

    private PackageService.Scan report() {
        return this.lastScan == null ? PackageService.Scan.EMPTY : this.lastScan;
    }

    private boolean busy() {
        return this.operation != Operation.IDLE;
    }

    private void scan() {
        this.scan(false);
    }

    private void scan(boolean retainSelection) {
        this.operation = Operation.SCANNING;
        this.scanError = "";
        var firstScan = this.lastScan == null;
        this.worker.submit(() -> {
            try {
                var environment = DesktopEnvironment.resolve(this.home, System.getenv());
                var service = new PackageService(new CommandLauncher(this.home, environment));
                this.packageService = service;
                var scan = service.scan(inventory -> {
                    if (firstScan) {
                        var ordered = sorted(inventory);
                        this.events.add(() -> this.setScan(ordered));
                    }
                });
                var ordered = sorted(scan);
                this.events.add(() -> this.applyScan(ordered, retainSelection));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                this.events.add(() -> this.scanFailed(e));
            } catch (Exception e) {
                this.events.add(() -> this.scanFailed(e));
            }
        });
    }

    private static PackageService.Scan sorted(PackageService.Scan scan) {
        var items = scan.items().stream().sorted(Comparator.comparing(GlobalPackage::name)
                .thenComparing(GlobalPackage::manager)).toList();
        return new PackageService.Scan(items, scan.errors(), scan.available());
    }

    private void applyScan(PackageService.Scan result, boolean retainSelection) {
        this.setScan(result);
        this.updates.reconcile(result.items(), retainSelection);
        this.operation = Operation.IDLE;
    }

    private void setScan(PackageService.@Nullable Scan result) {
        var available = this.report().available();
        this.lastScan = result;
        if (!available.equals(this.report().available())) {
            this.scope.refresh(this.report().available(), this.messages);
            this.resetScroll = true;
        }
    }

    private void scanFailed(Exception failure) {
        this.setScan(null);
        this.resetScroll = true;
        this.updates.reconcile(List.of(), false);
        this.scanError = failure.toString();
        this.operation = Operation.IDLE;
    }

    private void upgrade(List<GlobalPackage> items) {
        this.operation = Operation.UPGRADING;
        this.operationDetails.begin();
        this.worker.submit(() -> {
            try {
                var result = Objects.requireNonNull(this.packageService).upgrade(items,
                        line -> this.events.add(() -> this.operationDetails.append(line)));
                this.events.add(() -> {
                    var tone = result.failures().isEmpty() ? Tone.SUCCESS : Tone.WARNING;
                    this.operationDetails.finish(new OperationDetails.Result(tone, "operation.result",
                            result.succeeded(), result.failures().size()));
                    this.scan(true);
                });
            } catch (Exception e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                this.events.add(() -> {
                    this.operationDetails.append(e.toString());
                    this.operationDetails.finish(new OperationDetails.Result(Tone.DANGER, "operation.interrupted"));
                    this.scan(true);
                });
            }
        });
    }

    private void remove(GlobalPackage item) {
        this.operation = Operation.REMOVING;
        this.operationDetails.begin();
        this.operationDetails.append(item.manager().removalCommand(item.name()));
        this.worker.submit(() -> {
            String failure = null;
            try {
                Objects.requireNonNull(this.packageService).remove(item);
            } catch (IOException | RuntimeException e) {
                failure = e.getMessage() == null ? e.toString() : e.getMessage();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                failure = e.toString();
            }
            var error = failure;
            this.events.add(() -> this.finishRemoval(item, error));
        });
    }

    private void finishRemoval(GlobalPackage item, @Nullable String error) {
        if (error == null) {
            var report = this.report();
            var items = report.items().stream().filter(other -> !other.key().equals(item.key())).toList();
            this.lastScan = new PackageService.Scan(items, report.errors(), report.available());
            this.updates.reconcile(items, true);
            this.operationDetails.finish(new OperationDetails.Result(Tone.SUCCESS, "remove.success", item.name()));
        } else {
            this.operationDetails.append(error);
            this.operationDetails.finish(new OperationDetails.Result(Tone.DANGER, "remove.failure", item.name()));
        }
        this.scan(true);
    }

}
