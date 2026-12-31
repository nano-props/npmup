package npmup;

import static npmup.PackageMenus.Action.COPY_NAME;
import static npmup.PackageMenus.Action.UPDATE_PACKAGE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import org.junit.jupiter.api.Test;

final class PackageMenusTest {
    @Test
    void offersUpdateOnlyWhenThePackageCanBeUpdated() {
        var menus = new PackageMenus(new Messages(Settings.Language.ENGLISH));
        assertEquals(List.of(COPY_NAME), menus.packageRow(false).actions());
        assertEquals(List.of(COPY_NAME, UPDATE_PACKAGE), menus.packageRow(true).actions());
        assertSame(menus.packageRow(true).labels(), menus.packageRow(true).labels());
    }
}
