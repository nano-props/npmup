package npmup;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import niui.Bitmap;
import org.jspecify.annotations.Nullable;

record PackageManagerLogos(Bitmap npm, Bitmap pnpm, Bitmap bun) {
    // Alpha masks rendered from https://github.com/simple-icons/simple-icons/tree/16.0.0/icons.
    private static final Bitmap NPM_MASK = load(PackageManager.NPM,
            PackageManagerLogos.class.getResourceAsStream("/npmup/logos/npm.png"));
    private static final Bitmap PNPM_MASK = load(PackageManager.PNPM,
            PackageManagerLogos.class.getResourceAsStream("/npmup/logos/pnpm.png"));
    private static final Bitmap BUN_MASK = load(PackageManager.BUN,
            PackageManagerLogos.class.getResourceAsStream("/npmup/logos/bun.png"));

    static PackageManagerLogos tinted(int npm, int pnpm, int bun) {
        return new PackageManagerLogos(tint(NPM_MASK, npm), tint(PNPM_MASK, pnpm), tint(BUN_MASK, bun));
    }

    Bitmap image(PackageManager manager) {
        return switch (manager) {
            case NPM -> this.npm;
            case PNPM -> this.pnpm;
            case BUN -> this.bun;
        };
    }

    private static Bitmap load(PackageManager manager, @Nullable InputStream input) {
        try (input) {
            if (input == null) throw new IOException("Missing logo for " + manager.command);
            return Bitmap.fromPng(input);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Bitmap tint(Bitmap mask, int color) {
        var width = mask.width();
        var height = mask.height();
        var pixels = new int[width * height];
        var rgb = color & 0x00FFFFFF;
        for (var y = 0; y < height; y++) {
            for (var x = 0; x < width; x++) {
                pixels[y * width + x] = (mask.premultipliedArgb(x, y) & 0xFF000000) | rgb;
            }
        }
        return Bitmap.fromArgb(width, height, pixels);
    }
}
