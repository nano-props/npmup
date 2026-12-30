package npmup;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

final class GlobalPackageTest {
    @ParameterizedTest
    @CsvSource({"1.2.3, 1.2.3, true", "1.2.3+local, 1.2.3+registry, true", "1.2.4, 1.2.3, false",
            "1.2.3, 1.2.3-rc.1, false", "1.2.3, , false"})
    void checksWhetherTheInstalledVersionMatchesTheLatestStableVersion(String installed, String latest, boolean expected) {
        var item = GlobalPackage.installed(PackageManager.NPM, "example", installed, false).checked(latest, null);
        assertEquals(expected, item.atLatestStableVersion());
    }
}
