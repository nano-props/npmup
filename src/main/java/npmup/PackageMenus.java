package npmup;

import java.util.Arrays;
import java.util.List;
import niui.ChoiceList;
import org.jspecify.annotations.Nullable;

/// Localized menu choices and their commands, kept stable while a menu is open.
final class PackageMenus {
    enum Action {
        COPY_NAME("menu.copyPackage"), UPDATE_PACKAGE("menu.updatePackage");

        private final String labelKey;

        Action(String labelKey) { this.labelKey = labelKey; }
    }

    record Menu(ChoiceList labels, List<Action> actions) {
        @Nullable Action action(int index) { return index < 0 ? null : this.actions.get(index); }
    }

    private final Menu copyName;
    private final Menu copyNameOrUpdate;

    PackageMenus(Messages messages) {
        this.copyName = menu(messages, Action.COPY_NAME);
        this.copyNameOrUpdate = menu(messages, Action.COPY_NAME, Action.UPDATE_PACKAGE);
    }

    Menu packageRow(boolean canUpdate) { return canUpdate ? this.copyNameOrUpdate : this.copyName; }

    private static Menu menu(Messages messages, Action... actions) {
        var labels = Arrays.stream(actions).map(action -> messages.get(action.labelKey)).toList();
        return new Menu(new ChoiceList(labels), List.of(actions));
    }
}
