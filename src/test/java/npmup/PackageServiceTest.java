package npmup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

final class PackageServiceTest {
    @TempDir Path directory;

    @Test
    @Timeout(8)
    void interruptingAScanStopsItsPackageManagerCommands() throws Exception {
        this.manager(PackageManager.NPM, """
                printf '%s\n' "$$" > pid.tmp
                /bin/mv pid.tmp pid
                exec /bin/sleep 30
                """);
        var failure = new AtomicReference<Exception>();
        var scan = Thread.ofVirtual().start(() -> {
            try {
                this.service().scan();
            } catch (Exception e) {
                failure.set(e);
            }
        });
        try {
            var pidFile = this.directory.resolve("pid");
            var deadline = System.nanoTime() + Duration.ofSeconds(4).toNanos();
            while (Files.notExists(pidFile) && System.nanoTime() < deadline) Thread.sleep(Duration.ofMillis(10));
            var pid = Long.parseLong(Files.readString(pidFile).strip());

            scan.interrupt();
            assertTrue(scan.join(Duration.ofSeconds(2)));
            assertInstanceOf(InterruptedException.class, failure.get());
            assertTrue(ProcessHandle.of(pid).isEmpty());
        } finally {
            scan.interrupt();
        }
    }

    @Test
    void checksPackagesFromAllManagersAndSkipsCustomSources() throws Exception {
        this.manager(PackageManager.NPM, """
                case "$*" in
                    "list -g --depth=0 --json --long")
                        echo '{"dependencies":{"npm-tool":{"version":"1.0.0"},"corepack":{"version":"1.0.0"},"npm-link":{"version":"1.0.0","_resolved":"file:../local"},"npm-alias":{"name":"@scope/actual","version":"1.0.0"}}}';;
                    "view npm-tool@latest version --json") echo '"1.1.0"';;
                    *) exit 9;;
                esac
                """);
        this.manager(PackageManager.PNPM, """
                case "$*" in
                    "list -g --depth=0 --json")
                        printf '[{"path":"%s/pnpm-global","dependencies":{"@scope/tool":{"version":"1.0.0","path":"%s/pnpm-global/node_modules/.pnpm/tool@1.0.0/node_modules/@scope/tool"},"alias":{"version":"1.0.0"}}}]\n' "$PWD" "$PWD";;
                    "view @scope/tool@latest version --json") echo '"2.0.0"';;
                    *) exit 9;;
                esac
                """);
        this.write("pnpm-global/package.json", """
                {"dependencies":{"@scope/tool":"^1.0.0","alias":"npm:some-package@1.0.0"}}
                """);
        this.manager(PackageManager.BUN, """
                case "$*" in
                    "pm ls -g") printf '%s/bun global node_modules (1 installed)\n' "$PWD";;
                    "info bun-tool@latest version --json") echo '"1.0.1"';;
                    *) exit 9;;
                esac
                """);
        this.write("bun global/package.json", """
                {"dependencies":{"bun-tool":"^1.0.0"}}
                """);
        this.write("bun global/node_modules/bun-tool/package.json", """
                {"name":"bun-tool","version":"1.0.0"}
                """);

        var inventory = new AtomicReference<PackageService.Scan>();
        var scan = this.service().scan(inventory::set);
        assertEquals(List.of(PackageManager.NPM, PackageManager.PNPM, PackageManager.BUN), scan.available());
        assertEquals(scan.items().size(), inventory.get().items().size());
        assertTrue(inventory.get().items().stream().allMatch(item -> item.latest() == null));
        assertEquals(List.of(), scan.errors());
        var items = byName(scan);
        assertEquals(Version.UpdateKind.MINOR, items.get("npm-tool").kind());
        assertEquals(Version.UpdateKind.MAJOR, items.get("@scope/tool").kind());
        assertEquals(Version.UpdateKind.PATCH, items.get("bun-tool").kind());
        assertEquals(GlobalPackage.SkipReason.PACKAGE_MANAGER, items.get("corepack").skip());
        assertEquals(GlobalPackage.SkipReason.CUSTOM_SOURCE, items.get("alias").skip());
        assertEquals(GlobalPackage.SkipReason.CUSTOM_SOURCE, items.get("npm-link").skip());
        assertNull(items.get("alias").npmPage());
        assertEquals(URI.create("https://www.npmjs.com/package/@scope/actual"), items.get("npm-alias").npmPage());
    }

