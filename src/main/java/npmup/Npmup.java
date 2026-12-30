package npmup;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import niui.App;
import niui.Bitmap;
import niui.ButtonVariant;
import niui.ChoiceList;
import niui.ContainerStyle;
import niui.DialogState;
import niui.Niui;
import niui.ScrollOptions;
import niui.ScrollState;
import niui.SelectState;
import niui.TextFieldState;
import niui.Theme;
import niui.Tone;
import niui.Ui;
import niui.icons.Icon;
import niui.icons.Icons;

/// A window for reviewing and applying global package updates.
public final class Npmup implements App {
    private enum View {
        UPDATES, INSTALLED, ACTIVITY, SETTINGS;

        boolean packages() { return this == UPDATES || this == INSTALLED; }
    }
    private record UpgradeSummary(int succeeded, int failed, boolean interrupted) {}
    private enum Operation { IDLE, SCANNING, UPGRADING }

    private record Palette(Theme theme, int well, int highlight,
            int blue, int red, int gold, int plum) {
        ContainerStyle card(float padding, float gap) {
            return this.theme.card().padding(padding).gap(gap);
        }
    }

    private static final float HEADER_HEIGHT = 40, SUMMARY_HEIGHT = 48, PANEL_GAP = 8;
    private static final int WINDOW_INSET = 6, WINDOW_BAR_HEIGHT = 40;
    private static final float WORKSPACE_INSET = 14, SIDEBAR_INSET = 8;
    private static final float TABLE_HEADER = 26, PACKAGE_ROW = 28;
    private static final float SIDEBAR_WIDTH = 208, MENU_GAP = 2;
    private static final Theme.Metrics METRICS = new Theme.Metrics(28, 24, 4, 6, 10, 6);
    private static final Palette LIGHT = new Palette(new Theme(
            0xFFE9EBEF, 0xFFFBFBFC, 0xFFD9DDE4, 0xFF24272E, 0xFF5C6370,
            0xFF2B66D2, 0xFF275EC2, 0xFF2153AD, 0xFFFFFFFF, 0xFF2B66D2,
            0xFFEDEFF3, 0xFFE3E7ED, 0xFFC9DCFA, METRICS),
            0xFFF0F2F6, 0xFFDFE9FA,
            0xFF2B66D2, 0xFFC2373A, 0xFF885700, 0xFF7446A0);
    private static final Palette DARK = new Palette(new Theme(
            0xFF15171C, 0xFF1B1E24, 0xFF343941, 0xFFD4D8DF, 0xFF959CA8,
            0xFF3D6FC4, 0xFF4579CC, 0xFF305FAE, 0xFFFFFFFF, 0xFF78AEF2,
            0xFF252932, 0xFF2B303A, 0xFF2C4468, METRICS),
            0xFF23272E, 0xFF26364D,
            0xFF78AEF2, 0xFFF07F7F, 0xFFE2BA6A, 0xFFD898E0);
    private static final ContainerStyle TRANSPARENT = ContainerStyle.column();

    private static final Settings.Language[] LANGUAGES = Settings.Language.values();
    private static final Niui.Appearance[] APPEARANCES = Niui.Appearance.values();
    private static final ChoiceList LANGUAGE_CHOICES = new ChoiceList(Arrays.stream(LANGUAGES)
            .map(language -> language.label).toList());

    private final Path home;
    private final Bitmap appIcon;
    // Owned by the worker. Upgrades reuse the command environment from the preceding scan.
    private PackageService packageService;
    private final Path settingsPath;
    private final SelectState languageChoice;
    private Settings settings;
    private Messages messages;
    private PackageMenus menus;
    private String settingsError = "";
    private final ExecutorService worker;
    private final ConcurrentLinkedQueue<Runnable> events = new ConcurrentLinkedQueue<>();
    private final ScrollState packagesScroll = new ScrollState();
    private final ScrollState activityScroll = new ScrollState();
    private final ScrollState confirmationScroll = new ScrollState();
    private final TextFieldState search = new TextFieldState("");
    private final DialogState confirmation = new DialogState();
    private final Set<GlobalPackage.Key> selected = new HashSet<>();
    private final List<String> activity = new ArrayList<>();

    private PackageService.Scan lastScan;
    private PackageManager manager;
    private View view = View.UPDATES;
    private Operation operation = Operation.IDLE;
    private List<GlobalPackage> pendingUpdates = List.of();
    private UpgradeSummary upgradeSummary;
    private String scanError = "";

