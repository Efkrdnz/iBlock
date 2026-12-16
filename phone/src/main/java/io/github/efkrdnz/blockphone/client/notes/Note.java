package io.github.efkrdnz.blockphone.client.notes;

import net.minecraft.text.Text;

/** One note. The first line is its title. Times are epoch milliseconds. */
public final class Note {
    public String id;
    public String text = "";
    public long created;
    public long edited;
    public boolean pinned;

    /** The first non-empty line, or "New note". */
    public String title() {
        for (String line : text.split("\n", -1)) {
            if (!line.isBlank()) {
                return line.strip();
            }
        }
        return Text.translatable("notes.blockphone.untitled").getString();
    }

    /** The text after the title line, on one line, for previews. */
    public String preview() {
        String[] lines = text.strip().split("\n", 2);
        return lines.length < 2 ? "" : lines[1].strip().replace('\n', ' ');
    }

    public int words() {
        String trimmed = text.strip();
        return trimmed.isEmpty() ? 0 : trimmed.split("\\s+").length;
    }
}
