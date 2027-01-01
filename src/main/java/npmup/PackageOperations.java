package npmup;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import niui.Tone;
import org.jspecify.annotations.Nullable;

/// Serializes package commands. Only the UI thread drains events and changes visible state.
final class PackageOperations implements AutoCloseable {
    enum Operation { IDLE, SCANNING, UPGRADING, REMOVING }

    interface InventoryListener {
        void changed(PackageService.Scan report, boolean retainSelection);
    }

    private final Path home;
    private final Map<String, String> environment;
    private final InventoryListener listener;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ConcurrentLinkedQueue<Runnable> events = new ConcurrentLinkedQueue<>();
    // Only the worker uses this service. Changes reuse the environment of the preceding scan.
    private @Nullable PackageService packageService;

    private final OperationDetails operationDetails;
    private PackageService.@Nullable Scan lastScan;
    private Operation operation = Operation.IDLE;
    private String scanError = "";

    PackageOperations(Path home, Map<String, String> environment, InventoryListener listener) {
        this.home = home;
        this.environment = environment;
        this.listener = listener;
        this.operationDetails = new OperationDetails(new PathDisplay(home));
    }

    Operation operation() { return this.operation; }
    boolean busy() { return this.operation != Operation.IDLE; }
    boolean hasInventory() { return this.lastScan != null; }
    OperationDetails details() { return this.operationDetails; }
    String scanError() { return this.scanError; }

    PackageService.Scan report() {
        return this.lastScan == null ? PackageService.Scan.EMPTY : this.lastScan;
    }

    void drainEvents() {
        for (Runnable event; (event = this.events.poll()) != null; ) event.run();
    }

    @Override
    public void close() {
        // Interrupt discovery, but let confirmed changes finish before exiting.
        if (this.operation == Operation.SCANNING) this.worker.shutdownNow();
        this.worker.close();
    }

    private void begin(Operation operation) {
        if (this.busy()) throw new IllegalStateException("Already running: " + this.operation);
        if (operation != Operation.SCANNING && !this.hasInventory()) {
            throw new IllegalStateException("Scan packages before making changes");
        }
        this.operation = operation;
        this.operationDetails.begin();
    }

    void scan() {
        this.begin(Operation.SCANNING);
        this.submitScan(false);
    }

    private void rescanAfterChange() {
        this.operation = Operation.SCANNING;
        this.submitScan(true);
    }

    private void submitScan(boolean retainSelection) {
        this.scanError = "";
        var firstScan = this.lastScan == null;
        this.worker.execute(() -> {
            try {
                var environment = DesktopEnvironment.resolve(this.home, this.environment);
                var service = new PackageService(new CommandLauncher(this.home, environment));
                this.packageService = service;
                var scan = service.scan(inventory -> {
                    if (firstScan) {
                        var ordered = sorted(inventory);
                        this.events.add(() -> this.publish(ordered, false));
                    }
                });
                var ordered = sorted(scan);
                this.events.add(() -> this.finishScan(ordered, retainSelection, ""));
            } catch (Exception e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                this.events.add(() -> this.finishScan(null, false, e.toString()));
            }
        });
    }

    private static PackageService.Scan sorted(PackageService.Scan scan) {
        var items = scan.items().stream().sorted(Comparator.comparing(GlobalPackage::name)
                .thenComparing(GlobalPackage::manager)).toList();
        return new PackageService.Scan(items, scan.errors(), scan.available());
    }

    private void finishScan(PackageService.@Nullable Scan result, boolean retainSelection, String error) {
        this.operation = Operation.IDLE;
        this.scanError = error;
        this.publish(result, retainSelection);
    }

    private void publish(PackageService.@Nullable Scan result, boolean retainSelection) {
        this.lastScan = result;
        this.listener.changed(this.report(), retainSelection);
    }

    void upgrade(List<GlobalPackage> items) {
        this.begin(Operation.UPGRADING);
        this.worker.execute(() -> {
            try {
                var result = Objects.requireNonNull(this.packageService).upgrade(items,
                        line -> this.events.add(() -> this.operationDetails.append(line)));
                this.events.add(() -> {
                    var tone = result.failures().isEmpty() ? Tone.SUCCESS : Tone.WARNING;
                    this.operationDetails.finish(new OperationDetails.Result(tone, "operation.result",
                            result.succeeded(), result.failures().size()));
                    this.rescanAfterChange();
                });
            } catch (Exception e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                this.events.add(() -> {
                    this.operationDetails.append(e.toString());
                    this.operationDetails.finish(new OperationDetails.Result(Tone.DANGER, "operation.interrupted"));
                    this.rescanAfterChange();
                });
            }
        });
    }

    void remove(GlobalPackage item) {
        this.begin(Operation.REMOVING);
        this.operationDetails.append(item.manager().removalCommand(item.name()));
        this.worker.execute(() -> {
            String failure = null;
            try {
                Objects.requireNonNull(this.packageService).remove(item);
            } catch (IOException | RuntimeException e) {
                failure = e.getMessage() == null ? e.toString() : e.getMessage();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                failure = e.toString();
            }
            var error = failure;
            this.events.add(() -> this.finishRemoval(item, error));
        });
    }

    private void finishRemoval(GlobalPackage item, @Nullable String error) {
        if (error == null) {
            var report = this.report();
            var items = report.items().stream().filter(other -> !other.key().equals(item.key())).toList();
            this.publish(new PackageService.Scan(items, report.errors(), report.available()), true);
            this.operationDetails.finish(new OperationDetails.Result(Tone.SUCCESS, "remove.success", item.name()));
        } else {
            this.operationDetails.append(error);
            this.operationDetails.finish(new OperationDetails.Result(Tone.DANGER, "remove.failure", item.name()));
        }
        this.rescanAfterChange();
    }
}
