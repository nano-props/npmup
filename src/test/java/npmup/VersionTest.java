package npmup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

final class VersionTest {
    @ParameterizedTest
    @CsvSource({
        "1.9.9, 2.0.0, MAJOR",
        "1.9.9, 1.10.0, MINOR",
        "1.0.9, 1.0.10, PATCH",
        "1.0.9, 1.0.10+build.2, PATCH",
        "1.0.9, 1.0.9+build.2,",
        "1.0.9, 1.0.8,",
        "2.0.0, 1.9.9,",
        "1.0.0, 2.0.0-rc.1,",
        "1.0.0-beta.3, 1.0.0,"
    })
    void classifiesStableUpgrades(String current, String latest, Version.UpdateKind kind) {
        assertEquals(kind, Version.parse(current).upgradeKind(Version.parse(latest)));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"1.2", "1.2.03", "latest", "1.2.3+", "1.2.3-beta..1", "1.2.3-beta.01"})
    void rejectsInvalidVersions(String input) {
        assertNull(Version.parse(input));
    }
}