    private Npmup(Path home, ExecutorService worker) throws IOException {
        this.home = home;
        this.worker = worker;
        try (var icon = Npmup.class.getResourceAsStream("AppIcon.png")) {
            if (icon == null) throw new IOException("Missing AppIcon.png");
            this.appIcon = Bitmap.fromPng(icon);
        }
        this.settingsPath = Settings.path(home);
        try {
            this.settings = Settings.load(this.settingsPath);
        } catch (IOException e) {
            this.settings = new Settings(Niui.Appearance.SYSTEM, Settings.Language.system());
            this.settingsError = "settings.readError";
            System.err.println(e);
        }
        this.languageChoice = new SelectState(this.settings.language().ordinal());
        this.updateMessages();
    }

    public static void main(String[] args) throws IOException {
        try (var worker = Executors.newSingleThreadExecutor()) {
            var home = Path.of(System.getProperty("user.home"));
            var app = new Npmup(home, worker);
            var trafficLights = new Niui.TrafficLights(WINDOW_INSET + 14, WINDOW_INSET + WINDOW_BAR_HEIGHT / 2);
            var window = new Niui.WindowOptions("npmup", 1080, 696, 760, 520, Niui.WindowStyle.MATERIAL, trafficLights);
            try {
                app.scan();
                Niui.run(window, app);
            } finally {
                // Checks are read-only. Let a confirmed installation finish after the window closes.
                if (app.operation != Operation.UPGRADING) worker.shutdownNow();
            }
        }
    }

    private String text(String key, Object... values) { return this.messages.get(key, values); }

    @Override
    public void ui(Ui ui) {
        for (Runnable event; (event = this.events.poll()) != null; ) event.run();

        var dark = switch (this.settings.appearance()) {
            case SYSTEM -> ui.darkAppearance();
            case LIGHT -> false;
            case DARK -> true;
        };
        var palette = dark ? DARK : LIGHT;
        ui.appearance(this.settings.appearance());
        ui.theme(palette.theme());
        var height = ui.height() - 2 * WINDOW_INSET;
        var panel = ContainerStyle.column().rounded(METRICS.surfaceRadius())
                .background(ui.theme().surface());
        ui.space(WINDOW_INSET);
        ui.row(0, () -> {
            ui.space(WINDOW_INSET);
            ui.container(SIDEBAR_WIDTH, height, panel.padding(SIDEBAR_INSET),
                    () -> this.sidebar(ui, palette, height - 2 * SIDEBAR_INSET));
            ui.space(WINDOW_INSET);
            ui.container(ui.availableWidth() - WINDOW_INSET, height, panel, () -> {
                this.workspaceTitle(ui);
                var bodyHeight = height - WINDOW_BAR_HEIGHT;
                ui.container(ui.availableWidth(), bodyHeight, TRANSPARENT.padding(WORKSPACE_INSET).gap(PANEL_GAP), () -> {
                    switch (this.view) {
                        case UPDATES, INSTALLED -> this.showPackages(ui, palette, bodyHeight - 2 * WORKSPACE_INSET);
                        case ACTIVITY -> this.showActivity(ui, palette, bodyHeight - 2 * WORKSPACE_INSET);
                        case SETTINGS -> this.showSettings(ui);
                    }
                });
            });
        });
        this.confirm(ui);
        if (this.busy()) ui.requestFrameAfter(125);
    }

    private void workspaceTitle(Ui ui) {
        ui.container(ui.availableWidth(), WINDOW_BAR_HEIGHT, TRANSPARENT, () -> ui.row(0, () -> {
            ui.space(WORKSPACE_INSET);
            var title = switch (this.view) {
                case UPDATES, INSTALLED -> this.manager == null ? this.text("packages.title")
                        : this.text("packages.manager", this.manager.command);
                case ACTIVITY -> this.text("nav.activity");
                case SETTINGS -> this.text("nav.settings");
            };
            if (this.view.packages() && this.lastScan != null) {
                var count = this.report().items().stream()
                        .filter(item -> this.manager == null || this.manager == item.manager()).count();
                var label = this.text("packages.installedCount", count);
                var countWidth = ui.buttonWidth(label, null);
                ui.column(ui.availableWidth() - countWidth, 0,
                        () -> ui.label(title, 13, true, ui.theme().text(), WINDOW_BAR_HEIGHT));
                ui.label(label, 12, false, ui.theme().muted(), WINDOW_BAR_HEIGHT);
            } else {
                ui.label(title, 13, true, ui.theme().text(), WINDOW_BAR_HEIGHT);
            }
        }));
    }

