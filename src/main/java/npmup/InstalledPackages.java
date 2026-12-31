package npmup;

import static npmup.AppPalette.METRICS;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import niui.ButtonVariant;
import niui.ScrollOptions;
import niui.Tone;
import niui.Ui;
import niui.icons.Icons;
import org.jspecify.annotations.Nullable;

/// The installed-package list, its inspector and the single-package removal dialog.
final class InstalledPackages {
    private static final float DETAILS_GAP = 14;
    private static final ScrollOptions LIST_SCROLL = new ScrollOptions(ScrollOptions.Scrollbar.HOVER, true);
    private static final Comparator<GlobalPackage> LIST_ORDER = Comparator.comparing(GlobalPackage::manager)
            .thenComparing(GlobalPackage::name);

    private static final Object SECTION = new Object();
    private static final Object LIST = new Object();
    private static final Object DETAILS = new Object();
    private static final Object REMOVAL = new Object();
    private final PathDisplay paths;
    private final BiConsumer<Ui, GlobalPackage> confirmUpdate;
    private final Consumer<GlobalPackage> removePackage;
    private GlobalPackage.@Nullable Key inspectedPackage;
    private int inspectedIndex;
    private @Nullable GlobalPackage pendingRemoval;
    private Messages messages;
    private PackageMenus menus;

    InstalledPackages(Messages messages, PackageMenus menus, PathDisplay paths, BiConsumer<Ui, GlobalPackage> confirmUpdate,
            Consumer<GlobalPackage> removePackage) {
        this.messages = messages;
        this.menus = menus;
        this.paths = paths;
        this.confirmUpdate = confirmUpdate;
        this.removePackage = removePackage;
    }

    void localize(Messages messages, PackageMenus menus) {
        this.messages = messages;
        this.menus = menus;
    }

    void resetListScroll(Ui ui) {
        ui.scrollTo(LIST, 0);
        this.inspectedIndex = 0;
    }

    private String text(String key, @Nullable Object... values) { return this.messages.get(key, values); }

    void show(Ui ui, AppPalette palette, List<GlobalPackage> rows, List<GlobalPackage> inventory, float height,
            boolean busy) {
        var ordered = rows.stream().sorted(LIST_ORDER).toList();
        var index = this.selectedIndex(ordered);
        var item = ordered.get(index);
        this.inspect(ui, item, index);
        var listWidth = Math.round(ui.availableWidth() * 0.45f);
        ui.key(SECTION, () -> ui.row().children(() -> {
            ui.column().width(listWidth).children(() -> this.packageList(ui, palette, ordered, height, busy));
            ui.space(6);
            ui.column().width(1).height(height).background(ui.theme().border()).children(() -> {});
            ui.space(DETAILS_GAP);
            ui.column().children(() -> this.packageDetails(ui, palette, item, inventory, height, busy));
        }));
    }

    private void packageList(Ui ui, AppPalette palette, List<GlobalPackage> rows, float height, boolean busy) {
        ui.scroll(LIST, height, LIST_SCROLL, () -> ui.column().children(() -> {
            for (var index = 0; index < rows.size(); index++) {
                this.installedRow(ui, palette, rows.get(index), index, busy);
            }
        }));
    }

