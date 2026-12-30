package npmup;

import java.util.Set;
import java.util.regex.Pattern;

/// An installed package and the result of checking it for an update.
record GlobalPackage(PackageManager manager, String name, String current, String latest,
                     Version.UpdateKind kind, SkipReason skip, String error) {
    enum SkipReason { CUSTOM_SOURCE, PACKAGE_MANAGER, UNSUPPORTED, PRERELEASE }

    record Key(PackageManager manager, String name) {}

    private static final Set<String> MANAGER_PACKAGES = Set.of("npm", "pnpm", "bun", "corepack");
    private static final Pattern NAME = Pattern.compile("(?:@[\\w.-]+/)?[\\w][\\w.-]*");

    static boolean validName(String name) {
        return NAME.matcher(name).matches();
    }

    static GlobalPackage installed(PackageManager manager, String name, String current, boolean customSource) {
        var version = Version.parse(current);
        SkipReason skip = null;
        if (customSource) skip = SkipReason.CUSTOM_SOURCE;
        else if (MANAGER_PACKAGES.contains(name)) skip = SkipReason.PACKAGE_MANAGER;
        else if (version == null || !validName(name)) skip = SkipReason.UNSUPPORTED;
        else if (version.prerelease()) skip = SkipReason.PRERELEASE;
        return new GlobalPackage(manager, name, current, null, null, skip, null);
    }

    Key key() {
        return new Key(this.manager, this.name);
    }

    boolean upgradable() {
        return this.kind != null && this.latest != null && this.skip == null && this.error == null;
    }

    boolean atLatestStableVersion() {
        if (this.current == null || this.latest == null || this.skip != null || this.error != null) return false;
        if (this.current.equals(this.latest)) return true;
        var installed = Version.parse(this.current);
        return installed != null && !installed.prerelease() && installed.equals(Version.parse(this.latest));
    }

    GlobalPackage checked(String latest, Version.UpdateKind kind) {
        return new GlobalPackage(this.manager, this.name, this.current, latest, kind, this.skip, null);
    }

    GlobalPackage failed(String message) {
        return new GlobalPackage(this.manager, this.name, this.current, null, null, this.skip, message);
    }
}
