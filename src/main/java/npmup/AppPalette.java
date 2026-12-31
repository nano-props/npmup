package npmup;

import niui.Theme;
import niui.Ui;
import niui.icons.Icon;

record AppPalette(Theme theme, int well, int highlight,
        int blue, int red, int gold, int plum) {
    static final Theme.Metrics METRICS = new Theme.Metrics(28, 24, 4, 6, 10, 6);
    static final AppPalette LIGHT = new AppPalette(new Theme(
            0xFFE9EBEF, 0xFFFBFBFC, 0xFFD9DDE4, 0xFF24272E, 0xFF5C6370,
            0xFF2B66D2, 0xFF275EC2, 0xFF2153AD, 0xFFFFFFFF, 0xFF2B66D2,
            0xFFEDEFF3, 0xFFE3E7ED, 0xFFC9DCFA, METRICS),
            0xFFF0F2F6, 0xFFDFE9FA,
            0xFF2B66D2, 0xFFC2373A, 0xFF885700, 0xFF7446A0);
    static final AppPalette DARK = new AppPalette(new Theme(
            0xFF15171C, 0xFF1B1E24, 0xFF343941, 0xFFD4D8DF, 0xFF959CA8,
            0xFF3D6FC4, 0xFF4579CC, 0xFF305FAE, 0xFFFFFFFF, 0xFF78AEF2,
            0xFF252932, 0xFF2B303A, 0xFF2C4468, METRICS),
            0xFF23272E, 0xFF26364D,
            0xFF78AEF2, 0xFFF07F7F, 0xFFE2BA6A, 0xFFD898E0);

    int managerColor(PackageManager manager) {
        return switch (manager) {
            case NPM -> this.red();
            case PNPM -> this.gold();
            case BUN -> this.plum();
        };
    }

    static void mark(Ui ui, float size, Icon icon, int fill, int ink) {
        mark(ui, size, icon, fill, ink, false);
    }

    static void mark(Ui ui, float size, Icon icon, int fill, int ink, boolean spinning) {
        var iconSize = 16;
        var inset = (size - iconSize) / 2;
        ui.column().width(size).height(size).rounded(6).padding(inset).background(fill).children(() -> {
            if (spinning) ui.spinningIcon(icon, iconSize, ink, 1.15);
            else ui.icon(icon, iconSize, ink);
        });
    }

}