    private void sidebar(Ui ui, Palette palette, float height) {
        var top = WINDOW_BAR_HEIGHT - SIDEBAR_INSET;
        var brandHeight = 28f;
        var brandGap = 4f;
        ui.space(top);
        ui.row(6, () -> {
            ui.space(4);
            ui.column(20, 0, () -> {
                ui.space(4);
                ui.image(this.appIcon, 20, 20);
            });
            ui.label("npmup", 13, false, ui.theme().text(), brandHeight);
        });
        ui.space(brandGap);
        var available = this.report().available();
        ui.column(ui.availableWidth(), MENU_GAP, () -> {
            ui.key("all", () -> this.managerItem(ui, null, palette.blue(), this.text("nav.all")));
            for (var source : available) {
                ui.key(source, () -> this.managerItem(ui, source, switch (source) {
                    case NPM -> palette.red();
                    case PNPM -> palette.gold();
                    case BUN -> palette.plum();
                }, source.command));
            }
        });
        var navigationHeight = (available.size() + 1) * METRICS.rowHeight() + available.size() * MENU_GAP;
        var dividerGap = 8f;
        var footerHeight = 1 + dividerGap + 2 * METRICS.rowHeight() + MENU_GAP;
        ui.space(Math.max(dividerGap, height - top - brandHeight - brandGap - navigationHeight - footerHeight));
        ui.separator();
        ui.space(dividerGap);
        var errors = this.report().errors().size() + (this.scanError.isEmpty() ? 0 : 1);
        this.sidebarLink(ui, View.ACTIVITY, this.text("nav.activity"), Icons.LIST, errors == 0 ? "" : Integer.toString(errors));
        ui.space(MENU_GAP);
        this.sidebarLink(ui, View.SETTINGS, this.text("nav.settings"), Icons.SETTINGS, "");
    }

    private void sidebarLink(Ui ui, View target, String label, Icon icon, String detail) {
        ui.key(target, () -> {
            if (ui.navItem(label, icon, ui.theme().muted(), detail, this.view == target)) {
                this.view = target;
                ui.requestFrameAfter(1);
            }
        });
    }

    private void showSettings(Ui ui) {
        ui.column(Math.min(360, ui.availableWidth()), 8, () -> {
            ui.caption(this.text("settings.appearance"));
            var current = this.settings.appearance().ordinal();
            var next = ui.segmented(current, this.text("settings.system"),
                    this.text("settings.light"), this.text("settings.dark"));
            if (next != current) this.changeSettings(ui, new Settings(APPEARANCES[next], this.settings.language()));

            ui.separator();
            ui.caption(this.text("settings.language"));
            if (ui.select(this.languageChoice, this.text("settings.language"), LANGUAGE_CHOICES)) {
                this.changeSettings(ui, new Settings(this.settings.appearance(), LANGUAGES[this.languageChoice.index()]));
            }
            if (!this.settingsError.isEmpty()) ui.alert(this.text(this.settingsError), Tone.WARNING);
        });
    }

    private void changeSettings(Ui ui, Settings next) {
        var languageChanged = next.language() != this.settings.language();
        this.settings = next;
        if (languageChanged) this.updateMessages();
        try {
            next.save(this.settingsPath);
            this.settingsError = "";
        } catch (IOException e) {
            this.settingsError = "settings.saveError";
            System.err.println(e);
        }
        ui.requestFrameAfter(1);
    }

    private void updateMessages() {
        this.messages = new Messages(this.settings.language());
        this.menus = new PackageMenus(this.messages);
    }

    private void managerItem(Ui ui, PackageManager source, int color, String label) {
        var updates = this.report().items().stream()
                .filter(item -> source == null || source == item.manager())
                .filter(GlobalPackage::upgradable).count();
        if (ui.navItem(label, Icons.PACKAGE, color, updates == 0 ? "" : Long.toString(updates),
                this.view.packages() && this.manager == source)) {
            this.manager = source;
            if (!this.view.packages()) this.view = View.UPDATES;
            this.packagesScroll.offset(0);
            ui.requestFrameAfter(1);
        }
    }

