package npmup;

import java.util.Arrays;
import java.util.List;
import niui.ChoiceList;

/// Localized menu choices and their commands, kept stable while a menu is open.
final class PackageMenus {
    enum Action {
        SELECT_VISIBLE("selection.select"), CLEAR_VISIBLE("selection.clearVisible"), CLEAR_ALL("selection.clearAll"),
        COPY_NAME("menu.copyPackage"), UPDATE_PACKAGE("menu.updatePackage");

        private final String labelKey;

        Action(String labelKey) { this.labelKey = labelKey; }
    }

    record Menu(ChoiceList labels, List<Action> actions) {
        Action action(int index) { return index < 0 ? null : this.actions.get(index); }
    }

    private final Menu selectVisible;
    private final Menu selectVisibleOrClearAll;
    private final Menu clearVisibleOrClearAll;
    private final Menu clearAll;
    private final Menu copyName;
    private final Menu copyNameOrUpdate;

    PackageMenus(Messages messages) {
        this.selectVisible = menu(messages, Action.SELECT_VISIBLE);
        this.selectVisibleOrClearAll = menu(messages, Action.SELECT_VISIBLE, Action.CLEAR_ALL);
        this.clearVisibleOrClearAll = menu(messages, Action.CLEAR_VISIBLE, Action.CLEAR_ALL);
        this.clearAll = menu(messages, Action.CLEAR_ALL);
        this.copyName = menu(messages, Action.COPY_NAME);
        this.copyNameOrUpdate = menu(messages, Action.COPY_NAME, Action.UPDATE_PACKAGE);
    }

    Menu selection(int visible, int selected, boolean allVisibleSelected) {
        if (visible == 0 || allVisibleSelected && visible == selected) return this.clearAll;
        if (allVisibleSelected) return this.clearVisibleOrClearAll;
        return selected == 0 ? this.selectVisible : this.selectVisibleOrClearAll;
    }

    Menu packageRow(boolean canUpdate) { return canUpdate ? this.copyNameOrUpdate : this.copyName; }

    private static Menu menu(Messages messages, Action... actions) {
        var labels = Arrays.stream(actions).map(action -> messages.get(action.labelKey)).toList();
        return new Menu(new ChoiceList(labels), List.of(actions));
    }
}
