package npmup;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import niui.ButtonVariant;
import niui.ChoiceList;
import niui.Container.Alignment;
import niui.Niui;
import niui.Tone;
import niui.Ui;

/// Edits preferences without clearing the current package workspace.
final class SettingsDialog {
    private static final System.Logger LOG = System.getLogger(SettingsDialog.class.getName());
    private static final Settings.Language[] LANGUAGES = Settings.Language.values();
    private static final Niui.Appearance[] APPEARANCES = Niui.Appearance.values();
    private static final ChoiceList LANGUAGE_CHOICES = new ChoiceList(Arrays.stream(LANGUAGES)
            .map(language -> language.label).toList());

    private final Path path;
    private final String version;
    private static final Object DIALOG = new Object();
    private static final Object LANGUAGE = new Object();
    private Settings settings;
    private String settingsError = "";

    SettingsDialog(Path path, String version) {
        this.path = path;
        this.version = version;
        try {
            this.settings = Settings.load(path);
        } catch (IOException e) {
            this.settings = new Settings(Niui.Appearance.SYSTEM, Settings.Language.system());
            this.settingsError = "settings.readError";
            LOG.log(System.Logger.Level.WARNING, "Could not read npmup settings", e);
        }
    }

    Settings current() { return this.settings; }

    void open(Ui ui) { ui.openDialog(DIALOG); }

    void show(Ui ui, Messages messages, Runnable languageChanged) {
        ui.dialog(DIALOG, messages.get("settings.title"), () -> {
            ui.caption(messages.get("settings.appearance"));
            var current = this.settings.appearance().ordinal();
            var next = ui.segmented(current, messages.get("settings.system"),
                    messages.get("settings.light"), messages.get("settings.dark"));
            if (next != current) this.save(ui, new Settings(APPEARANCES[next], this.settings.language()));

            ui.separator();
            ui.caption(messages.get("settings.language"));
            var language = this.settings.language().ordinal();
            var selected = ui.select(LANGUAGE, language, messages.get("settings.language"), LANGUAGE_CHOICES);
            if (selected != language) {
                this.save(ui, new Settings(this.settings.appearance(), LANGUAGES[selected]));
                languageChanged.run();
            }
            if (!this.settingsError.isEmpty()) ui.alert(messages.get(this.settingsError), Tone.WARNING);
            ui.row().fillWidth().alignItems(Alignment.CENTER).children(() -> {
                var close = messages.get("dialog.close");
                ui.text(this.version);
                ui.spacer();
                if (ui.button(close, ButtonVariant.SECONDARY)) ui.closeDialog(DIALOG);
            });
        });
    }

    private void save(Ui ui, Settings next) {
        this.settings = next;
        try {
            next.save(this.path);
            this.settingsError = "";
        } catch (IOException e) {
            this.settingsError = "settings.saveError";
            LOG.log(System.Logger.Level.WARNING, "Could not save npmup settings", e);
        }
        ui.requestFrameAfter(1);
    }
}