    private void showPackages(Ui ui, Palette palette, float height) {
        var packages = this.report().items().stream()
                .filter(item -> this.manager == null || this.manager == item.manager()).toList();
        var headerHeight = METRICS.controlHeight();
        var scanLabel = this.text("packages.scan");
        var scanWidth = ui.buttonWidth(scanLabel, Icons.REFRESH);
        var updates = this.text("tab.updates");
        var installed = this.text("tab.installed");
        var tabsWidth = 2 * Math.max(ui.buttonWidth(updates, null), ui.buttonWidth(installed, null));
        var searchWidth = Math.clamp(ui.availableWidth() * 0.24f, 120, 220);
        var toolbarWidth = Math.min(searchWidth + 8 + scanWidth, ui.availableWidth() - tabsWidth - 12);
        ui.row(0, () -> {
            ui.column(tabsWidth, 0, () -> {
                var tab = this.view == View.INSTALLED ? 1 : 0;
                var next = ui.tabs(tab, updates, installed);
                if (next != tab) {
                    this.view = next == 1 ? View.INSTALLED : View.UPDATES;
                    this.packagesScroll.offset(0);
                    ui.requestFrameAfter(1);
                }
            });
            ui.space(ui.availableWidth() - toolbarWidth);
            ui.column(toolbarWidth, 0, () -> this.packageToolbar(ui, scanLabel, scanWidth));
        });

        var rows = this.visiblePackages(packages);
        var settledEmptyUpdates = rows.isEmpty() && this.view == View.UPDATES && this.search.text().isBlank()
                && this.lastScan != null && !this.busy() && !this.report().available().isEmpty()
                && this.scanError.isEmpty() && this.report().errors().isEmpty();
        var listHeight = height - headerHeight - PANEL_GAP;
        if (!settledEmptyUpdates) {
            this.showStatus(ui, palette, packages, false);
            listHeight -= SUMMARY_HEIGHT + PANEL_GAP;
        }
        this.packageList(ui, palette, rows, settledEmptyUpdates ? () -> this.showStatus(ui, palette, packages, true)
                : () -> this.emptyList(ui), listHeight);
    }

    private void packageToolbar(Ui ui, String scanLabel, float scanWidth) {
        ui.row(8, () -> {
            ui.column(ui.availableWidth() - scanWidth - 8, 0, () -> {
                if (ui.textInput(this.search, this.text("packages.search"), Icons.SEARCH).changed()) {
                    this.packagesScroll.offset(0);
                }
            });
            if (ui.button(scanLabel, ButtonVariant.GHOST, Icons.REFRESH, !this.busy())) this.scan();
        });
    }

    private void showStatus(Ui ui, Palette palette, List<GlobalPackage> packages, boolean empty) {
        var updates = packages.stream().filter(GlobalPackage::upgradable).toList();
        var major = updates.stream().filter(item -> item.kind() == Version.UpdateKind.MAJOR).count();
        var minor = updates.stream().filter(item -> item.kind() == Version.UpdateKind.MINOR).count();
        var patch = updates.size() - major - minor;
        var title = updates.isEmpty() ? this.text("summary.none") : this.text("summary.updates", updates.size());
        var detail = new ArrayList<String>();
        if (major > 0) detail.add(this.text("summary.major", major));
        if (minor > 0) detail.add(this.text("summary.minor", minor));
        if (patch > 0) detail.add(this.text("summary.patch", patch));
        var checked = packages.stream().filter(item -> item.latest() != null).count();
        var subtitle = detail.isEmpty() ? this.text("summary.checked", checked) : String.join("  ·  ", detail);
        var symbol = updates.isEmpty() ? Icons.CHECK : Icons.ARROW_UP;

        if (this.operation == Operation.SCANNING) {
            title = this.text("summary.scanning");
            subtitle = this.text("summary.scanningDetail");
            symbol = Icons.REFRESH;
        } else if (this.operation == Operation.UPGRADING) {
            title = this.text("summary.upgrading");
            subtitle = this.activity.isEmpty() ? this.text("summary.verifying") : this.activity.getLast();
            symbol = Icons.ARROW_UP;
        } else if (!this.scanError.isEmpty() || !this.report().errors().isEmpty()) {
            title = updates.isEmpty() ? this.text("summary.scanIssue") : title;
            subtitle = this.text("summary.seeActivity");
            symbol = Icons.WARNING;
        } else if (this.lastScan != null && this.report().available().isEmpty()) {
            title = this.text("summary.noManagers");
            subtitle = this.text("summary.addToPath");
            symbol = Icons.WARNING;
        }

        var statusTitle = title;
        var statusDetail = subtitle;
        var statusMark = symbol;
        var style = empty ? TRANSPARENT.padding(8) : TRANSPARENT.padding(8).rounded(6).background(palette.well());
        ui.container(ui.availableWidth(), SUMMARY_HEIGHT, style, () -> ui.row(8, () -> {
            if (empty) ui.column(24, 0, () -> {
                ui.space(7);
                ui.icon(statusMark, 18, ui.theme().muted());
            });
            else mark(ui, 32, statusMark, palette.highlight(), palette.blue(), this.operation == Operation.SCANNING);
            ui.column(ui.availableWidth(), 0, () -> {
                ui.label(statusTitle, 13, !empty, empty ? ui.theme().muted() : ui.theme().text(), 17);
                ui.label(statusDetail, 12, false, ui.theme().muted(), 15);
            });
        }));
    }

