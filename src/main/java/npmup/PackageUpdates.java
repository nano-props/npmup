package npmup;

import static npmup.AppPalette.METRICS;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import niui.ButtonVariant;
import niui.Container.Alignment;
import niui.Tone;
import niui.Ui;
import niui.icons.Icons;
import org.jspecify.annotations.Nullable;

/// A compact update queue above the installed inventory.
final class PackageUpdates {
    private record UpdateTarget(GlobalPackage.Key key, @Nullable String installed, @Nullable String latest, @Nullable Path path) {
        static UpdateTarget of(GlobalPackage item) {
            return new UpdateTarget(item.key(), item.current(), item.latest(), item.details().path());
        }
    }

    private static final Object LIST = new Object();
    private static final Object SECTION = new Object();
    private static final float PADDING = 8, HEADER = 26, ROW = 28, CHECKBOX = 24, NAME_INSET = 9;
    private final Set<UpdateTarget> selected = new HashSet<>();
    private final BiConsumer<Ui, List<GlobalPackage>> confirm;
    private final BiConsumer<Ui, GlobalPackage> inspect;
    private Messages messages;
    private PackageMenus menus;

    PackageUpdates(Messages messages, PackageMenus menus, BiConsumer<Ui, List<GlobalPackage>> confirm,
            BiConsumer<Ui, GlobalPackage> inspect) {
        this.messages = messages;
        this.menus = menus;
        this.confirm = confirm;
        this.inspect = inspect;
    }

    void localize(Messages messages, PackageMenus menus) {
        this.messages = messages;
        this.menus = menus;
    }

    void reconcile(List<GlobalPackage> inventory, boolean retainSelection) {
        if (retainSelection) {
            var available = inventory.stream().filter(GlobalPackage::upgradable).map(UpdateTarget::of).toList();
            this.selected.retainAll(Set.copyOf(available));
        } else {
            this.selected.clear();
            for (var item : inventory) {
                if (item.upgradable() && item.kind() != Version.UpdateKind.MAJOR) this.setSelected(item, true);
            }
        }
    }

    void resetScroll(Ui ui) { ui.scrollTo(LIST, 0); }

    private String text(String key, @Nullable Object... values) { return this.messages.get(key, values); }

    float show(Ui ui, AppPalette palette, List<GlobalPackage> visible, float availableHeight, boolean busy) {
        var candidates = visible.stream().filter(GlobalPackage::upgradable).toList();
        if (candidates.isEmpty()) return 0;
        var chrome = 2 * PADDING + METRICS.controlHeight() + HEADER + 1;
        var visibleRows = Math.min(candidates.size(), Math.clamp((int) ((availableHeight * 0.44f - chrome) / ROW), 1, 4));
        var tableHeight = visibleRows * ROW;
        var height = chrome + tableHeight;
        ui.key(SECTION, () -> ui.column().height(height).padding(PADDING).rounded(8).background(palette.well()).children(() -> {
            this.toolbar(ui, candidates, busy);
            var columns = Columns.fit(ui.availableWidth());
            this.tableHeader(ui, columns, candidates, busy);
            ui.separator();
            ui.virtualList(LIST, tableHeight, ROW, candidates.size(), index -> candidates.get(index).key(), index -> {
                this.packageRow(ui, columns, candidates.get(index), busy);
                if (index + 1 < candidates.size()) ui.separator();
            });
        }));
        return height;
    }

    private void toolbar(Ui ui, List<GlobalPackage> candidates, boolean busy) {
        var selection = candidates.stream().filter(this::isSelected).toList();
        var count = this.text("selection.count", selection.size());
        ui.row().height(METRICS.controlHeight()).gap(8).alignItems(Alignment.CENTER).children(() -> {
            ui.column().fillWidth().children(() ->
                    ui.label(this.text("updates.count", candidates.size()), 14, true, ui.theme().text(), METRICS.controlHeight()));
            ui.column().width(ui.buttonWidth(count, null)).children(() ->
                    ui.label(count, 12, false, ui.theme().muted(), METRICS.controlHeight()));
            if (ui.button(this.text("selection.upgrade"), ButtonVariant.PRIMARY, Icons.ARROW_UP,
                    !busy && !selection.isEmpty())) this.confirm.accept(ui, selection);
        });
    }

