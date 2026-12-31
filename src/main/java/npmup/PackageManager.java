package npmup;

import java.util.List;

/// Commands used to look up, install and remove packages from each manager.
enum PackageManager {
    NPM("npm", "view", "install", "uninstall"),
    PNPM("pnpm", "view", "add", "remove"),
    BUN("bun", "info", "add", "remove");

    final String command;
    final String lookupCommand;
    final String installCommand;
    private final String removeCommand;

    PackageManager(String command, String lookupCommand, String installCommand, String removeCommand) {
        this.command = command;
        this.lookupCommand = lookupCommand;
        this.installCommand = installCommand;
        this.removeCommand = removeCommand;
    }

    List<String> removalArguments(String name) { return List.of(this.removeCommand, "-g", name); }

    String removalCommand(String name) { return this.command + " " + String.join(" ", this.removalArguments(name)); }
}
