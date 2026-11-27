package com.argutus.core.market;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/**
 * Live DivinityEconomy prices for the market GUI, read through
 * PlaceholderAPI. DE publishes its market values as placeholders
 * (documented in DE's own config comments):
 *
 *   %de_material_SValue_&lt;material&gt;_&lt;amount&gt;%        formatted sell value
 *   %de_raw_material_SValue_&lt;material&gt;_&lt;amount&gt;%    raw numeric sell value
 *   %de_material_BValue_...% / %de_raw_material_BValue_...%    the buy equivalents
 *
 * The raw variants are the ones parsed for arithmetic; the formatted
 * variant is only ever used as a display string, and only when no raw
 * value resolves. A placeholder that comes back unresolved (PAPI hands
 * the input text back untouched when DE's expansion is not answering),
 * blank, or non-numeric yields "no price" - the GUI then falls back to
 * its honest "price is set by the market at sale" labels. Nothing here
 * ever throws or invents a number.
 *
 * The actual PlaceholderAPI call is injected as a resolver function
 * (see {@link PapiBridge}), bound to one player per menu render. A
 * null resolver - PlaceholderAPI absent, or prices switched off in
 * config - makes every lookup empty, which is exactly the 1.5.0
 * behaviour. All of the string logic is pure and unit-tested.
 */
public final class DePrices {

    private final Function<String, String> resolver;

    /** @param resolver placeholder resolver bound to a player, or null
     *                  when live prices are unavailable. */
    public DePrices(Function<String, String> resolver) {
        this.resolver = resolver;
    }

    /** Whether a resolver exists at all (prices may still fail per item). */
    public boolean available() {
        return resolver != null;
    }

    // ------------------------------------------------------------ placeholders

    /** Raw numeric sell value placeholder, e.g. for COARSE_DIRT x1:
     *  %de_raw_material_SValue_COARSE_DIRT_1% */
    public static String rawSellPlaceholder(String materialName, int amount) {
        return "%de_raw_material_SValue_" + materialName + "_" + amount + "%";
    }

    /** Raw numeric buy value placeholder (BValue twin of the sell one). */
    public static String rawBuyPlaceholder(String materialName, int amount) {
        return "%de_raw_material_BValue_" + materialName + "_" + amount + "%";
    }

    /** Formatted sell value placeholder (DE's own currency formatting). */
    public static String formattedSellPlaceholder(String materialName, int amount) {
        return "%de_material_SValue_" + materialName + "_" + amount + "%";
    }

    /** Formatted buy value placeholder. */
    public static String formattedBuyPlaceholder(String materialName, int amount) {
        return "%de_material_BValue_" + materialName + "_" + amount + "%";
    }

    // ------------------------------------------------------------ parsing