    private void packageList(Ui ui, Palette palette, List<GlobalPackage> rows, Runnable empty, float maxHeight) {
        var candidates = rows.stream().filter(GlobalPackage::upgradable).toList();
        var allSelected = !candidates.isEmpty()
                && candidates.stream().allMatch(item -> this.selected.contains(item.key()));
        var showFooter = !candidates.isEmpty() || !this.selected.isEmpty();
        var menuHeight = showFooter && !this.busy() ? METRICS.controlHeight() + PANEL_GAP : 0;
        var footerHeight = showFooter ? ui.theme().metrics().controlHeight() + 8 : 0;
        var available = maxHeight - menuHeight - footerHeight;
        var tableHeight = rows.isEmpty() ? Math.max(SUMMARY_HEIGHT, available * 0.48f)
                : TABLE_HEADER + rows.size() * PACKAGE_ROW;
        // Show whole rows when the viewport is at rest. Wheel and trackpad scrolling remain continuous.
        if (!rows.isEmpty() && available >= TABLE_HEADER + PACKAGE_ROW) {
            available = TABLE_HEADER + (float) Math.floor((available - TABLE_HEADER) / PACKAGE_ROW) * PACKAGE_ROW;
        }
        var contents = Math.min(tableHeight, available);
        var height = contents + menuHeight + footerHeight;

        ui.container(ui.availableWidth(), height, TRANSPARENT, () -> {
            if (menuHeight > 0) {
                ui.row(0, () -> this.selectionMenu(ui, candidates, allSelected));
                ui.space(PANEL_GAP);
            }
            if (rows.isEmpty()) {
                var width = Math.min(ui.availableWidth(), 260);
                ui.space(Math.max(0, (contents - SUMMARY_HEIGHT) / 2));
                ui.row(0, () -> {
                    ui.space((ui.availableWidth() - width) / 2);
                    ui.column(width, 0, empty);
                });
                ui.space(Math.max(0, (contents - SUMMARY_HEIGHT) / 2));
            } else this.packageTable(ui, palette, rows, !candidates.isEmpty(), contents);
            if (showFooter) this.selectionFooter(ui);
        });
    }

    private void selectionMenu(Ui ui, List<GlobalPackage> candidates, boolean allSelected) {
        var label = this.text("menu.actions");
        var width = ui.buttonWidth(label, Icons.CHEVRON_DOWN) + 12;
        var menu = this.menus.selection(candidates.size(), this.selected.size(), allSelected);
        ui.space(Math.max(0, ui.availableWidth() - width));
        ui.column(width, 0, () -> {
            switch (menu.action(ui.menu("selection", label, menu.labels()))) {
                case SELECT_VISIBLE -> candidates.forEach(item -> this.setSelected(item, true));
                case CLEAR_VISIBLE -> candidates.forEach(item -> this.setSelected(item, false));
                case CLEAR_ALL -> this.selected.clear();
                case null -> {}
                default -> throw new IllegalStateException("Unexpected selection command");
            }
        });
    }

    private void emptyList(Ui ui) {
        var message = this.operation == Operation.SCANNING ? this.text("empty.scanning")
                : !this.search.text().isBlank() ? this.text("empty.search")
                : this.view == View.INSTALLED ? this.text("empty.installed")
                : this.text("empty.updates");
        ui.label(message, 13, false, ui.theme().muted(), SUMMARY_HEIGHT);
    }

