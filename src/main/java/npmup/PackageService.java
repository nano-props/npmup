package npmup;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

/// Checks global packages in parallel and verifies each upgrade in sequence.
final class PackageService {
    record Scan(List<GlobalPackage> items, List<String> errors, List<PackageManager> available) {
        static final Scan EMPTY = new Scan(List.of(), List.of(), List.of());
    }

    record Upgrade(int succeeded, List<String> failures) {}

    private final CommandLauncher launcher;

    PackageService(CommandLauncher launcher) {
        this.launcher = launcher;
    }

    Scan scan() throws InterruptedException, ExecutionException {
        var available = this.discover();
        var items = new ArrayList<GlobalPackage>();
        var errors = new ArrayList<String>();
        var pool = Executors.newFixedThreadPool(5, Thread.ofVirtual().factory());
        try {
            var listings = new EnumMap<PackageManager, Future<List<GlobalPackage>>>(PackageManager.class);
            available.forEach((manager, cli) -> listings.put(manager, pool.submit(cli::inventory)));
            for (var entry : listings.entrySet()) {
                try {
                    items.addAll(entry.getValue().get());
                } catch (ExecutionException e) {
                    errors.add(entry.getKey().command + "  " + e.getCause());
                }
            }

            var checks = items.stream().map(item ->
                    pool.submit(() -> check(item, available.get(item.manager())))).toList();
            items.clear();
            for (var task : checks) {
                var item = task.get();
                items.add(item);
                if (item.error() != null) {
                    errors.add(item.manager().command + " " + item.name() + "  " + item.error());
                }
            }
            return new Scan(List.copyOf(items), List.copyOf(errors), List.copyOf(available.keySet()));
        } finally {
            pool.shutdownNow();
            pool.close();
        }
    }

    Upgrade upgrade(List<GlobalPackage> items, Consumer<String> log) throws InterruptedException {
        var available = this.discover();
        var failures = new ArrayList<String>();
        int succeeded = 0;
        for (int index = 0; index < items.size(); index++) {
            var item = items.get(index);
            var label = item.manager().command + " " + item.name();
            log.accept("[%d/%d] %s  %s → %s".formatted(
                    index + 1, items.size(), label, item.current(), item.latest()));
            try {
                var cli = available.get(item.manager());
                if (cli == null) throw new IOException("Executable not found: " + item.manager().command);
                install(cli, item);
            } catch (IOException | RuntimeException e) {
                String failure = "✗ " + label + "  " + e.getMessage();
                failures.add(failure);
                log.accept(failure);
                continue;
            }
            succeeded++;
            log.accept("✓ " + label + "  " + item.latest());
        }
        return new Upgrade(succeeded, List.copyOf(failures));
    }

    private Map<PackageManager, PackageCli> discover() {
        var available = new EnumMap<PackageManager, PackageCli>(PackageManager.class);
        for (var manager : PackageManager.values()) {
            this.launcher.findExecutable(manager.command)
                    .ifPresent(executable -> available.put(manager, new PackageCli(manager, executable, this.launcher)));
        }
        return available;
    }

    private static GlobalPackage check(GlobalPackage item, PackageCli cli) throws InterruptedException {
        if (item.skip() != null || item.error() != null) return item;
        try {
            String latest = cli.latest(item.name());
            var version = Version.parse(latest);
            if (version == null) throw new IOException("Could not read the latest version");
            return item.checked(latest, Version.parse(item.current()).upgradeKind(version));
        } catch (IOException | RuntimeException e) {
            return item.failed(e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    private static void install(PackageCli cli, GlobalPackage item) throws IOException, InterruptedException {
        var current = Version.parse(item.current());
        var latest = Version.parse(item.latest());
        if (!item.upgradable() || !GlobalPackage.validName(item.name())
                || current == null || latest == null || item.kind() != current.upgradeKind(latest)) {
            throw new IOException("The update is no longer valid");
        }
        verify(cli, item.name(), item.current());
        cli.install(item.name(), item.latest());
        verify(cli, item.name(), item.latest());
    }

    private static void verify(PackageCli cli, String name, String expected) throws IOException, InterruptedException {
        var installed = cli.inventory().stream().filter(item -> item.name().equals(name)).findFirst()
                .orElseThrow(() -> new IOException("Could not verify the installation location"));
        if (installed.error() != null) throw new IOException(installed.error());
        if (installed.skip() != null) throw new IOException("Cannot update this installation source");
        if (!expected.equals(installed.current())) {
            throw new IOException("Expected version " + expected + ", found " + installed.current());
        }
    }
}
