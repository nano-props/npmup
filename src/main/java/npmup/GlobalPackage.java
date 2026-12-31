package npmup;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/// An installed package and the result of checking it for an update.
record GlobalPackage(PackageManager manager, String name, @Nullable String current, @Nullable String latest,
                     Version.@Nullable UpdateKind kind, @Nullable SkipReason skip, @Nullable String error,
                     boolean inventoryValid, Details details) {
    enum SkipReason { CUSTOM_SOURCE, PACKAGE_MANAGER, UNSUPPORTED, PRERELEASE }

    record Key(PackageManager manager, String name) {}

    record Dependency(String name, String range) {}

    /// Dependencies are unknown when the installed manifest could not be read.
    record Details(@Nullable Path path, @Nullable String description, @Nullable String license,
                   @Nullable String homepage, @Nullable List<Dependency> dependencies, @Nullable String packageName) {
        static final Details EMPTY = new Details(null, null, null, null, null, null);
    }

    private static final Set<String> MANAGER_PACKAGES = Set.of("npm", "pnpm", "bun", "corepack");
    private static final Pattern NAME = Pattern.compile("(?:@[\\w.-]+/)?[\\w][\\w.-]*");

    static boolean validName(String name) {
        return NAME.matcher(name).matches();
    }

    static GlobalPackage installed(PackageManager manager, String name, @Nullable String current, boolean customSource) {
        var version = Version.parse(current);
        SkipReason skip = null;
        if (customSource) skip = SkipReason.CUSTOM_SOURCE;
        else if (MANAGER_PACKAGES.contains(name)) skip = SkipReason.PACKAGE_MANAGER;
        else if (version == null || !validName(name)) skip = SkipReason.UNSUPPORTED;
        else if (version.prerelease()) skip = SkipReason.PRERELEASE;
        return new GlobalPackage(manager, name, current, null, null, skip, null, true, Details.EMPTY);
    }

    Key key() {
        return new Key(this.manager, this.name);
    }

    @Nullable URI npmPage() {
        if (!this.inventoryValid) return null;
        var packageName = this.details.packageName();
        if (packageName == null && this.skip != SkipReason.CUSTOM_SOURCE) packageName = this.name;
        return packageName != null && validName(packageName) ? URI.create("https://www.npmjs.com/package/" + packageName) : null;
    }

    boolean upgradable() {
        return this.kind != null && this.current != null && this.latest != null && this.skip == null && this.error == null;
    }

    boolean removable() {
        return this.inventoryValid && this.details.path() != null && this.current != null && !this.current.isBlank()
                && validName(this.name) && !this.managerPackage();
    }

    boolean managerPackage() { return MANAGER_PACKAGES.contains(this.name); }

    GlobalPackage withDetails(Details details) {
        return new GlobalPackage(this.manager, this.name, this.current, this.latest, this.kind, this.skip,
                this.error, this.inventoryValid, details);
    }

    boolean atLatestStableVersion() {
        if (this.current == null || this.latest == null || this.skip != null || this.error != null) return false;
        if (this.current.equals(this.latest)) return true;
        var installed = Version.parse(this.current);
        return installed != null && !installed.prerelease() && installed.equals(Version.parse(this.latest));
    }

    GlobalPackage checked(String latest, Version.@Nullable UpdateKind kind) {
        return new GlobalPackage(this.manager, this.name, this.current, latest, kind, this.skip, null,
                this.inventoryValid, this.details);
    }

    GlobalPackage failed(String message) {
        return new GlobalPackage(this.manager, this.name, this.current, null, null, this.skip, message, false, this.details);
    }

    GlobalPackage checkFailed(String message) {
        return new GlobalPackage(this.manager, this.name, this.current, null, null, this.skip, message,
                this.inventoryValid, this.details);
    }
}
