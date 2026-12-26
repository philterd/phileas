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
package ai.philterd.phileas.services.strategies.rules;

import ai.philterd.phileas.model.conditions.ParsedCondition;
import ai.philterd.phileas.model.conditions.ParserListener;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Replacement;
import ai.philterd.phileas.model.metadata.zipcode.ZipCodeMetadataRequest;
import ai.philterd.phileas.model.metadata.zipcode.ZipCodeMetadataResult;
import ai.philterd.phileas.model.metadata.zipcode.ZipCodeMetadataService;
import ai.philterd.phileas.policy.Crypto;
import ai.philterd.phileas.policy.FPE;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.anonymization.AnonymizationService;
import ai.philterd.phileas.services.context.ContextService;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import ai.philterd.phileas.utils.Encryption;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.RandomStringUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.util.List;
import java.util.Set;

public class ZipCodeFilterStrategy extends AbstractFilterStrategy {

    private static final Logger LOGGER = LogManager.getLogger(ZipCodeFilterStrategy.class);

    public static final String TRUNCATE = "truncate";
    public static final String POPULATION = "population";

    private static final int SAFE_HARBOR_POPULATION_THRESHOLD = 20_000;

    private final FilterType filterType = FilterType.ZIP_CODE;

    private final transient ZipCodeMetadataService zipCodeMetadataService;

    public ZipCodeFilterStrategy() throws IOException {
        this.zipCodeMetadataService = new ZipCodeMetadataService();
    }

    /**
     * The zip code filter adds ZERO_LEADING and SAFE_HARBOR and implements neither ABBREVIATE,
     * FPE_ENCRYPT_REPLACE, LAST_4 nor MAP_REPLACE.
     */
    @Override
    public Set<String> getAcceptedStrategies() {
        return Set.of(REDACT, RANDOM_REPLACE, STATIC_REPLACE, CRYPTO_REPLACE, HASH_SHA256_REPLACE,
                HMAC_SHA256_REPLACE, MASK, TRUNCATE, ZERO_LEADING, SAFE_HARBOR);
    }

    @Override
    public FilterType getFilterType() {
        return filterType;
    }

    @Override
    public boolean evaluateCondition(Policy policy, String context, String token, String[] window, String condition, double confidence) {
        return evaluateCondition(policy, context, token, window, condition, confidence, null);
    }

    @Override
    public boolean evaluateCondition(Policy policy, String context, String token, String[] window, String condition, double confidence, Set<String> classes) {

        boolean conditionsSatisfied = false;

        final List<ParsedCondition> parsedConditions = ParserListener.getTerminals(condition);

        for(ParsedCondition parsedCondition : parsedConditions) {

            if(Strings.CI.equals(POPULATION, parsedCondition.getField())) {

                final int value = Integer.parseInt(parsedCondition.getValue());

                final ZipCodeMetadataResult response = zipCodeMetadataService.getMetadata(new ZipCodeMetadataRequest(token));

                if(response.isExists()) {

                    final long populationForZipCode = response.getPopulation();

                    if (Strings.CI.equals(POPULATION, parsedCondition.getField())) {

                        conditionsSatisfied = switch (parsedCondition.getOperator()) {
                            case GREATER_THAN -> (populationForZipCode > value);
                            case LESS_THAN -> (populationForZipCode < value);
                            case GREATER_THAN_EQUALS -> (populationForZipCode >= value);
                            case LESS_THAN_EQUALS -> (populationForZipCode <= value);
                            case EQUALS -> (populationForZipCode == value);
                            case NOT_EQUALS -> (populationForZipCode != value);
                            default -> conditionsSatisfied;
                        };

                    }

                } else {

                    // The zip code did not exist.
                    conditionsSatisfied = false;

                }

            } else if(Strings.CI.equals(TOKEN, parsedCondition.getField())) {

                conditionsSatisfied = evaluateTokenCondition(parsedCondition, token, window, classes);

            } else if(Strings.CI.equals(CONTEXT, parsedCondition.getField())) {

                final String conditionContext = parsedCondition.getValue();

                conditionsSatisfied = switch (parsedCondition.getOperator()) {
                    case EQUALS -> (Strings.CI.equals("\"" + context + "\"", conditionContext));
                    case NOT_EQUALS -> !(Strings.CI.equals("\"" + context + "\"", conditionContext));
                    default -> conditionsSatisfied;
                };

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

            }

            // Short-circuit if we have a failure.
            if(!conditionsSatisfied) break;

        }

        return conditionsSatisfied;

    }

