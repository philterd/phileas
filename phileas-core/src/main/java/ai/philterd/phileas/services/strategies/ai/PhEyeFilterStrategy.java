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
package ai.philterd.phileas.services.strategies.ai;

import ai.philterd.phileas.model.conditions.ParsedCondition;
import ai.philterd.phileas.model.conditions.ParserListener;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Replacement;
import ai.philterd.phileas.policy.Crypto;
import ai.philterd.phileas.policy.FPE;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.anonymization.AnonymizationService;
import ai.philterd.phileas.services.context.ContextService;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import ai.philterd.phileas.utils.Encryption;
import ai.philterd.phileas.utils.FormatPreservingEncryptionException;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.RandomStringUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;
import java.util.Locale;
import java.util.Set;

public class PhEyeFilterStrategy extends AbstractFilterStrategy {

    private static final Logger LOGGER = LogManager.getLogger(PhEyeFilterStrategy.class);

    private final FilterType filterType = FilterType.OTHER;

    /** The Ph-Eye filter implements neither LAST_4 nor MAP_REPLACE. */
    @Override
    public Set<String> getAcceptedStrategies() {
        return Set.of(REDACT, RANDOM_REPLACE, STATIC_REPLACE, CRYPTO_REPLACE, FPE_ENCRYPT_REPLACE,
                HASH_SHA256_REPLACE, HMAC_SHA256_REPLACE, MASK, TRUNCATE, ABBREVIATE);
    }

    @Override
    public FilterType getFilterType() {
        return filterType;
    }

    /**
     * The filter type of a value the model gave a label. The {@code ph-eye-pii-en-*} models label person names
     * {@code name}, and older models (and explicit policies) use {@code Person}; both are {@link FilterType#PERSON}.
     */
    public static FilterType filterTypeOf(final String label) {
        return "person".equalsIgnoreCase(label) || "name".equalsIgnoreCase(label) ? FilterType.PERSON : FilterType.OTHER;
    }

    @Override
    public boolean evaluateCondition(Policy policy, String context, String token, String[] window, String condition, double confidence) {

        final List<ParsedCondition> parsedConditions = ParserListener.getTerminals(condition);

        boolean conditionsSatisfied = false;

        for(ParsedCondition parsedCondition : parsedConditions) {

            if(Strings.CI.equals(TOKEN, parsedCondition.getField())) {

                conditionsSatisfied = evaluateTokenCondition(parsedCondition, token, window);

            } else if(Strings.CI.equals(CONFIDENCE, parsedCondition.getField())) {

                final double threshold = Double.parseDouble(parsedCondition.getValue());

                conditionsSatisfied = switch (parsedCondition.getOperator()) {
                    case GREATER_THAN -> (confidence > threshold);
                    case LESS_THAN -> (confidence < threshold);
                    case GREATER_THAN_EQUALS -> (confidence >= threshold);
                    case LESS_THAN_EQUALS -> (confidence <= threshold);
                    case EQUALS -> (confidence == threshold);
                    case NOT_EQUALS -> (confidence != threshold);
                    default -> conditionsSatisfied;
                };

            } else if(Strings.CI.equals(CONTEXT, parsedCondition.getField())) {

                final String conditionContext = parsedCondition.getValue();

                conditionsSatisfied = switch (parsedCondition.getOperator()) {
                    case EQUALS -> (Strings.CI.equals("\"" + context + "\"", conditionContext));
                    case NOT_EQUALS -> !(Strings.CI.equals("\"" + context + "\"", conditionContext));
                    default -> conditionsSatisfied;
                };

            }

            // Short-circuit if we have a failure.
            if(!conditionsSatisfied) break;

        }

        return conditionsSatisfied;

    }

    @Override
    public Replacement getReplacement(ContextService contextService, String label, String context, String token, String[] window, Crypto crypto, FPE fpe, AnonymizationService anonymizationService, FilterPattern filterPattern) throws Exception {

        String replacement = null;
        String salt = "";
        String effectiveStrategy = strategy;

        if(Strings.CI.equals(strategy, REDACT)) {

            // Use the label for the type because a PhEye filter can have any filter type.
            // replace() rather than replaceAll(): a '$' or '\' in the token is literal text, not a regex replacement.
            final String type = label.toLowerCase(Locale.ROOT);
            replacement = getValueOrDefault(redactionFormat, DEFAULT_REDACTION)
                    .replace("%t", type)
                    .replace("%l", type)
                    .replace("%v", token);

        } else if(Strings.CI.equals(strategy, MASK)) {

            int characters = token.length();

            if(!Strings.CI.equals(maskLength, AbstractFilterStrategy.SAME)) {
                characters = Integer.parseInt(maskLength);
            }

            if(characters < 1) {
                characters = 5;
            }

            replacement = maskCharacter.repeat(characters);

        } else if(Strings.CI.equals(strategy, TRUNCATE)) {

            replacement = truncate(token);

        } else if(Strings.CI.equals(strategy, RANDOM_REPLACE)) {

            AnonymizationService as = anonymizationService;
            if (this.anonymizationService != null) {
                as = this.anonymizationService;
            }

            replacement = getAnonymizedToken(contextService, replacementScope, token, as, filterType.getType());

        } else if(Strings.CI.equals(strategy, STATIC_REPLACE)) {

            replacement = staticReplacement;

        } else if(Strings.CI.equals(strategy, CRYPTO_REPLACE)) {

            replacement = "{{" + Encryption.encrypt(token, crypto) + "}}";

        } else if(Strings.CI.equals(strategy, FPE_ENCRYPT_REPLACE)) {

            try {
                replacement = Encryption.formatPreservingEncrypt(fpe, token);
            } catch (final FormatPreservingEncryptionException e) {
                // This token cannot be format-preserving encrypted (for example, its content is
                // outside the range FF3 can encrypt). Fall back to redaction so the token is
                // still redacted - one such token must not abort redaction of the whole document,
                // and the original value must never be emitted. The token is not logged.
                LOGGER.warn("Could not format-preserving encrypt a {} value; falling back to redaction. Reason: {}",
                        label, e.getMessage());
                replacement = getRedactedToken(token, label, filterType);
                effectiveStrategy = REDACT;
            }

        } else if(Strings.CI.equals(strategy, HASH_SHA256_REPLACE)) {

            if (isSalt()) {
                salt = RandomStringUtils.secure().nextAlphanumeric(16);
            }

            replacement = DigestUtils.sha256Hex(token + salt);

        } else if(Strings.CI.equals(strategy, HMAC_SHA256_REPLACE)) {

            // As in REDACT, the label is the type, since a PhEye filter can have any filter type.
            final String type = StringUtils.lowerCase(label, Locale.ROOT);
            replacement = getHmacReplacement(token, filterTypeOf(label), type, type);

        } else if(Strings.CI.equals(strategy, ABBREVIATE)) {

            // Reduce the detected value to the uppercase initials of its words, regardless of entity
            // label, matching the other strategies and the sibling ports.
            replacement = abbreviate(token);

        } else {

            // Default to redaction.
            replacement = getRedactedToken(token, label, filterType);
            effectiveStrategy = REDACT;

        }

        return new Replacement(replacement, salt).withStrategy(effectiveStrategy);

    }

}
