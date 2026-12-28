package npmup;

/// Commands used to look up and install packages from each manager.
enum PackageManager {
    NPM("npm", "view", "install"),
    PNPM("pnpm", "view", "add"),
    BUN("bun", "info", "add");

    final String command;
    final String lookupCommand;
    final String installCommand;

    PackageManager(String command, String lookupCommand, String installCommand) {
        this.command = command;
        this.lookupCommand = lookupCommand;
        this.installCommand = installCommand;
    }
}