    @Test
    void isolatesListingAndLookupErrors() throws Exception {
        this.manager(PackageManager.NPM, """
                case "$1 $2" in
                    "list -g")
                        echo '{"dependencies":{"broken":false,"offline":{"version":"1.0.0"},"ready":{"version":"1.0.0"}}}';;
                    "view ready@latest") echo '"1.0.1"';;
                    "view offline@latest") echo 'offline registry' >&2; exit 3;;
                    *) exit 9;;
                esac
                """);
        this.manager(PackageManager.BUN, "echo 'invalid inventory'");
        var scan = this.service().scan();

        assertEquals(List.of(PackageManager.NPM, PackageManager.BUN), scan.available());
        assertEquals(3, scan.errors().size());
        assertTrue(scan.errors().stream().anyMatch(error -> error.startsWith("bun ")));
        var items = byName(scan);
        assertTrue(items.get("ready").upgradable());
        assertFalse(items.get("broken").upgradable());
        assertTrue(items.get("offline").error().contains("offline registry"));
    }

    @Test
    void blocksDuplicateLocationsAndRejectsAmbiguityDuringUpgrade() throws Exception {
        this.manager(PackageManager.NPM, """
                case "$1" in
                    list)
                        if [ -f "duplicate" ]; then
                            echo '[{"dependencies":{"tool":{"version":"1.0.0"}}},{"dependencies":{"tool":{"version":"1.0.0"}}}]'
                        else
                            echo '{"dependencies":{"tool":{"version":"1.0.0"}}}'
                        fi;;
                    view) echo '"1.1.0"';;
                    install) printf 'unexpected install' > installed;;
                    *) exit 9;;
                esac
                """);
        var service = this.service();
        var scanned = byName(service.scan()).get("tool");
        this.write("duplicate", "");

        var duplicateScan = service.scan();
        assertEquals(1, duplicateScan.items().size());
        assertFalse(duplicateScan.items().getFirst().upgradable());
        var result = service.upgrade(List.of(scanned), _ -> {});
        assertEquals(0, result.succeeded());
        assertTrue(result.failures().getFirst().contains("Multiple global installation locations"));
        assertFalse(Files.exists(this.directory.resolve("installed")));
    }

    @Test
    void installsExactTargetsAndContinuesAfterFailures() throws Exception {
        this.manager(PackageManager.NPM, """
                case "$1" in
                    list)
                        stale=1.0.0
                        ready=1.0.0
                        if [ -f changed ]; then stale=1.0.2; fi
                        if [ -f installed ]; then ready=1.0.1; fi
                        printf '{"dependencies":{"stale":{"version":"%s"},"untouched":{"version":"1.0.0"},"failed":{"version":"1.0.0"},"ready":{"version":"%s"}}}\n' "$stale" "$ready";;
                    view) echo '"1.0.1"';;
                    install)
                        [ "$2" = "-g" ] || exit 9
                        printf '%s\n' "$3" >> attempts
                        case "$3" in
                            untouched@1.0.1) ;;
                            failed@1.0.1) echo 'installation failed' >&2; exit 4;;
                            ready@1.0.1) printf 'done' > installed;;
                            *) exit 9;;
                        esac;;
                    *) exit 9;;
                esac
                """);
        var service = this.service();
        var items = byName(service.scan());
        this.write("changed", "");
        var logs = new ArrayList<String>();

        var result = service.upgrade(List.of(items.get("stale"), items.get("untouched"),
                items.get("failed"), items.get("ready")), logs::add);

        assertEquals(1, result.succeeded());
        assertEquals(3, result.failures().size());
        assertTrue(result.failures().getFirst().contains("found 1.0.2"));
        assertTrue(result.failures().get(1).contains("found 1.0.0"));
        assertTrue(result.failures().get(2).contains("installation failed"));
        assertEquals(List.of("untouched@1.0.1", "failed@1.0.1", "ready@1.0.1"),
                Files.readAllLines(this.directory.resolve("attempts")));
        assertTrue(logs.getLast().startsWith("✓ npm ready"));
        assertNull(byName(service.scan()).get("ready").kind());
    }