    private void selectionFooter(Ui ui) {
        ui.space(8);
        ui.row(0, () -> {
            var buttonWidth = ui.buttonWidth(this.text("selection.upgrade"), Icons.ARROW_UP);
            ui.column(ui.availableWidth() - buttonWidth, 0,
                    () -> ui.label(this.text("selection.count", this.selected.size()), 13, false,
                            ui.theme().muted(), ui.theme().metrics().controlHeight()));
            if (ui.button(this.text("selection.upgrade"), ButtonVariant.PRIMARY, Icons.ARROW_UP,
                    !this.busy() && !this.selected.isEmpty())) {
                this.confirmUpdates(this.report().items().stream()
                        .filter(item -> this.selected.contains(item.key())).toList());
            }
        });
    }

    private void packageTable(Ui ui, Palette palette, List<GlobalPackage> rows,
            boolean showUpdates, float height) {
        var widths = PackageColumns.fit(ui.availableWidth(), showUpdates);
        var muted = ui.theme().muted();
        ui.container(ui.availableWidth(), TABLE_HEADER, ContainerStyle.column().rounded(8).background(palette.well()),
                () -> widths.show(ui, () -> widths.alignName(ui,
                        () -> ui.label(this.text("column.package"), 12, true, muted, TABLE_HEADER)),
                        () -> ui.label(this.text("column.source"), 12, true, muted, TABLE_HEADER),
                        () -> ui.label(this.text("column.current"), 12, true, muted, TABLE_HEADER),
                        () -> ui.label(this.text("column.target"), 12, true, muted, TABLE_HEADER),
                        () -> ui.label(this.text("column.status"), 12, true, muted, TABLE_HEADER)));
        ui.virtualList(this.packagesScroll, height - TABLE_HEADER, PACKAGE_ROW, rows.size(),
                index -> rows.get(index).key(), index -> {
                    this.packageRow(ui, rows.get(index), widths);
                    if (index + 1 < rows.size()) ui.separator();
                });
    }

    private List<GlobalPackage> visiblePackages(List<GlobalPackage> packages) {
        var query = this.search.text().strip().toLowerCase(Locale.ROOT);
        return packages.stream()
                .filter(item -> this.view == View.INSTALLED || item.upgradable())
                .filter(item -> item.name().toLowerCase(Locale.ROOT).contains(query))
                .toList();
    }

    private void packageRow(Ui ui, GlobalPackage item, PackageColumns widths) {
        var theme = ui.theme();
        float height = PACKAGE_ROW - 1;
        var canUpdate = item.upgradable() && !this.busy();
        var menu = this.menus.packageRow(canUpdate);
        var action = ui.contextMenu(item.key(), height, menu.labels(),
                () -> widths.show(ui, () -> {
                    if (canUpdate) {
                        var checked = this.selected.contains(item.key());
                        var next = ui.checkbox(item.name(), checked, height);
                        if (next != checked) {
                            this.setSelected(item, next);
                            ui.requestFrameAfter(1);
                        }
                    } else {
                        widths.alignName(ui, () -> ui.label(item.name(), 13, false, theme.text(), height));
                    }
                }, () -> ui.label(item.manager().command, 13, false, theme.muted(), height),
                        () -> ui.label(item.current() == null ? this.text("status.unknown") : item.current(),
                                13, false, theme.text(), height),
                        () -> ui.label(item.upgradable() ? item.latest() : "—", 13, item.upgradable(),
                                item.upgradable() ? theme.text() : theme.muted(), height),
                        () -> this.packageStatus(ui, item, height)));
        switch (menu.action(action)) {
            case COPY_NAME -> ui.copyText(item.name());
            case UPDATE_PACKAGE -> this.confirmUpdates(List.of(item));
            case null -> {}
            default -> throw new IllegalStateException("Unexpected package command");
        }
    }

    private void packageStatus(Ui ui, GlobalPackage item, float height) {
        if (item.upgradable() || item.error() != null) {
            ui.space((height - 24) / 2);
            if (item.error() != null) ui.badge(this.text("status.error"), Tone.DANGER);
            else switch (item.kind()) {
                case MAJOR -> ui.badge(this.text("status.major"), Tone.WARNING);
                case MINOR -> ui.badge(this.text("status.minor"), Tone.INFO);
                case PATCH -> ui.badge(this.text("status.patch"), Tone.SUCCESS);
            }
            return;
        }

        String label = item.skip() == null
                ? item.atLatestStableVersion() ? this.text("status.current") : this.text("status.noStable")
                : switch (item.skip()) {
                    case PACKAGE_MANAGER -> this.text("status.manager");
                    case PRERELEASE -> this.text("status.prerelease");
                    case UNSUPPORTED -> this.text("status.unsupported");
                    case CUSTOM_SOURCE -> this.text("status.custom");
                };
        ui.label(label, 12, false, ui.theme().muted(), height);
    }

