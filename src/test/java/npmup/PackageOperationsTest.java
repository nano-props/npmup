package npmup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(8)
final class PackageOperationsTest {
    @TempDir Path home;
    private final List<Boolean> selections = new ArrayList<>();

    private PackageOperations operations() {
        var environment = Map.of("SHELL", "disabled", "PATH", this.home.toString());
        return new PackageOperations(this.home, environment, (_, retain) -> this.selections.add(retain));
    }

    private static void awaitIdle(PackageOperations operations) throws InterruptedException {
        while (operations.busy()) {
            Thread.sleep(10);
            operations.drainEvents();
        }
        assertEquals("", operations.scanError());
        assertEquals(List.of(), operations.report().errors());
    }

    @Test
    void closingInterruptsAnActiveScan() throws Exception {
        TestCommands.script(this.home.resolve("npm"), """
                printf '%s' "$$" > pid.tmp
                /bin/mv pid.tmp pid
                exec /bin/sleep 30
                """);
        long pid;
        try (var operations = this.operations()) {
            operations.scan();
            var file = this.home.resolve("pid");
            while (Files.notExists(file)) Thread.sleep(10);
            pid = Long.parseLong(Files.readString(file));
            assertThrows(IllegalStateException.class, operations::scan);
        }
        assertTrue(ProcessHandle.of(pid).isEmpty());
    }

    @Test
    void closingLetsConfirmedRemovalFinish() throws Exception {
        TestCommands.script(this.home.resolve("npm"), """
                case "$1" in
                    list)
                        if [ -f removed ]; then echo '{"dependencies":{}}'
                        else printf '{"path":"%s","dependencies":{"tool":{"version":"1.0.0"}}}' "$PWD"; fi;;
                    view) echo '"1.0.0"';;
                    uninstall) printf done > removed;;
                    *) exit 1;;
                esac
                """);
        try (var operations = this.operations()) {
            operations.scan();
            awaitIdle(operations);
            var item = operations.report().items().getFirst();
            assertTrue(item.removable());
            operations.remove(item);
        }
        assertEquals("done", Files.readString(this.home.resolve("removed")));
    }

    @Test
    void upgradeRescansAndKeepsTheResultUntilManualRefresh() throws Exception {
        TestCommands.script(this.home.resolve("npm"), """
                case "$1" in
                    list)
                        version=1.0.0
                        if [ -f upgraded ]; then version=1.1.0; fi
                        printf '{"dependencies":{"tool":{"version":"%s"}}}' "$version";;
                    view) echo '"1.1.0"';;
                    install) printf done > upgraded;;
                    *) exit 1;;
                esac
                """);
        try (var operations = this.operations()) {
            operations.scan();
            awaitIdle(operations);
            operations.upgrade(operations.report().items());
            awaitIdle(operations);
            assertEquals("1.1.0", operations.report().items().getFirst().current());
            assertEquals(List.of(false, false, true), this.selections);
            assertEquals("operation.result", operations.details().result().key());

            operations.scan();
            awaitIdle(operations);
            assertFalse(operations.details().hasContent());
        }
    }
}
