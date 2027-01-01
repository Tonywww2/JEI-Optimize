package com.tonywww.jeioptimize.core.index;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Generation-scoped, single-threaded preparation of immutable search inputs. No ingredient snapshots. */
public final class PreparedSearchText {
    private static final Pattern SEPARATOR = Pattern.compile("(?=[A-Z_-])|\\s+");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final int MAX_NAME_LENGTH = 256;
    private static final int MAX_NAMES = 8192;
    private static final int MAX_REGISTRY_KEYS = 32768;
    private static final int MAX_DISPLAY_NAMES = 24_576;
    private static final int MAX_DISPLAY_CHARS = 384 * 1024;

    private record Token(String root, String system, String english) {}

    private final Locale systemLocale;
    private final Locale displayLocale;
    private final Map<String, String> displayNames = new HashMap<>();
    private int displayChars;
    private final Map<String, Token> names = new HashMap<>();
    private final Map<String, List<String>> abbreviations = new HashMap<>();
    private final Map<Object, String> registryKeys = new IdentityHashMap<>();
    // Direct-mapped tables cap retention even for randomized tooltip lines. Every hit compares
    // the complete String and the actual transform, including the locale or Pattern instance.
    private record Split(Pattern pattern, String source, String[] words) {}
    private String[] recent;
    private Split[] splits;
    private int foldHits;
    private int splitHits;
    private int splitMisses;

    public PreparedSearchText(Locale systemLocale) {
        this(systemLocale, systemLocale);
    }

    public PreparedSearchText(Locale systemLocale, Locale displayLocale) {
        this.systemLocale = systemLocale;
        this.displayLocale = displayLocale;
    }

    public boolean displayNamesFull() {
        return displayNames.size() >= MAX_DISPLAY_NAMES || displayChars >= MAX_DISPLAY_CHARS;
    }

    /** Candidates are just strings. No entry is associated with an item until JEI supplies the live text. */
    public String prepareDisplayName(String value) {
        if (value == null || value.isEmpty() || value.length() > 96 || displayNamesFull()
            || value.indexOf('%') >= 0 || value.indexOf('\u00a7') >= 0 || displayNames.containsKey(value)) {
            return null;
        }
        String folded = value.toLowerCase(displayLocale);
        displayNames.put(value, folded);
        displayChars += folded.length();
        return folded;
    }

    public String displayName(String liveText, Locale locale) {
        return displayLocale.equals(locale) ? displayNames.get(liveText) : null;
    }

    public int displayNameCount() {
        return displayNames.size();
    }

    /**
     * Only for the actual lowercasing call after JEI and the renderer have produced the text.
     * Never reuse a list of lines for an ingredient, including two instances with identical IDs.
     */
    public String lowercaseLine(String text, Locale locale) {
        if (text.length() < 4 || text.length() > 192 || !displayLocale.equals(locale)) {
            return text.toLowerCase(locale);
        }
        if (recent == null) {
            recent = new String[2048];
        }
        int slot = (text.hashCode() & 1023) << 1;
        if (text.equals(recent[slot])) {
            foldHits++;
            return recent[slot] == recent[slot + 1] ? text : recent[slot + 1];
        }
        String result = text.toLowerCase(locale);
        recent[slot] = text;
        recent[slot + 1] = result;
        return result;
    }

    /** Preserve Pattern's exact flags and split semantics. No returned mutable array is shared. */
    public String[] words(Pattern pattern, CharSequence input) {
        if (!(input instanceof String text) || text.length() > 192) {
            return pattern.split(input);
        }
        if (splits == null) {
            splits = new Split[512];
        }
        int slot = text.hashCode() & (splits.length - 1);
        Split known = splits[slot];
        if (known != null && known.pattern == pattern && known.source.equals(text)) {
            splitHits++;
            return known.words.clone();
        }
        splitMisses++;
        String[] result = pattern.split(text);
        if (result.length <= 16) {
            splits[slot] = new Split(pattern, text, result.clone());
        }
        return result;
    }

    public int foldHits() { return foldHits; }
    public int splitHits() { return splitHits; }
    public int splitMisses() { return splitMisses; }

    public void prepareMod(String id, String displayName) {
        prepareName(id);
        if (prepareName(displayName) == null || abbreviations.containsKey(displayName)) {
            return;
        }
        String[] words = SEPARATOR.split(displayName);
        List<String> forms = words.length <= 1 ? List.of() : List.of(initials(words, 1), initials(words, 2));
        abbreviations.put(displayName, forms);
        forms.forEach(this::prepareName);
    }

    private static String initials(String[] words, int count) {
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            result.append(word, 0, Math.min(word.length(), count));
        }
        return result.toString();
    }

    private Token prepareName(String name) {
        if (name == null || name.length() > MAX_NAME_LENGTH) {
            return null;
        }
        Token known = names.get(name);
        if (known != null || names.size() >= MAX_NAMES) {
            return known;
        }
        String root = normalize(name, Locale.ROOT);
        String system = systemLocale.equals(Locale.ROOT) ? root : normalize(name, systemLocale);
        Token token = new Token(root, system, name.toLowerCase(Locale.ENGLISH));
        names.put(name, token);
        return token;
    }

    private static String normalize(String name, Locale locale) {
        return WHITESPACE.matcher(name.toLowerCase(locale)).replaceAll("");
    }

    public List<String> abbreviations(String name) {
        return abbreviations.get(name);
    }

    public String lowercaseEnglish(String name) {
        Token token = names.get(name);
        return token == null ? null : token.english();
    }

    /**
     * JEI supplies the final set after applying live aliases and search settings. Keep JEI's
     * insertion order and fresh output set. An unrecognized input is a miss, never an omission.
     */
    public boolean normalizeNames(Set<String> inputs, Set<String> output, Locale locale) {
        boolean root = Locale.ROOT.equals(locale);
        if ((!root && !systemLocale.equals(locale)) || !output.isEmpty()) {
            return false;
        }
        for (String input : inputs) {
            Token token = names.get(input);
            if (token == null) {
                // Dynamic aliases can appear after recipe registration.
                token = prepareName(input);
                if (token == null) {
                    output.clear();
                    return false;
                }
            }
            output.add(root ? token.root() : token.system());
        }
        return true;
    }

    public boolean registryKeysFull() {
        return registryKeys.size() >= MAX_REGISTRY_KEYS;
    }

    /** Only the exact immutable registry key can reuse its prepared text. */
    public void prepareRegistryKey(Object key, String text) {
        if (!registryKeysFull() && text.length() <= 512) {
            registryKeys.put(key, text);
        }
    }

    public String registryKeyText(Object key) {
        return registryKeys.get(key);
    }

    public int nameCount() {
        return names.size();
    }

    public int registryKeyCount() {
        return registryKeys.size();
    }
}
