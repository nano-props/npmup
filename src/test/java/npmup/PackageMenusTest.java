package npmup;

import static npmup.PackageMenus.Action.CLEAR_ALL;
import static npmup.PackageMenus.Action.CLEAR_VISIBLE;
import static npmup.PackageMenus.Action.SELECT_VISIBLE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import org.junit.jupiter.api.Test;

final class PackageMenusTest {
    @Test
    void offersActionsThatMatchTheVisibleAndGlobalSelection() {
        var menus = new PackageMenus(new Messages(Settings.Language.ENGLISH));
        assertEquals(List.of(SELECT_VISIBLE), menus.selection(2, 0, false).actions());
        assertEquals(List.of(SELECT_VISIBLE, CLEAR_ALL), menus.selection(2, 1, false).actions());
        assertEquals(List.of(CLEAR_VISIBLE, CLEAR_ALL), menus.selection(2, 3, true).actions());
        assertEquals(List.of(CLEAR_ALL), menus.selection(2, 2, true).actions());
        assertSame(menus.selection(2, 2, true).labels(), menus.selection(0, 2, false).labels());
    }
}
