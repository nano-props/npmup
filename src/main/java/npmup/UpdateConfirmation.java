package npmup;

import java.util.List;
import java.util.function.Consumer;
import niui.ButtonVariant;
import niui.Tone;
import niui.Ui;

/// Shared confirmation for individual and bulk upgrades.
final class UpdateConfirmation {
    private static final Object CONFIRMATION = new Object();
    private static final Object CONFIRMATION_ITEMS = new Object();
    private List<GlobalPackage> pendingUpdates = List.of();

    void open(Ui ui, List<GlobalPackage> items) {
        this.pendingUpdates = items;
        ui.scrollTo(CONFIRMATION_ITEMS, 0);
        ui.openDialog(CONFIRMATION);
    }

    void show(Ui ui, Messages messages, boolean busy, Consumer<List<GlobalPackage>> upgrade) {
        if (!ui.isDialogOpen(CONFIRMATION)) {
            this.pendingUpdates = List.of();
            return;
        }
        var items = this.pendingUpdates;
        ui.dialog(CONFIRMATION, messages.get("confirm.title", items.size()), () -> {
            long majors = items.stream().filter(item -> item.kind() == Version.UpdateKind.MAJOR).count();
            if (majors > 0) ui.badge(messages.get("confirm.major", majors), Tone.WARNING);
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
                if (ui.button(messages.get("confirm.cancel"), ButtonVariant.SECONDARY)) ui.closeDialog(CONFIRMATION);
                if (ui.button(messages.get("confirm.apply"), ButtonVariant.PRIMARY, !busy && !items.isEmpty())) {
                    ui.closeDialog(CONFIRMATION);
                    upgrade.accept(items);
                }
            });
        });
    }
}
