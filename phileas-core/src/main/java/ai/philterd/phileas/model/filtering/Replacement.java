/*
 *     Copyright 2025 Philterd, LLC @ https://www.philterd.ai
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
package ai.philterd.phileas.model.filtering;

public class Replacement {

    private final String replacement;
    private String salt;
    private boolean applied = true;
    private String color;
    private String strategy;

    public Replacement(final String replacement) {
        this.replacement = replacement;
    }

    public Replacement(final String replacement, final boolean applied) {
        this.replacement = replacement;
        this.applied = applied;
    }

    public Replacement(final String replacement, final String salt) {
        this.replacement = replacement;
        this.salt = salt;
    }

    public String getReplacement() {
        return replacement;
    }

    public String getSalt() {
        return salt;
    }

    public String getColor() {
        return color;
    }

    public void setColor(final String color) {
        this.color = color;
    }

    /**
     * @return The strategy that made this replacement, such as {@code CRYPTO_REPLACE}, or {@code null} when it is
     *         not known (the value was not replaced, or was replaced without a strategy, as a column a document's
     *         column rules redact whole). When {@code FPE_ENCRYPT_REPLACE} cannot encrypt a value and redacts it
     *         instead, this is {@code REDACT}; when {@code MAP_REPLACE} uses its fallback, it is the fallback; when
     *         the strategy is not one the filter implements and it redacts by default, it is {@code REDACT}. A date
     *         strategy such as {@code SHIFT} that cannot read a date and redacts it reports its own name. In plain
     *         text filtering, a value reported as {@code CRYPTO_REPLACE} or {@code FPE_ENCRYPT_REPLACE} was always
     *         encrypted; a PDF or Office document can split a span and give its pieces other replacements.
     */
    public String getStrategy() {
        return strategy;
    }

    /**
     * Sets the strategy that made this replacement. It is kept in upper case, since policies name strategies in
     * any case.
     * @param strategy The strategy.
     * @return This replacement.
     */
    public Replacement withStrategy(final String strategy) {
        this.strategy = strategy == null ? null : strategy.toUpperCase(java.util.Locale.ROOT);
        return this;
    }

    public boolean isApplied() {
        return applied;
    }

    public void setApplied(boolean applied) {
        this.applied = applied;
    }

}
