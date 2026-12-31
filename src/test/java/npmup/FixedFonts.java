package npmup;

import niui.Fonts;

final class FixedFonts implements Fonts {
    @Override public Metrics measure(String text, float size, boolean bold) {
        return new Metrics(text.length() * size / 2, size * 0.8f, size * 0.2f);
    }

    @Override public CaretOffsets caretOffsets(String text, float size, int offset) {
        return new CaretOffsets(offset * size / 2, offset * size / 2);
    }

    @Override public int textIndex(String text, float size, float x) {
        return Math.clamp(Math.round(2 * x / size), 0, text.length());
    }
}