    @Override
    public Replacement getReplacement(ContextService contextService, String label, String context, String token, String[] window, Crypto crypto, FPE fpe, AnonymizationService anonymizationService, FilterPattern filterPattern) throws Exception {

        String replacement;
        String salt = "";
        String effectiveStrategy = strategy;

        if(Strings.CI.equals(strategy, REDACT)) {

            replacement = getRedactedToken(token, label, filterType);

        } else if(Strings.CI.equals(strategy, MASK)) {

            int characters = token.length();

            if(!Strings.CI.equals(maskLength, AbstractFilterStrategy.SAME)) {
                characters = Integer.parseInt(maskLength);
            }

            if (characters < 1) {
                characters = 5;
            }

            replacement = maskCharacter.repeat(characters);

        } else if(Strings.CI.equals(strategy, RANDOM_REPLACE)) {

            replacement = getAnonymizedToken(contextService, replacementScope, token, anonymizationService, filterType.getType());

        } else if(Strings.CI.equals(strategy, STATIC_REPLACE)) {

            replacement = staticReplacement;

        } else if(Strings.CI.equals(strategy, TRUNCATE)) {

            replacement = truncate(token);

        } else if(Strings.CI.equals(strategy, ZERO_LEADING)) {

            replacement = "000" + token.subSequence(3, 5);

        } else if(Strings.CI.equals(strategy, SAFE_HARBOR)) {

            replacement = getSafeHarborReplacement(token);

        } else if(Strings.CI.equals(strategy, CRYPTO_REPLACE)) {

            replacement = "{{" + Encryption.encrypt(token, crypto) + "}}";

        } else if(Strings.CI.equals(strategy, HASH_SHA256_REPLACE)) {

            if(isSalt()) {
                salt = RandomStringUtils.secure().nextAlphanumeric(16);
            }

            replacement = DigestUtils.sha256Hex(token + salt);

        } else if(Strings.CI.equals(strategy, HMAC_SHA256_REPLACE)) {

            replacement = getHmacReplacement(token, label, filterType);

        } else {

            // Default to redaction.
            replacement = getRedactedToken(token, label, filterType);
            effectiveStrategy = REDACT;

        }

        return new Replacement(replacement, salt).withStrategy(effectiveStrategy);

    }

    @Override
    protected String truncate(final String token) {
        // A policy sets truncateLeaveCharacters without going through its setter, so keep it
        // within 1 to 4 here. At least one of the five digits is always replaced.
        final int leaveCharacters = Math.min(Math.max(getValueOrDefault(truncateLeaveCharacters, DEFAULT_TRUNCATE_LEAVE_CHARACTERS), 1), 4);
        if (Strings.CI.equals(truncateDirection, LEADING)) {
            return token.substring(0, leaveCharacters) + StringUtils.repeat(truncateCharacter, Math.min(token.length() - leaveCharacters, 5 - leaveCharacters));
        }
        return StringUtils.repeat(truncateCharacter, Math.min(token.length() - leaveCharacters, 5 - leaveCharacters)) + token.substring(Math.min(token.length() - leaveCharacters, 5 - leaveCharacters), 5);
    }

    private String getSafeHarborReplacement(final String token) {
        if (token == null || token.length() < 3) {
            return "000";
        }
        final String prefix = token.substring(0, 3);
        return zipCodeMetadataService.getPopulationForPrefix(prefix) > SAFE_HARBOR_POPULATION_THRESHOLD
                ? prefix
                : "000";
    }

    public void setTruncateDigits(Integer truncateDigits) {
        setTruncateLeaveCharacters(truncateDigits);
    }

    public void setTruncateLeaveCharacters(Integer truncateLeaveCharacters) {

        // Make sure it is a valid value.
        if(truncateLeaveCharacters >= 1 && truncateLeaveCharacters <= 4) {
            this.truncateLeaveCharacters = truncateLeaveCharacters;
        } else {
            throw new IllegalArgumentException("Truncate length must be between 1 and 4, inclusive.");
        }

    }

}