    /// One grid for both headings and rows. The last column leaves room for the overlay thumb.
    private record PackageColumns(float name, float source, float version, float status, boolean targets) {
        private static final float INSET = 8;
        private static final float TRAILING = 16;

        static PackageColumns fit(float width, boolean targets) {
            var source = Math.clamp(width * 0.12f, 58, 110);
            var version = Math.clamp(width * 0.14f, 72, 132);
            var status = Math.clamp(width * 0.16f, 100, 140);
            var name = width - INSET - TRAILING - source - status - version * (targets ? 2 : 1);
            return new PackageColumns(name, source, version, status, targets);
        }

        void alignName(Ui ui, Runnable label) {
            ui.row(0, () -> {
                ui.space(this.targets ? 24 : 0);
                label.run();
            });
        }

        void show(Ui ui, Runnable name, Runnable source, Runnable current, Runnable target, Runnable status) {
            ui.row(0, () -> {
                ui.space(INSET);
                cell(ui, this.name, name);
                cell(ui, this.source, source);
                cell(ui, this.version, current);
                if (this.targets) cell(ui, this.version, target);
                ui.column(this.status, 0, status);
            });
        }

        private static void cell(Ui ui, float width, Runnable content) {
            ui.column(width, 0, () -> ui.column(ui.availableWidth() - 12, 0, content));
        }
    }

    private void showActivity(Ui ui, Palette palette, float height) {
        var lines = new ArrayList<String>();
        if (!this.scanError.isEmpty()) lines.add(this.scanError);
        lines.addAll(this.report().errors());
        lines.addAll(this.activity);

        var copyWidth = ui.buttonWidth(this.text("activity.copy"), Icons.COPY);
        var copySpace = lines.isEmpty() ? 0 : copyWidth + 10;
        ui.container(ui.availableWidth(), HEADER_HEIGHT, TRANSPARENT, () -> ui.row(0, () -> {
            ui.column(ui.availableWidth() - copySpace, 0, () -> {
                if (this.upgradeSummary != null) {
                    var summary = this.upgradeSummary;
                    var label = summary.interrupted ? this.text("activity.interrupted")
                            : this.text("activity.result", summary.succeeded, summary.failed);
                    ui.label(label, 13, false, ui.theme().muted(), HEADER_HEIGHT);
                } else if (this.operation == Operation.UPGRADING) {
                    ui.label(this.text("summary.upgrading"), 13, false, ui.theme().muted(), HEADER_HEIGHT);
                }
            });
            if (!lines.isEmpty()) {
                ui.space(10);
                ui.column(ui.availableWidth(), 0, () -> {
                    ui.space((HEADER_HEIGHT - ui.theme().metrics().controlHeight()) / 2);
                    ui.copyButton(this.text("activity.copy"), String.join("\n", lines));
                });
            }
        }));
        var logHeight = lines.isEmpty() ? 64 : height - HEADER_HEIGHT - PANEL_GAP;
        ui.container(ui.availableWidth(), logHeight, palette.card(12, 6), () -> {
            if (lines.isEmpty()) {
                ui.row(12, () -> {
                    mark(ui, 32, Icons.LIST, palette.highlight(), palette.blue());
                    ui.column(ui.availableWidth(), 0, () -> {
                        ui.label(this.text("activity.empty"), 13, true, ui.theme().text(), 18);
                        ui.label(this.text("activity.detail"), 13, false, ui.theme().muted(), 19);
                    });
                });
                return;
            }
            ui.scroll(this.activityScroll, logHeight - 24, new ScrollOptions(ScrollOptions.Scrollbar.HOVER, true), () -> {
                for (var line : lines) {
                    ui.paragraph(line, 13, ui.theme().text());
                }
            });
        });
    }

    private static void mark(Ui ui, float size, Icon icon, int fill, int ink) {
        mark(ui, size, icon, fill, ink, false);
    }

    private static void mark(Ui ui, float size, Icon icon, int fill, int ink, boolean spinning) {
        var iconSize = 16;
        var inset = (size - iconSize) / 2;
        ui.container(size, size, ContainerStyle.column().rounded(6).padding(inset).background(fill), () -> {
            if (spinning) ui.spinningIcon(icon, iconSize, ink, 1.15);
            else ui.icon(icon, iconSize, ink);
        });
    }

