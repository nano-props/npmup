package npmup;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.regex.Pattern;

/// Reads the installed packages and registry versions for one package manager.
final class PackageCli {
    private static final Duration QUERY_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration INSTALL_TIMEOUT = Duration.ofMinutes(3);
    private static final Pattern BUN_DIRECTORY = Pattern.compile("^(.+) node_modules \\(([0-9]+) installed\\)$");
    private static final Pattern CUSTOM_SOURCE = Pattern.compile("(?i)^(file:|link:|git|github:|npm:).*");
    // Accept common registry version ranges and tags when the manifest exposes the declaration.
    private static final Pattern REGISTRY_SOURCE = Pattern.compile(
            "(?:[~^<>=*| .0-9xX+-]*[0-9xX*][~^<>=*| .0-9xX+-]*|latest|next|stable)");

    private final PackageManager manager;
    private final Path executable;
    private final CommandLauncher launcher;

    PackageCli(PackageManager manager, Path executable, CommandLauncher launcher) {
        this.manager = manager;
        this.executable = executable;
        this.launcher = launcher;
    }

    List<GlobalPackage> inventory() throws IOException, InterruptedException {
        if (this.manager == PackageManager.BUN) return this.bunInventory();
        String[] arguments = this.manager == PackageManager.NPM
                ? new String[]{"list", "-g", "--depth=0", "--json", "--long"}
                : new String[]{"list", "-g", "--depth=0", "--json"};
        var data = JsonParser.parseString(this.launcher.run(this.executable, QUERY_TIMEOUT, arguments));
        var roots = data.isJsonArray() ? data.getAsJsonArray().asList() : List.of(data);
        var items = new LinkedHashMap<String, GlobalPackage>();
        for (var value : roots) {
            var root = value.getAsJsonObject();
            for (var entry : dependencies(root).entrySet()) {
                String name = entry.getKey();
                GlobalPackage item;
                try {
                    item = this.readDependency(root, name, entry.getValue().getAsJsonObject());
                } catch (RuntimeException e) {
                    item = GlobalPackage.installed(this.manager, name, null, false).failed(e.toString());
                }
                items.merge(name, item, (existing, duplicate) -> existing.failed("Multiple global installation locations"));
            }
        }
        return List.copyOf(items.values());
    }

    String latest(String name) throws IOException, InterruptedException {
        var value = this.launcher.run(this.executable, QUERY_TIMEOUT,
                this.manager.lookupCommand, name + "@latest", "version", "--json");
        return string(JsonParser.parseString(value));
    }

    void install(String name, String version) throws IOException, InterruptedException {
        this.launcher.run(this.executable, INSTALL_TIMEOUT, this.manager.installCommand, "-g", name + "@" + version);
    }

    private GlobalPackage readDependency(JsonObject root, String name, JsonObject dependency) {
        String installedName = string(dependency.get("name"));
        String version = string(dependency.get("version"));
        String path = string(dependency.get("path"));
        boolean custom = bool(dependency.get("link")) || bool(dependency.get("isLink"))
                || (installedName != null && !name.equals(installedName))
                || customSource(dependency.get("resolved")) || customSource(dependency.get("_resolved"))
                || customSource(dependency.get("from")) || customSource(dependency.get("_from"))
                || (this.manager == PackageManager.NPM && path != null && Files.isSymbolicLink(Path.of(path)));
        var item = GlobalPackage.installed(this.manager, name, version, custom);
        if (this.manager != PackageManager.PNPM || item.skip() != null) return item;

        try {
            String rootPath = string(root.get("path"));
            Path project = rootPath == null ? null : Path.of(rootPath);
            if (path != null) {
                Path modules = Path.of(path).getParent();
                if (modules != null && name.startsWith("@")) modules = modules.getParent();
                if (modules != null && modules.endsWith("node_modules") && modules.getParent() != null) {
                    project = modules.getParent();
                }
            }
            if (project == null) throw new IOException("Missing global installation path");
            String source = string(dependencies(readManifest(project)).get(name));
            if (source == null) throw new IOException("Missing dependency declaration");
            return GlobalPackage.installed(this.manager, name, version, !REGISTRY_SOURCE.matcher(source).matches());
        } catch (IOException | RuntimeException e) {
            return item.failed("Could not verify the package source: " + e.getMessage());
        }
    }

    private List<GlobalPackage> bunInventory() throws IOException, InterruptedException {
        String output = this.launcher.run(this.executable, QUERY_TIMEOUT, "pm", "ls", "-g");
        var header = BUN_DIRECTORY.matcher(output.lines().findFirst().orElse(""));
        if (!header.matches()) throw new IOException("Could not read the Bun global installation path");
        if (header.group(2).equals("0")) return List.of();

        var root = Path.of(header.group(1));
        var items = new ArrayList<GlobalPackage>();
        for (var entry : dependencies(readManifest(root)).entrySet()) {
            String name = entry.getKey();
            if (!GlobalPackage.validName(name)) {
                items.add(GlobalPackage.installed(this.manager, name, null, false));
                continue;
            }
            try {
                var path = root.resolve("node_modules").resolve(name);
                var manifest = readManifest(path);
                String spec = string(entry.getValue());
                boolean custom = Files.isSymbolicLink(path) || !name.equals(string(manifest.get("name")))
                        || spec == null || !REGISTRY_SOURCE.matcher(spec).matches();
                items.add(GlobalPackage.installed(this.manager, name, string(manifest.get("version")), custom));
            } catch (IOException | RuntimeException e) {
                items.add(GlobalPackage.installed(this.manager, name, null, false).failed(e.toString()));
            }
        }
        return items;
    }

    private static JsonObject readManifest(Path directory) throws IOException {
        return JsonParser.parseString(Files.readString(directory.resolve("package.json"))).getAsJsonObject();
    }

    private static JsonObject dependencies(JsonObject root) {
        var deps = root.get("dependencies");
        return deps == null || deps.isJsonNull() ? new JsonObject() : deps.getAsJsonObject();
    }

    private static String string(JsonElement element) {
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()
                ? element.getAsString() : null;
    }

    private static boolean customSource(JsonElement element) {
        var source = string(element);
        return source != null && CUSTOM_SOURCE.matcher(source).matches();
    }

    private static boolean bool(JsonElement element) {
        return element != null && element.isJsonPrimitive() && element.getAsBoolean();
    }
}
