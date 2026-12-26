/*
 *     Copyright 2026 Philterd, LLC @ https://www.philterd.ai
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package ai.philterd.phileas.services.classes;

import ai.philterd.phileas.model.filtering.ClassDecision;
import ai.philterd.phileas.model.filtering.Position;
import ai.philterd.phileas.policy.filters.ClassCueWords;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Decides whether an address is residential, organizational, or of an unknown role, from the words around it, and,
 * when the street address filter has {@code classifications}, from a decision model.
 */
public final class AddressClassifier {

    private static final int LONGEST_DEFAULT_CUE = 3 + DefaultClassCues.NAME_MAX_WORDS;

    private final List<ClassCue> residential;
    private final List<ClassCue> organizational;
    private final int windowSize;
    private final int longestOrganizationalCue;
    private final AddressRoleModel model;

    // The model's decisions for each text, by the address's start and end, so the street address and ZIP code
    // filters ask about an address once. Held only as long as the text is.
    private final Map<String, Map<Long, ClassDecision>> decisions = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * @param classCues The street address filter's {@code classCues}, or {@code null} for the default cue words.
     * @param windowSize The street address filter's window size.
     */
    public AddressClassifier(final Map<String, ClassCueWords> classCues, final int windowSize) {
        this(classCues, windowSize, null);
    }

    /**
     * @param classCues The street address filter's {@code classCues}, or {@code null} for the default cue words.
     * @param windowSize The street address filter's window size.
     * @param model The decision model from the street address filter's {@code classifications}, or {@code null}.
     */
    public AddressClassifier(final Map<String, ClassCueWords> classCues, final int windowSize,
                             final AddressRoleModel model) {
        this.model = model;
        final ClassCueSettings settings = new ClassCueSettings("streetAddress", classCues,
                Set.of(AbstractFilterStrategy.RESIDENTIAL, AbstractFilterStrategy.ORGANIZATIONAL));
        this.residential = settings.with(AbstractFilterStrategy.RESIDENTIAL, DefaultClassCues.RESIDENTIAL);
        this.organizational = settings.with(AbstractFilterStrategy.ORGANIZATIONAL, DefaultClassCues.ORGANIZATIONAL);
        this.windowSize = windowSize;
        this.longestOrganizationalCue = Math.max(LONGEST_DEFAULT_CUE,
                organizational.stream().mapToInt(cue -> cue.words().size()).max().orElse(0));
    }

    /**
     * The class of a street address. Residential wins, so an address with both kinds of cue is not taken for a
     * business's.
     * @param input The text the address is in.
     * @param start Where the address starts.
     * @param end Where the address ends.
     * @return The class.
     */
    public String classifyStreetAddress(final String input, final int start, final int end) {
        final ClassDecision decision = decideStreetAddress(input, start, end);
        return decision == null ? classifyByCues(input, start, end) : decision.className();
    }

    /**
     * How the class of a street address is decided, when there is a decision model: by the cue words, or, for an
     * address they leave {@code role-unknown} or in {@code model} mode, by the model.
     * @param input The text the address is in.
     * @param start Where the address starts.
     * @param end Where the address ends.
     * @return The decision, or {@code null} when there is no decision model.
     */
    public ClassDecision decideStreetAddress(final String input, final int start, final int end) {

        if (model == null) {
            return null;
        }

        final Map<Long, ClassDecision> forInput;
        synchronized (decisions) {
            forInput = decisions.computeIfAbsent(input, key -> Collections.synchronizedMap(new HashMap<>()));
        }
        return forInput.computeIfAbsent(((long) start << 32) | end, key -> {
            if (!model.asksEveryAddress()) {
                final String cued = classifyByCues(input, start, end);
                if (!AbstractFilterStrategy.ROLE_UNKNOWN.equals(cued)) {
                    return new ClassDecision(cued, null, ClassDecision.CUES, null);
                }
            }
            return model.decide(input, start, end);
        });

    }

    // The class the cue words give a street address.
    private String classifyByCues(final String input, final int start, final int end) {

        if (CueText.contains(CueText.wordsOf(CueText.before(input, start, windowSize)), residential)
                || CueText.contains(CueText.after(input, end, windowSize), residential)) {
            return AbstractFilterStrategy.RESIDENTIAL;
        }

        final List<CueText.Part> before = CueText.before(input, start, longestOrganizationalCue);
        final List<CueText.Part> words = before.stream().filter(CueText.Part::isWord).toList();

        for (final ClassCue cue : organizational) {
            if (isRightBefore(cue, input, before, words)) {
                return AbstractFilterStrategy.ORGANIZATIONAL;
            }
        }

        return AbstractFilterStrategy.ROLE_UNKNOWN;

    }

