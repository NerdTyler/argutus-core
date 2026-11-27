package com.argutus.core.guide;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure text handling for the new-player guide book: splits the raw
 * guide-pages.txt content into written-book pages and checks a page list
 * against Minecraft's written-book limits. No Bukkit types here, so the
 * parsing and the limits guard unit-test without a server.
 *
 * File format: pages are separated by a line containing only "===".
 * Each page is trimmed (leading/trailing blank lines dropped) and empty
 * pages are skipped.
 */
public final class GuideBook {

    /** Title carried by the in-game book item. */
    public static final String TITLE = "Argutus New Player Guide";
    /** Author carried by the in-game book item. */
    public static final String AUTHOR = "Argutus";

    /** A line containing only this text separates one page from the next. */
    public static final String SEPARATOR = "===";
    /** A Minecraft written book holds at most this many pages. */
    public static final int MAX_PAGES = 100;
    /** A Minecraft written-book page holds at most this many characters. */
    public static final int MAX_PAGE_CHARS = 255;

    private GuideBook() {
    }

    /**
     * Splits raw guide text into trimmed, non-empty pages, in order.
     * Null or blank input yields an empty list.
     */
    public static List<String> parsePages(String rawText) {
        List<String> pages = new ArrayList<>();
        if (rawText == null || rawText.isBlank()) return pages;
        StringBuilder current = new StringBuilder();
        for (String line : rawText.split("\\R", -1)) {
            if (line.trim().equals(SEPARATOR)) {
                addPage(pages, current);
            } else {
                if (current.length() > 0) current.append('\n');
                current.append(line);
            }
        }
        addPage(pages, current);
        return pages;
    }

    private static void addPage(List<String> pages, StringBuilder current) {
        String page = current.toString().trim();
        current.setLength(0);
        if (!page.isEmpty()) pages.add(page);
    }

    /**
     * Human-readable written-book limit violations for a page list; empty
     * when the pages fit a book. The build runs this against the bundled
     * guide-pages.txt, so a text edit that would break the in-game book
     * fails the test suite loudly instead of truncating in game.
     */
    public static List<String> problems(List<String> pages) {
        List<String> problems = new ArrayList<>();
        if (pages.size() > MAX_PAGES) {
            problems.add("guide has " + pages.size() + " pages; a written book holds at most "
                    + MAX_PAGES);
        }
        for (int i = 0; i < pages.size(); i++) {
            int length = pages.get(i).length();
            if (length > MAX_PAGE_CHARS) {
                problems.add("page " + (i + 1) + " is " + length
                        + " characters; a written-book page holds at most " + MAX_PAGE_CHARS);
            }
        }
        return problems;
    }
}