    private void confirmUpdates(List<GlobalPackage> items) {
        this.pendingUpdates = items;
        this.confirmationScroll.offset(0);
        this.confirmation.open();
    }

    private void confirm(Ui ui) {
        if (!this.confirmation.isOpen()) {
            this.pendingUpdates = List.of();
            return;
        }
        var items = this.pendingUpdates;
        ui.dialog(this.confirmation, this.text("confirm.title", items.size()), () -> {
            long majors = items.stream().filter(item -> item.kind() == Version.UpdateKind.MAJOR).count();
            if (majors > 0) ui.badge(this.text("confirm.major", majors), Tone.WARNING);
            var rowHeight = 44;
            ui.virtualList(this.confirmationScroll, Math.min(176, rowHeight * items.size()), rowHeight,
                    items.size(), index -> items.get(index).key(), index -> {
                        var item = items.get(index);
                        ui.column(ui.availableWidth() - 16, 0, () -> {
                            ui.label(item.name(), 13, true, ui.theme().text(), 21);
                            ui.label(item.manager().command + "    " + item.current() + " → " + item.latest(),
                                    13, false, ui.theme().muted(), 19);
                        });
                        if (index + 1 < items.size()) ui.separator();
                    });
            ui.row(8, () -> {
                ui.space(ui.availableWidth() - ui.buttonWidth(this.text("confirm.cancel"), null) - ui.buttonWidth(this.text("confirm.apply"), null) - 16);
                if (ui.button(this.text("confirm.cancel"), ButtonVariant.SECONDARY)) this.confirmation.close();
                if (ui.button(this.text("confirm.apply"), ButtonVariant.PRIMARY, !this.busy() && !items.isEmpty())) {
                    this.confirmation.close();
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

    private void setSelected(GlobalPackage item, boolean value) {
        if (value) this.selected.add(item.key());
        else this.selected.remove(item.key());
    }

    private void scan() {
        this.operation = Operation.SCANNING;
        this.scanError = "";
        this.worker.submit(() -> {
            try {
                var environment = DesktopEnvironment.resolve(this.home, System.getenv());
                this.packageService = new PackageService(new CommandLauncher(this.home, environment));
                var result = this.packageService.scan();
                var items = result.items().stream().sorted(Comparator.comparing(GlobalPackage::name)
                        .thenComparing(GlobalPackage::manager)).toList();
                this.events.add(() -> this.applyScan(new PackageService.Scan(items, result.errors(), result.available())));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                this.events.add(() -> this.scanFailed(e));
            } catch (Exception e) {
                this.events.add(() -> this.scanFailed(e));
            }
        });
    }

    private void applyScan(PackageService.Scan result) {
        this.lastScan = result;
        if (this.manager != null && !result.available().contains(this.manager)) {
            this.manager = null;
            this.packagesScroll.offset(0);
        }
        this.selected.clear();
        for (var item : result.items()) {
            if (item.upgradable() && item.kind() != Version.UpdateKind.MAJOR) this.setSelected(item, true);
        }
        this.operation = Operation.IDLE;
    }

    private void scanFailed(Exception failure) {
        this.lastScan = null;
        this.manager = null;
        this.packagesScroll.offset(0);
        this.selected.clear();
        this.scanError = failure.toString();
        this.operation = Operation.IDLE;
    }

    private void upgrade(List<GlobalPackage> items) {
        this.operation = Operation.UPGRADING;
        this.view = View.ACTIVITY;
        this.activity.clear();
        this.activityScroll.offset(0);
        this.upgradeSummary = null;
        this.worker.submit(() -> {
            try {
                var result = this.packageService.upgrade(items, line -> this.events.add(() -> {
                    this.activity.add(line);
                    this.activityScroll.offset(Float.MAX_VALUE);
                }));
                this.events.add(() -> this.finishUpgrade(new UpgradeSummary(result.succeeded(), result.failures().size(), false)));
            } catch (Exception e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                this.events.add(() -> {
                    this.activity.add(e.toString());
                    this.finishUpgrade(new UpgradeSummary(0, 0, true));
                });
            }
        });
    }

    private void finishUpgrade(UpgradeSummary summary) {
        this.upgradeSummary = summary;
        this.scan();
    }

}