    /**
     * The class of a ZIP code: that of the street address before it, when exactly one ends within the ZIP code
     * filter's window before it.
     * @param input The text the ZIP code is in.
     * @param start Where the ZIP code starts.
     * @param zipCodeWindowSize The ZIP code filter's window size.
     * @param addresses The street addresses in the text, by where each ends.
     * @return The class.
     */
    public String classifyZipCode(final String input, final int start, final int zipCodeWindowSize,
                                  final NavigableMap<Integer, Position> addresses) {
        final Position address = addressBefore(input, start, zipCodeWindowSize, addresses);
        return address == null ? AbstractFilterStrategy.ROLE_UNKNOWN
                : classifyStreetAddress(input, address.getStart(), address.getEnd());
    }

    /**
     * How the class of a ZIP code is decided, when there is a decision model: as that of the street address before
     * it, or {@code role-unknown} by the cue word rules when there is none.
     * @param input The text the ZIP code is in.
     * @param start Where the ZIP code starts.
     * @param zipCodeWindowSize The ZIP code filter's window size.
     * @param addresses The street addresses in the text, by where each ends.
     * @return The decision, or {@code null} when there is no decision model.
     */
    public ClassDecision decideZipCode(final String input, final int start, final int zipCodeWindowSize,
                                       final NavigableMap<Integer, Position> addresses) {
        if (model == null) {
            return null;
        }
        final Position address = addressBefore(input, start, zipCodeWindowSize, addresses);
        return address == null ? new ClassDecision(AbstractFilterStrategy.ROLE_UNKNOWN, null, ClassDecision.CUES, null)
                : decideStreetAddress(input, address.getStart(), address.getEnd());
    }

    // The street address that ends within the ZIP code filter's window before a ZIP code, when exactly one does.
    private static Position addressBefore(final String input, final int start, final int zipCodeWindowSize,
                                          final NavigableMap<Integer, Position> addresses) {

        final List<CueText.Part> words = CueText.before(input, start, zipCodeWindowSize).stream()
                .filter(CueText.Part::isWord).toList();
        if (words.isEmpty()) {
            return null;
        }

        final Map<Integer, Position> near = addresses.subMap(words.get(0).start(), false, start, true);
        return near.size() == 1 ? near.values().iterator().next() : null;

    }

    // Whether the cue, with what follows it, is the last thing before the address, apart from punctuation.
    private static boolean isRightBefore(final ClassCue cue, final String input, final List<CueText.Part> parts,
                                         final List<CueText.Part> words) {

        final List<String> cueWords = cue.words();

        return switch (cue.then()) {
            case NOTHING -> endsWith(words, words.size(), cueWords);
            case NUMBER -> !words.isEmpty()
                    && words.get(words.size() - 1).word().chars().allMatch(Character::isDigit)
                    && endsWith(words, words.size() - 1, cueWords);
            case NAME -> {
                for (int i = cueWords.size(); i < words.size(); i++) {
                    if (endsWith(words, i, cueWords) && isName(input, parts, words.get(i - 1), words.get(words.size() - 1))) {
                        yield true;
                    }
                }
                yield false;
            }
        };

    }

    // Whether the words up to an index end with the cue's.
    private static boolean endsWith(final List<CueText.Part> words, final int to, final List<String> cueWords) {
        final int from = to - cueWords.size();
        if (from < 0) {
            return false;
        }
        for (int i = 0; i < cueWords.size(); i++) {
            if (!words.get(from + i).word().equals(cueWords.get(i))) {
                return false;
            }
        }
        return true;
    }

    // Whether the parts after the cue's last word, through the last word before the address, are a name on its line.
    private static boolean isName(final String input, final List<CueText.Part> parts, final CueText.Part cueEnd,
                                  final CueText.Part nameEnd) {

        final List<CueText.Part> name = parts.subList(parts.indexOf(cueEnd) + 1, parts.indexOf(nameEnd) + 1);
        if (name.isEmpty() || name.size() > DefaultClassCues.NAME_MAX_WORDS
                || !CueText.isWordCharacter(input.codePointBefore(cueEnd.end()))) {
            return false;
        }

        int previousEnd = cueEnd.end();
        for (final CueText.Part part : name) {
            for (int i = previousEnd; i < part.start(); i++) {
                if (input.charAt(i) != ' ' && input.charAt(i) != '\t') {
                    return false;
                }
            }
            if (!isNameWord(input.substring(part.start(), part.end()), part == nameEnd)) {
                return false;
            }
            previousEnd = part.end();
        }

        return true;

    }

    private static boolean isNameWord(final String part, final boolean last) {

        String text = part;
        if (last) {
            // Punctuation after the last word ends the name.
            while (!text.isEmpty() && !CueText.isWordCharacter(text.codePointBefore(text.length()))) {
                text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
            }
        }

        if (DefaultClassCues.NAME_JOINERS.contains(text.toLowerCase(Locale.ROOT))) {
            return true;
        }

        return !text.isEmpty() && Character.isUpperCase(text.codePointAt(0))
                && !DefaultClassCues.NAME_EXCLUDED.contains(CueText.word(text))
                && text.codePoints().allMatch(c -> CueText.isWordCharacter(c) || ".'\u2019-".indexOf(c) >= 0);

    }

}