    private int selectedIndex(List<GlobalPackage> rows) {
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index).key().equals(this.inspectedPackage)) return index;
        }
        return Math.min(this.inspectedIndex, rows.size() - 1);
    }

    private void installedRow(Ui ui, AppPalette palette, GlobalPackage item, int index, boolean busy) {
        var menu = this.menus.packageRow(item.upgradable() && !busy);
        var detail = item.manager().command + "  " + this.version(item.current());
        var description = item.details().description();
        var subtitle = description == null || description.isBlank() ? this.statusText(item) : description;
        var action = ui.contextMenu(item.key(), menu.labels(), () -> {
            var graphic = new Ui.LeadingGraphic.Image(palette.managerLogos().image(item.manager()));
            if (ui.navItem(item.name(), subtitle, graphic, detail,
                    item.key().equals(this.inspectedPackage))) {
                this.inspect(ui, item, index);
            }
        });
        ui.separator();
        switch (menu.action(action)) {
            case COPY_NAME -> ui.copyText(item.name());
            case UPDATE_PACKAGE -> this.confirmUpdate.accept(ui, item);
            case null -> {}
            default -> throw new IllegalStateException("Unexpected package command");
        }
    }

    void inspect(Ui ui, GlobalPackage item) {
        if (item.key().equals(this.inspectedPackage)) return;
        this.inspectedPackage = item.key();
        ui.scrollTo(DETAILS, 0);
        ui.requestFrameAfter(1);
    }

    private void inspect(Ui ui, GlobalPackage item, int index) {
        this.inspectedIndex = index;
        this.inspect(ui, item);
    }

    private void packageDetails(Ui ui, AppPalette palette, GlobalPackage item, List<GlobalPackage> inventory,
            float height, boolean busy) {
        var details = item.details();
        var footerHeight = item.removable() ? 110 : 0;
        ui.key(item.key(), () -> ui.scroll(DETAILS, height - footerHeight, () -> {
            ui.column().width(ui.availableWidth() - 12).children(() -> {
                ui.space(6);
                ui.row().gap(10).children(() -> {
                    ui.column().width(42).height(42).rounded(6).padding(11).background(palette.highlight()).children(() ->
                            ui.image(palette.managerLogos().image(item.manager()), 20, 20));
                    ui.column().children(() -> {
                        ui.label(item.name(), 20, true, ui.theme().text(), 24);
                        ui.label(this.statusText(item), 12, false, ui.theme().muted(), 18);
                    });
                });
                if (details.description() != null && !details.description().isBlank()) {
                    ui.space(8);
                    ui.paragraph(details.description(), 13, ui.theme().muted());
                }
                ui.space(DETAILS_GAP);
                var fields = new ArrayList<Ui.Detail>();
                fields.add(new Ui.Detail(this.text("column.source"), item.manager().command));
                fields.add(new Ui.Detail(this.text("column.current"), this.version(item.current())));
                fields.add(new Ui.Detail(this.text("column.target"), this.version(item.latest())));
                if (details.license() != null) fields.add(new Ui.Detail(this.text("details.license"), details.license()));
                if (details.path() != null) fields.add(new Ui.Detail(this.text("details.path"), this.paths.format(details.path())));
                ui.descriptionList(fields);
                this.homepage(ui, details.homepage());
                var npmPage = item.npmPage();
                if (npmPage != null) this.externalLink(ui, this.text("details.npm"), npmPage);
                if (item.upgradable()) {
                    ui.space(6);
                    if (ui.button(this.text("confirm.apply"), ButtonVariant.SECONDARY, Icons.ARROW_UP, !busy)) {
                        this.confirmUpdate.accept(ui, item);
                    }
                }
                this.detailsHeading(ui, "details.dependencies");
                var dependencies = details.dependencies();
                if (dependencies == null) ui.paragraph(this.text("details.unavailable"), 13, ui.theme().muted());
                else if (dependencies.isEmpty()) ui.paragraph(this.text("details.noDependencies"), 13, ui.theme().muted());
                else for (var dependency : dependencies) {
                    ui.paragraph(dependency.name() + "  " + dependency.range(), 13, ui.theme().text());
                }
                this.detailsHeading(ui, "details.dependents");
                var dependents = inventory.stream().filter(other -> other.manager() == item.manager()
                        && !other.key().equals(item.key()) && other.details().dependencies() != null
                        && other.details().dependencies().stream().anyMatch(dep -> dep.name().equals(item.name()))).toList();
                if (dependents.isEmpty()) ui.paragraph(this.text("details.noDependents"), 13, ui.theme().muted());
                else for (var dependent : dependents) ui.paragraph(dependent.name(), 13, ui.theme().text());
                if (!item.removable()) {
                    this.detailsHeading(ui, "remove.action");
                    ui.paragraph(this.text(item.managerPackage() ? "remove.protected" : "remove.unverified"),
                            13, ui.theme().muted());
                }
                ui.space(8);
            });
        }));
        if (item.removable()) this.removalFooter(ui, palette, item, busy);
    }

    private void detailsHeading(Ui ui, String key) {
        ui.space(12);
        ui.separator();
        ui.space(10);
        ui.caption(this.text(key));
        ui.space(4);
    }

    private void homepage(Ui ui, @Nullable String value) {
        if (value == null) return;
        URI uri;
        try {
            uri = URI.create(value.strip());
        } catch (IllegalArgumentException e) {
            return;
        }
        if (uri.getHost() == null || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) return;
        this.externalLink(ui, this.text("details.homepage", uri.getHost()), uri);
    }

    private void externalLink(Ui ui, String label, URI uri) {
        if (ui.button(label, ButtonVariant.LINK, Icons.EXTERNAL_LINK, true)) {
            try {
                new ProcessBuilder("/usr/bin/open", uri.toASCIIString()).start();
            } catch (IOException e) {
                ui.toast(this.text("details.openFailure"), Tone.DANGER);
            }
        }
    }

    private void removalFooter(Ui ui, AppPalette palette, GlobalPackage item, boolean busy) {
        var command = item.manager().removalCommand(item.name());
        ui.separator();
        ui.space(8);
        ui.column().height(58).padding(6).rounded(6).background(palette.well()).children(() -> {
            ui.row().gap(6).children(() -> {
                var copy = this.text("remove.copy");
                var width = ui.buttonWidth(copy, Icons.COPY);
                ui.column().width(ui.availableWidth() - width - 6).children(() ->
                        ui.label(this.text("remove.command"), 12, true, ui.theme().muted(), METRICS.controlHeight()));
                ui.copyButton(copy, command);
            });
            ui.label(command, 12, false, ui.theme().text(), 18);
        });
        ui.space(8);
        if (ui.button(this.text("remove.action"), ButtonVariant.DANGER, Icons.TRASH, !busy)) {
            this.pendingRemoval = item;
            ui.openDialog(REMOVAL);
        }
    }

    private String version(@Nullable String version) { return version == null ? this.text("status.unknown") : version; }

    private String statusText(GlobalPackage item) {
        if (item.error() != null) return this.text("status.error");
        if (item.upgradable()) return this.text("details.update", item.latest());
        if (item.skip() == null && item.latest() == null) return this.text("details.unchecked");
        return item.skip() == null
                ? item.atLatestStableVersion() ? this.text("status.current") : this.text("status.noStable")
                : switch (item.skip()) {
                    case PACKAGE_MANAGER -> this.text("status.manager");
                    case PRERELEASE -> this.text("status.prerelease");
                    case UNSUPPORTED -> this.text("status.unsupported");
                    case CUSTOM_SOURCE -> this.text("status.custom");
                };
    }

    void confirmRemoval(Ui ui, boolean busy) {
        var item = this.pendingRemoval;
        if (item == null || !ui.isDialogOpen(REMOVAL)) {
            this.pendingRemoval = null;
            return;
        }
        ui.dialog(REMOVAL, this.text("remove.title", item.name()), () -> {
            ui.paragraph(this.text("remove.confirm", item.manager().command), 13, ui.theme().muted());
            ui.paragraph(item.manager().removalCommand(item.name()), 13, ui.theme().text());
            ui.row().fillWidth().gap(8).children(() -> {
                var cancel = this.text("confirm.cancel");
                var remove = this.text("remove.action");
                ui.spacer();
                if (ui.button(cancel, ButtonVariant.SECONDARY)) ui.closeDialog(REMOVAL);
                if (ui.button(remove, ButtonVariant.DANGER, !busy)) {
                    ui.closeDialog(REMOVAL);
                    this.removePackage.accept(item);
                }
            });
        });
    }

}
