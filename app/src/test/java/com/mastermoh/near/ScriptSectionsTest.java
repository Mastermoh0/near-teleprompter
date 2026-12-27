package com.mastermoh.near;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class ScriptSectionsTest {
    @Test public void parsesMarkdownHeadingsAndBracketCues() {
        String script = "# Intro\nWelcome back.\n\n[Hook]\nWatch this.\n## Main Point\nDetails here.\n[PAUSE]\nWrap up.";
        List<ScriptSections.Section> sections = ScriptSections.parse(script);
        assertEquals(4, sections.size());
        assertEquals("Intro", sections.get(0).label);
        assertEquals(0, sections.get(0).offset);
        assertEquals("Hook", sections.get(1).label);
        assertEquals("Main Point", sections.get(2).label);
        assertEquals("PAUSE", sections.get(3).label);
    }

    @Test public void ignoresEmptyMarkersAndPlainText() {
        String script = "Just plain text.\n#\n[]\n[   ]\nNormal [inline] note.";
        assertTrue(ScriptSections.parse(script).isEmpty());
    }

    @Test public void formatsDurationFromWordsAndPace() {
        assertEquals("0:00", ScriptSections.formatDuration(0, 120));
        assertEquals("1:00", ScriptSections.formatDuration(120, 120));
        assertEquals("0:30", ScriptSections.formatDuration(60, 120));
    }
}