    /**
     * Parses a resolved raw placeholder into a price. Tolerates
     * thousands separators, surrounding spaces and a leading "$".
     * Returns empty for null/blank input, unresolved placeholder echoes
     * (anything still containing '%'), non-numeric text, and negative
     * or non-finite numbers.
     */
    public static Optional<Double> parseRawValue(String resolved) {
        if (resolved == null) return Optional.empty();
        String text = resolved.trim();
        if (text.isEmpty() || text.indexOf('%') >= 0) return Optional.empty();
        text = text.replace(",", "").replace(" ", "");
        if (text.startsWith("$")) text = text.substring(1);
        if (text.isEmpty()) return Optional.empty();
        try {
            double value = Double.parseDouble(text);
            if (Double.isNaN(value) || Double.isInfinite(value) || value < 0) {
                return Optional.empty();
            }
            return Optional.of(value);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** "$1,234.50" style formatting for a price this code parsed itself. */
    public static String money(double value) {
        return "$" + String.format(Locale.US, "%,.2f", value);
    }

    // ------------------------------------------------------------ quotes

    /**
     * The prices known for one GUI line: a unit price, the total for
     * the click amount, the total for the shift-click amount, and a
     * ready-to-show unit price string (our formatting of the raw unit
     * price when it resolved, else DE's own formatted string, else
     * absent). Any field may be empty; {@link #hasAnyPrice()} is the
     * GUI's cue to show prices at all for the line.
     */
    public record Quote(Optional<Double> unit, Optional<Double> clickTotal,
                        Optional<Double> shiftTotal, Optional<String> unitDisplay) {
        public boolean hasAnyPrice() {
            return unit.isPresent() || clickTotal.isPresent()
                    || shiftTotal.isPresent() || unitDisplay.isPresent();
        }
    }

    /** Sell quote for one inventory line: unit price, the total for
     *  {@code clickAmount} (one stack) and for {@code shiftAmount} (all). */
    public Quote sellQuote(String materialName, int clickAmount, int shiftAmount) {
        Optional<Double> unit = sellValue(materialName, 1);
        Optional<Double> click = clickAmount == 1 ? unit : sellValue(materialName, clickAmount);
        Optional<Double> shift = shiftAmount == clickAmount ? click
                : sellValue(materialName, shiftAmount);
        return new Quote(unit, click, shift, unitDisplay(unit, true, materialName));
    }

    /** Buy quote for one catalogue line: unit price and the total for
     *  a full stack of {@code stackAmount}. */
    public Quote buyQuote(String materialName, int stackAmount) {
        Optional<Double> unit = buyValue(materialName, 1);
        Optional<Double> stack = stackAmount == 1 ? unit : buyValue(materialName, stackAmount);
        return new Quote(unit, unit, stack, unitDisplay(unit, false, materialName));
    }

    private Optional<String> unitDisplay(Optional<Double> unit, boolean sell,
                                         String materialName) {
        if (unit.isPresent()) return Optional.of(money(unit.get()));
        // No raw number: DE's own formatted string is display-only.
        return sell ? sellDisplay(materialName, 1) : buyDisplay(materialName, 1);
    }

    // ------------------------------------------------------------ lore lines

    /**
     * The price/click lore lines for a Sell view item, in display
     * order: an optional "Sell price: ... each" line, then the click
     * and shift-click lines with totals appended where known. With a
     * completely empty quote this returns just the two click lines,
     * worded exactly as in 1.5.0.
     */
    public static List<String> sellLines(Quote quote, int clickAmount, int shiftAmount) {
        List<String> lines = new ArrayList<>();
        if (quote.unitDisplay().isPresent()) {
            lines.add("Sell price: " + quote.unitDisplay().get() + " each");
        }
        StringBuilder click = new StringBuilder("Click: sell one stack (" + clickAmount + ")");
        quote.clickTotal().ifPresent(total -> click.append(" for ").append(money(total)));
        lines.add(click.toString());
        StringBuilder shift = new StringBuilder("Shift-click: sell all " + shiftAmount);
        quote.shiftTotal().ifPresent(total -> shift.append(" for ").append(money(total)));
        lines.add(shift.toString());
        return lines;
    }

    /**
     * The price/click lore lines for a Buy view item: an optional
     * "Buy price: ... each" line, then the click and shift-click lines
     * with totals appended where known.
     */
    public static List<String> buyLines(Quote quote, int stackSize) {
        List<String> lines = new ArrayList<>();
        if (quote.unitDisplay().isPresent()) {
            lines.add("Buy price: " + quote.unitDisplay().get() + " each");
        }
        StringBuilder click = new StringBuilder("Click: buy 1");
        quote.unit().ifPresent(unit -> click.append(" for ").append(money(unit)));
        lines.add(click.toString());
        StringBuilder shift = new StringBuilder("Shift-click: buy a stack (" + stackSize + ")");
        quote.shiftTotal().ifPresent(total -> shift.append(" for ").append(money(total)));
        lines.add(shift.toString());
        return lines;
    }

    // ------------------------------------------------------------ resolution

    /** Raw sell value of {@code amount} of a material, if it resolves. */
    public Optional<Double> sellValue(String materialName, int amount) {
        return resolveValue(rawSellPlaceholder(materialName, amount), materialName, amount);
    }

    /** Raw buy value of {@code amount} of a material, if it resolves. */
    public Optional<Double> buyValue(String materialName, int amount) {
        return resolveValue(rawBuyPlaceholder(materialName, amount), materialName, amount);
    }

    /** DE's formatted sell string for display, if it resolves. */
    public Optional<String> sellDisplay(String materialName, int amount) {
        return resolveDisplay(formattedSellPlaceholder(materialName, amount), materialName, amount);
    }

    /** DE's formatted buy string for display, if it resolves. */
    public Optional<String> buyDisplay(String materialName, int amount) {
        return resolveDisplay(formattedBuyPlaceholder(materialName, amount), materialName, amount);
    }

    private Optional<Double> resolveValue(String placeholder, String materialName, int amount) {
        if (resolver == null || !usable(materialName, amount)) return Optional.empty();
        try {
            return parseRawValue(resolver.apply(placeholder));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private Optional<String> resolveDisplay(String placeholder, String materialName, int amount) {
        if (resolver == null || !usable(materialName, amount)) return Optional.empty();
        try {
            String resolved = resolver.apply(placeholder);
            if (resolved == null) return Optional.empty();
            String text = resolved.trim();
            // Unresolved placeholders come back as the input text (or
            // still containing DE's %de_...% shape): never display that.
            if (text.isEmpty() || text.equals(placeholder) || text.contains("%de_")) {
                return Optional.empty();
            }
            return Optional.of(text);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static boolean usable(String materialName, int amount) {
        return materialName != null && !materialName.isBlank() && amount >= 1;
    }
}
