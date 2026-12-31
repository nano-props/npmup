package npmup;

import java.math.BigInteger;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/// Compares the numeric components of stable semantic versions.
record Version(BigInteger major, BigInteger minor, BigInteger patch, boolean prerelease) {
    enum UpdateKind { MAJOR, MINOR, PATCH }

    private static final String NUMBER = "(0|[1-9][0-9]*)";
    private static final String IDENTIFIERS = "[0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*";
    private static final String PRERELEASE_ID = "(?:0|[1-9][0-9]*|[0-9]*[A-Za-z-][0-9A-Za-z-]*)";
    private static final Pattern SEMVER = Pattern.compile(
            "^" + NUMBER + "\\." + NUMBER + "\\." + NUMBER
                    + "(-" + PRERELEASE_ID + "(?:\\." + PRERELEASE_ID + ")*)?(?:\\+" + IDENTIFIERS + ")?$");

    static @Nullable Version parse(@Nullable String value) {
        if (value == null) return null;
        var matcher = SEMVER.matcher(value);
        if (!matcher.matches()) return null;
        return new Version(new BigInteger(matcher.group(1)), new BigInteger(matcher.group(2)),
                new BigInteger(matcher.group(3)), matcher.group(4) != null);
    }

    @Nullable UpdateKind upgradeKind(Version latest) {
        if (this.prerelease || latest.prerelease) return null;
        int order = latest.major.compareTo(this.major);
        if (order != 0) return order > 0 ? UpdateKind.MAJOR : null;
        order = latest.minor.compareTo(this.minor);
        if (order != 0) return order > 0 ? UpdateKind.MINOR : null;
        return latest.patch.compareTo(this.patch) > 0 ? UpdateKind.PATCH : null;
    }
}
