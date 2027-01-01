package npmup;

import java.util.ArrayList;
import java.util.List;
import niui.ChoiceList;
import niui.Ui;
import niui.icons.Icons;
import org.jspecify.annotations.Nullable;

/// Keeps the selected manager stable as discovery and localization change the choices.
final class PackageScope {
    private int choice;
    private List<PackageManager> available = List.of();
    private ChoiceList labels = ChoiceList.of();

    List<PackageManager> available() { return this.available; }

    void refresh(List<PackageManager> available, Messages messages) {
        var previous = this.manager();
        this.available = List.copyOf(available);
        var labels = new ArrayList<String>();
        labels.add(messages.get("packages.allManagers"));
        for (var manager : this.available) labels.add(manager.command);
        this.labels = new ChoiceList(labels);
        this.choice = previous == null ? 0 : this.available.indexOf(previous) + 1;
    }

    private @Nullable PackageManager manager() {
        return this.choice == 0 ? null : this.available.get(this.choice - 1);
    }

    List<GlobalPackage> packages(List<GlobalPackage> inventory) {
        var manager = this.manager();
        return manager == null ? inventory : inventory.stream().filter(item -> item.manager() == manager).toList();
    }

    float width(Ui ui) { return ui.buttonWidth(this.labels.label(0), Icons.CHEVRON_DOWN) + 12; }

    boolean show(Ui ui) {
        var before = this.choice;
        this.choice = ui.select(this, this.choice, this.labels.label(0), this.labels);
        return this.choice != before;
    }
}
