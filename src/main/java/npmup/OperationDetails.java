package npmup;

import java.util.ArrayList;
import java.util.List;
import niui.ButtonVariant;
import niui.ScrollOptions;
import niui.Tone;
import niui.Ui;
import org.jspecify.annotations.Nullable;

/// Session diagnostics for the current scan and the latest update or removal.
final class OperationDetails {
    record Result(Tone tone, String key, @Nullable Object... values) {
        String text(Messages messages) { return messages.get(this.key, this.values); }
    }

    private static final Object DIALOG = new Object();
    private static final Object SCROLL = new Object();
    private final PathDisplay paths;
    private final List<String> log = new ArrayList<>();
    private @Nullable Result result;
    private boolean notifyResult;

    OperationDetails(PathDisplay paths) { this.paths = paths; }

    void begin() {
        this.log.clear();
        this.result = null;
        this.notifyResult = false;
    }

    void append(String line) { this.log.add(line); }

    void finish(Result result) {
        this.result = result;
        this.notifyResult = true;
    }

    @Nullable Result result() { return this.result; }

    String latestLine(String fallback) {
        return this.log.isEmpty() ? fallback : this.paths.formatText(this.log.getLast());
    }

    boolean hasContent() { return this.result != null || !this.log.isEmpty(); }

    void open(Ui ui) {
        ui.scrollTo(SCROLL, 0);
        ui.openDialog(DIALOG);
    }

    void show(Ui ui, Messages messages, String scanError, List<String> errors) {
        var result = this.result;
        if (this.notifyResult && result != null) {
            ui.toast(result.text(messages), result.tone());
            this.notifyResult = false;
        }
        if (!ui.isDialogOpen(DIALOG)) return;
        var lines = new ArrayList<String>();
        if (result != null) lines.add(result.text(messages));
        lines.addAll(this.log);
        if (!scanError.isEmpty()) lines.add(scanError);
        lines.addAll(errors);
        ui.dialog(DIALOG, messages.get("operation.title"), () -> {
            if (!lines.isEmpty()) {
                var height = Math.min(260, ui.height() * 0.5f);
                ui.scroll(SCROLL, height, new ScrollOptions(ScrollOptions.Scrollbar.HOVER, true), () -> {
                    for (var line : lines) ui.paragraph(this.paths.formatText(line), 13, ui.theme().text());
                });
            }
            ui.row().fillWidth().gap(8).children(() -> {
                if (!lines.isEmpty()) ui.copyButton(messages.get("operation.copy"), String.join("\n", lines));
                var close = messages.get("dialog.close");
                ui.spacer();
                if (ui.button(close, ButtonVariant.SECONDARY)) ui.closeDialog(DIALOG);
            });
        });
    }
}
