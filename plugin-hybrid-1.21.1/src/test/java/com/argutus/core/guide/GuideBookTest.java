package com.argutus.core.guide;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuideBookTest {

    @Test
    void splitsOnSeparatorLines() {
        List<String> pages = GuideBook.parsePages("Page one\n===\nPage two\n===\nPage three");
        assertEquals(List.of("Page one", "Page two", "Page three"), pages);
    }

    @Test
    void separatorMayHaveSurroundingWhitespace() {
        List<String> pages = GuideBook.parsePages("One\n  ===  \nTwo");
        assertEquals(List.of("One", "Two"), pages);
    }

    @Test
    void trimsPagesAndSkipsEmptyOnes() {
        List<String> pages = GuideBook.parsePages(
                "\n\n  First page  \n\n===\n\n===\n   \n===\nSecond page\n\n");
        assertEquals(List.of("First page", "Second page"), pages);
    }

    @Test
    void internalBlankLinesAreKept() {
        List<String> pages = GuideBook.parsePages("Title\n\nBody text");
        assertEquals(List.of("Title\n\nBody text"), pages);
    }

    @Test
    void noSeparatorMeansOnePage() {
        assertEquals(List.of("Just one page"), GuideBook.parsePages("Just one page"));
    }

    @Test
    void blankInputYieldsNoPages() {
        assertEquals(List.of(), GuideBook.parsePages(null));
        assertEquals(List.of(), GuideBook.parsePages(""));
        assertEquals(List.of(), GuideBook.parsePages("  \n===\n  "));
    }

    @Test
    void problemsFlagsOversizedPages() {
        String oversized = "x".repeat(GuideBook.MAX_PAGE_CHARS + 1);
        List<String> problems = GuideBook.problems(List.of("fine", oversized));
        assertEquals(1, problems.size());
        assertTrue(problems.get(0).contains("page 2"));
    }

    @Test
    void problemsFlagsTooManyPages() {
        List<String> pages = new java.util.ArrayList<>();
        for (int i = 0; i < GuideBook.MAX_PAGES + 1; i++) pages.add("p" + i);
        List<String> problems = GuideBook.problems(pages);
        assertEquals(1, problems.size());
        assertTrue(problems.get(0).contains("pages"));
    }

    @Test
    void problemsEmptyForFittingPages() {
        assertEquals(List.of(), GuideBook.problems(List.of("a", "b")));
        assertEquals(List.of(), GuideBook.problems(List.of()));
    }

    /**
     * The guard that matters: the REAL bundled guide text must fit a
     * written book, so a future text edit that overflows a page (or the
     * page count) fails the build here instead of truncating in game.
     */
    @Test
    void bundledGuideFitsWrittenBookLimits() throws IOException {
        String raw;
        try (InputStream in = getClass().getResourceAsStream("/guide-pages.txt")) {
            assertNotNull(in, "bundled guide-pages.txt is missing from the classpath");
            raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        List<String> pages = GuideBook.parsePages(raw);
        assertFalse(pages.isEmpty(), "bundled guide parsed to zero pages");
        assertTrue(pages.size() <= GuideBook.MAX_PAGES,
                "bundled guide has " + pages.size() + " pages, over the "
                        + GuideBook.MAX_PAGES + "-page book limit");
        for (int i = 0; i < pages.size(); i++) {
            assertTrue(pages.get(i).length() <= GuideBook.MAX_PAGE_CHARS,
                    "bundled guide page " + (i + 1) + " is " + pages.get(i).length()
                            + " characters, over the " + GuideBook.MAX_PAGE_CHARS + "-char limit");
        }
        assertEquals(List.of(), GuideBook.problems(pages));
    }
}