    @Test
    void distinguishesGitNamedPnpmPackagesFromGitInstallations() throws Exception {
        this.manager(PackageManager.PNPM, """
                case "$*" in
                    "list -g --depth=0 --json")
                        printf '[{"path":"%s/pnpm-global","dependencies":{"git-tool":{"version":"1.0.0","from":"git-tool"},"remote-tool":{"version":"1.0.0","resolved":"git+ssh://git@example.com/team/repo.git"}}}]\n' "$PWD";;
                    "view git-tool@latest version --json") echo '"1.1.0"';;
                    *) exit 9;;
                esac
                """);
        this.write("pnpm-global/package.json", """
                {"dependencies":{"git-tool":"^1.0.0","remote-tool":"git+ssh://git@example.com/team/repo.git"}}
                """);

        var scan = this.service().scan();
        assertEquals(List.of(), scan.errors());
        var installed = byName(scan);
        assertTrue(installed.get("git-tool").upgradable());
        assertEquals(GlobalPackage.SkipReason.CUSTOM_SOURCE, installed.get("remote-tool").skip());
    }

    @Test
    void blocksAnUpgradeWhenTheInstalledPackageMovesWithoutChangingVersion() throws Exception {
        this.manager(PackageManager.NPM, """
                case "$*" in
                    "list -g --depth=0 --json --long")
                        prefix=original
                        if [ -f moved ]; then prefix=replacement; fi
                        printf '{"path":"%s/%s","dependencies":{"tool":{"version":"1.0.0"}}}\n' "$PWD" "$prefix";;
                    "view tool@latest version --json") echo '"1.1.0"';;
                    "install -g tool@1.1.0") printf 'unexpected install' > attempted;;
                    *) exit 9;;
                esac
                """);
        var service = this.service();
        var item = byName(service.scan()).get("tool");
        this.write("moved", "");

        var result = service.upgrade(List.of(item), _ -> {});
        assertEquals(0, result.succeeded());
        assertTrue(result.failures().getFirst().contains("Installation changed"));
        assertFalse(Files.exists(this.directory.resolve("attempted")));
    }

    @Test
    void installsPnpmAndBunPackagesWithAdd() throws Exception {
        this.manager(PackageManager.PNPM, """
                case "$*" in
                    "list -g --depth=0 --json")
                        version=1.0.0
                        if [ -f pnpm-updated ]; then version=1.0.1; fi
                        printf '[{"path":"%s/pnpm-global","dependencies":{"pnpm-tool":{"version":"%s"}}}]\n' "$PWD" "$version";;
                    "view pnpm-tool@latest version --json") echo '"1.0.1"';;
                    "add -g pnpm-tool@1.0.1") printf 'done' > pnpm-updated;;
                    *) exit 9;;
                esac
                """);
        this.write("pnpm-global/package.json", """
                {"dependencies":{"pnpm-tool":"^1.0.0"}}
                """);
        this.manager(PackageManager.BUN, """
                case "$*" in
                    "pm ls -g") printf '%s/bun-global node_modules (1 installed)\n' "$PWD";;
                    "info bun-tool@latest version --json") echo '"1.0.1"';;
                    "add -g bun-tool@1.0.1")
                        echo '{"name":"bun-tool","version":"1.0.1"}' > bun-global/node_modules/bun-tool/package.json;;
                    *) exit 9;;
                esac
                """);
        this.write("bun-global/package.json", """
                {"dependencies":{"bun-tool":"^1.0.0"}}
                """);
        this.write("bun-global/node_modules/bun-tool/package.json", """
                {"name":"bun-tool","version":"1.0.0"}
                """);

        var service = this.service();
        var scan = service.scan();
        assertEquals(2, scan.items().size());
        assertTrue(scan.items().stream().allMatch(GlobalPackage::upgradable));
        var result = service.upgrade(scan.items(), _ -> {});
        assertEquals(2, result.succeeded());
        assertEquals(List.of(), result.failures());
    }