    private void tableHeader(Ui ui, Columns columns, List<GlobalPackage> candidates, boolean busy) {
        columns.show(ui, () -> ui.row().children(() -> {
            var all = candidates.stream().allMatch(this::isSelected);
            if (busy) ui.space(CHECKBOX);
            else ui.column().width(CHECKBOX).children(() -> {
                var checked = ui.checkbox("", all, HEADER);
                if (checked != all) {
                    for (var item : candidates) this.setSelected(item, checked);
                    ui.requestFrameAfter(1);
                }
            });
            ui.space(NAME_INSET);
            this.heading(ui, "column.package");
        }), () -> this.heading(ui, "column.source"), () -> this.heading(ui, "column.current"),
                () -> this.heading(ui, "column.target"), () -> this.heading(ui, "column.status"));
    }

    private void heading(Ui ui, String key) {
        ui.label(this.text(key), 12, true, ui.theme().muted(), HEADER);
    }

    private void packageRow(Ui ui, Columns columns, GlobalPackage item, boolean busy) {
        var menu = this.menus.packageRow(!busy);
        var height = ROW - 1;
        var action = ui.contextMenu(item.key(), menu.labels(), () -> columns.show(ui, () -> ui.row().children(() -> {
            if (busy) ui.space(CHECKBOX);
            else ui.column().width(CHECKBOX).children(() -> {
                var checked = this.isSelected(item);
                var next = ui.checkbox("", checked, height);
                if (next != checked) {
                    this.setSelected(item, next);
                    ui.requestFrameAfter(1);
                }
            });
            ui.column().children(() -> {
                ui.space((height - METRICS.rowHeight()) / 2);
                if (ui.navItem(item.name(), false)) this.inspect.accept(ui, item);
            });
        }), () -> ui.label(item.manager().command, 13, false, ui.theme().muted(), height),
                () -> ui.label(Objects.requireNonNull(item.current()), 13, false, ui.theme().muted(), height),
                () -> ui.label(Objects.requireNonNull(item.latest()), 13, true, ui.theme().text(), height), () -> {
                    ui.space((height - 24) / 2);
                    switch (Objects.requireNonNull(item.kind())) {
                        case MAJOR -> ui.badge(this.text("status.major"), Tone.WARNING);
                        case MINOR -> ui.badge(this.text("status.minor"), Tone.INFO);
                        case PATCH -> ui.badge(this.text("status.patch"), Tone.SUCCESS);
                    }
                }));
        switch (menu.action(action)) {
            case COPY_NAME -> ui.copyText(item.name());
            case UPDATE_PACKAGE -> this.confirm.accept(ui, List.of(item));
            case null -> {}
        }
    }

    private void setSelected(GlobalPackage item, boolean value) {
        var target = UpdateTarget.of(item);
        if (value) this.selected.add(target);
        else this.selected.remove(target);
    }

    private boolean isSelected(GlobalPackage item) { return this.selected.contains(UpdateTarget.of(item)); }

    /// Shares column widths across the headings and the scrolling rows.
    private record Columns(float name, float source, float version, float status) {
        static Columns fit(float width) {
            var source = Math.clamp(width * 0.12f, 58, 110);
            var version = Math.clamp(width * 0.14f, 72, 132);
            var status = Math.clamp(width * 0.16f, 100, 140);
            return new Columns(width - source - 2 * version - status - 16, source, version, status);
        }

        void show(Ui ui, Runnable name, Runnable source, Runnable current, Runnable target, Runnable status) {
            ui.row().children(() -> {
                ui.column().width(this.name).children(name);
                ui.column().width(this.source).children(source);
                ui.column().width(this.version).children(current);
                ui.column().width(this.version).children(target);
                ui.column().width(this.status).children(status);
            });
        }
    }
}