    @Test
    void removesOnlyConfirmedScopedInstallationEvenWhenTheRegistryIsOffline() throws Exception {
        this.manager(PackageManager.NPM, """
                case "$*" in
                    "list -g --depth=0 --json --long")
                        version=1.0.0
                        if [ -f changed ]; then version=1.0.1; fi
                        printf '{"path":"%s/npm-global","dependencies":{"npm":{"version":"11.0.0"}' "$PWD"
                        if [ ! -f removed ]; then printf ',"@scope/tool":{"version":"%s"}' "$version"; fi
                        printf '}}\\n';;
                    "view @scope/tool@latest version --json") echo 'registry offline' >&2; exit 3;;
                    "uninstall -g @scope/tool") printf 'done' > removed;;
                    *) exit 9;;
                esac
                """);
        this.write("npm-global/node_modules/@scope/tool/package.json", """
                {"name":"@scope/tool","description":"Example CLI","license":"MIT","homepage":"https://example.com",
                 "dependencies":{"helper":"^1.0.0"},"devDependencies":{"testing":"1.0.0"}}
                """);
        var service = this.service();
        var installed = byName(service.scan());
        var item = installed.get("@scope/tool");
        assertFalse(installed.get("npm").removable());
        assertTrue(item.removable());
        assertTrue(item.error().contains("registry offline"));
        assertEquals("Example CLI", item.details().description());
        assertEquals(List.of(new GlobalPackage.Dependency("helper", "^1.0.0")), item.details().dependencies());

        this.write("changed", "");
        assertThrows(IOException.class, () -> service.remove(item));
        assertThrows(IOException.class, () -> service.remove(installed.get("npm")));
        assertFalse(Files.exists(this.directory.resolve("removed")));

        service.remove(byName(service.scan()).get("@scope/tool"));
        assertEquals(List.of("npm"), this.service().scan().items().stream().map(GlobalPackage::name).toList());
    }

    @Test
    void readsBunGlobalDevelopmentAndOptionalPackagesThatWereInstalled() throws Exception {
        this.manager(PackageManager.BUN, """
                case "$*" in
                    "pm ls -g") printf '%s/bun-global node_modules (2 installed)\n' "$PWD";;
                    *) exit 9;;
                esac
                """);
        this.write("bun-global/package.json", """
                {"devDependencies":{"dev-tool":"file:../dev"},
                 "optionalDependencies":{"opt-tool":"file:../opt","unavailable":"file:../missing"}}
                """);
        this.write("bun-global/node_modules/dev-tool/package.json", """
                {"name":"dev-tool","version":"1.0.0"}
                """);
        this.write("bun-global/node_modules/opt-tool/package.json", """
                {"name":"opt-tool","version":"1.0.0"}
                """);

        var scan = this.service().scan();
        assertEquals(List.of(), scan.errors());
        assertEquals(List.of("dev-tool", "opt-tool"), scan.items().stream().map(GlobalPackage::name).toList());
        assertTrue(scan.items().stream().allMatch(GlobalPackage::removable));
    }

    @Test
    void verifiesThePackageWasRemovedEvenWhenTheCommandSucceeds() throws Exception {
        this.manager(PackageManager.BUN, """
                case "$*" in
                    "pm ls -g") printf '%s/bun-global node_modules (1 installed)\\n' "$PWD";;
                    "remove -g tool") printf 'done' > attempted;;
                    *) exit 9;;
                esac
                """);
        this.write("bun-global/package.json", """
                {"dependencies":{"tool":"file:../tool"}}
                """);
        this.write("bun-global/node_modules/tool/package.json", """
                {"name":"tool","version":"1.0.0"}
                """);
        var service = this.service();
        var item = service.scan().items().getFirst();
        assertEquals(GlobalPackage.SkipReason.CUSTOM_SOURCE, item.skip());
        var failure = assertThrows(IOException.class, () -> service.remove(item));
        assertEquals("Package is still installed", failure.getMessage());
        assertTrue(Files.exists(this.directory.resolve("attempted")));
    }

    private void manager(PackageManager manager, String script) throws IOException {
        TestCommands.script(this.directory.resolve("bin").resolve(manager.command), script);
    }

    private void write(String file, String content) throws IOException {
        var path = this.directory.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, content);
    }

    private PackageService service() {
        var launcher = new CommandLauncher(this.directory, Map.of("PATH", this.directory.resolve("bin").toString()));
        return new PackageService(launcher);
    }

    private static Map<String, GlobalPackage> byName(PackageService.Scan scan) {
        return scan.items().stream().collect(Collectors.toMap(GlobalPackage::name, Function.identity()));
    }
}
