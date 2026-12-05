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
package ai.philterd.phileas.filters;

import ai.philterd.phileas.policy.Crypto;
import ai.philterd.phileas.policy.FPE;
import ai.philterd.phileas.policy.Hmac;
import ai.philterd.phileas.policy.IgnoredPattern;
import ai.philterd.phileas.services.PolicyFiles;
import ai.philterd.phileas.services.generators.ReplacementGenerator;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import ai.philterd.phileas.utils.CollectionUtils;
import org.apache.commons.codec.DecoderException;
import org.apache.commons.codec.binary.Hex;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.security.SecureRandom;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static ai.philterd.phileas.services.strategies.AbstractFilterStrategy.CRYPTO_REPLACE;
import static ai.philterd.phileas.services.strategies.AbstractFilterStrategy.FPE_ENCRYPT_REPLACE;
import static ai.philterd.phileas.services.strategies.AbstractFilterStrategy.HMAC_SHA256_REPLACE;
import static ai.philterd.phileas.services.strategies.AbstractFilterStrategy.MAP_REPLACE;

public class FilterConfiguration {

    private final List<? extends AbstractFilterStrategy> strategies;
    private final SecureRandom random;
    private final Set<String> ignored;
    private final Set<String> ignoredFiles;
    private final List<IgnoredPattern> ignoredPatterns;
    private final Crypto crypto;
    private final FPE fpe;
    private final Hmac hmac;
    private final boolean hmacCaseInsensitive;
    private final int windowSize;
    private final int priority;
    private final long regexTimeoutMs;
    private final PolicyFiles policyFiles;
    private final Map<String, ReplacementGenerator> generators;
    private final String id;

    private FilterConfiguration(
            final List<? extends AbstractFilterStrategy> strategies,
            final SecureRandom random,
            final Set<String> ignored,
            final Set<String> ignoredFiles,
            final List<IgnoredPattern> ignoredPatterns,
            final Crypto crypto,
            final FPE fpe,
            final Hmac hmac,
            final boolean hmacCaseInsensitive,
            final int windowSize,
            final int priority,
            final long regexTimeoutMs,
            final Map<String, ReplacementGenerator> generators,
            final String id,
            final PolicyFiles policyFiles
    ) {

        this.strategies = strategies;
        this.random = random;
        this.ignored = ignored;
        this.ignoredFiles = ignoredFiles;
        this.ignoredPatterns = ignoredPatterns;
        this.crypto = crypto;
        this.fpe = fpe;
        this.hmac = hmac;
        this.hmacCaseInsensitive = hmacCaseInsensitive;
        this.windowSize = windowSize;
        this.priority = priority;
        this.regexTimeoutMs = regexTimeoutMs;
        this.policyFiles = policyFiles;
        this.generators = generators != null ? generators : Collections.emptyMap();
        this.id = id;

    }

    // HMAC_SHA256_REPLACE, as the strategy or as MAP_REPLACE's fallback, needs a key; the key's value is never
    // included in a message.
    public static void validateHmac(final AbstractFilterStrategy strategy, final Hmac hmac) {

        final boolean usesHmac = Strings.CI.equals(HMAC_SHA256_REPLACE, strategy.getStrategy())
                || (Strings.CI.equals(MAP_REPLACE, strategy.getStrategy())
                    && Strings.CI.equals(HMAC_SHA256_REPLACE, strategy.getFallbackStrategy()));

        if (usesHmac) {
            if (hmac == null || StringUtils.isEmpty(hmac.getKeyAsWritten())) {
                throw new IllegalArgumentException("Invalid configuration for filter: HMAC_SHA256_REPLACE needs "
                        + "the policy's hmac key.");
            }
            if (StringUtils.isEmpty(hmac.getKey())) {
                throw new IllegalArgumentException("Invalid configuration for filter: The hmac key names the "
                        + "environment variable " + hmac.getKeyAsWritten().substring(4)
                        + ", which is not set or is empty.");
            }
        }

        final int hmacLength = strategy.getHmacLength();
        if (hmacLength < AbstractFilterStrategy.MIN_HMAC_LENGTH
                || hmacLength > AbstractFilterStrategy.DEFAULT_HMAC_LENGTH) {
            throw new IllegalArgumentException("Invalid configuration for filter: hmacLength is " + hmacLength
                    + "; it must be from " + AbstractFilterStrategy.MIN_HMAC_LENGTH + " to "
                    + AbstractFilterStrategy.DEFAULT_HMAC_LENGTH + ".");
        }

        // %v would write the original value.
        final String hmacFormat = strategy.getHmacFormat();
        if (!hmacFormat.contains("%h") || hmacFormat.contains("%v")) {
            throw new IllegalArgumentException("Invalid configuration for filter: hmacFormat is " + hmacFormat
                    + "; it must contain %h and must not contain %v.");
        }

    }

    public static class FilterConfigurationBuilder {

        private List<? extends AbstractFilterStrategy> strategies;
        // Defaults to a per-instance SecureRandom so a configuration built without withRandom(...) still
        // has a usable RNG; FilterPolicyLoader overrides this with the filter service's instance.
        private SecureRandom random = new SecureRandom();
        private Set<String> ignored;
        private Set<String> ignoredFiles;
        private List<IgnoredPattern> ignoredPatterns;
        private Crypto crypto;
        private FPE fpe;
        private Hmac hmac;
        private boolean hmacCaseInsensitive;
        private int windowSize;
        private int priority;
        // Defaults so existing builders are protected without changes; a value <= 0 disables the guard.
        private long regexTimeoutMs = 1000;
        private PolicyFiles policyFiles = PolicyFiles.unrestricted();
        private Map<String, ReplacementGenerator> generators = Collections.emptyMap();
        private String id;

        public FilterConfiguration build() {

            // Validate the configuration. This throws an exception if it is invalid.
            validate();

            return new FilterConfiguration(
                    strategies,
                    random,
                    ignored,
                    ignoredFiles,
                    ignoredPatterns,
                    crypto,
                    fpe,
                    hmac,
                    hmacCaseInsensitive,
                    windowSize,
                    priority,
                    regexTimeoutMs,
                    generators,
                    id,
                    policyFiles
            );

        }

        /**
         * Validate the configuration of the filter.
         * Throw an exception if the configuration is invalid.
         */
        private void validate() {

            if(CollectionUtils.isNotEmpty(strategies)) {

                for (final AbstractFilterStrategy strategy : strategies) {

                    validateHmac(strategy);

                    if (Strings.CI.equals(FPE_ENCRYPT_REPLACE, strategy.getStrategy())) {

                        if (this.fpe != null) {

                            if (StringUtils.isEmpty(this.fpe.getKey())) {
                                throw new RuntimeException("Invalid configuration for filter: Missing FPE encryption key.");
                            }

                            if (StringUtils.isEmpty(this.fpe.getTweak())) {
                                throw new RuntimeException("Invalid configuration for filter: Missing FPE encryption tweak value.");
                            }

                        } else {
                            throw new RuntimeException("Invalid configuration for filter: Missing FPE encryption property.");
                        }

                    } else if (Strings.CI.equals(CRYPTO_REPLACE, strategy.getStrategy())) {

                        if (this.crypto != null) {

                            final String cryptoKey = this.crypto.getKey();

                            if (StringUtils.isEmpty(cryptoKey)) {
                                throw new RuntimeException("Invalid configuration for filter: Missing crypto encryption key.");
                            }

                            // Validate the key is decodable hex of a legal AES length so a bad key fails
                            // fast at configuration time rather than per-document at encryption time. The
                            // key value itself is never included in the message.
                            final byte[] cryptoKeyBytes;
                            try {
                                cryptoKeyBytes = Hex.decodeHex(cryptoKey);
                            } catch (final DecoderException ex) {
                                throw new RuntimeException("Invalid configuration for filter: The crypto encryption key is not valid hexadecimal.");
                            }
                            if (cryptoKeyBytes.length != 16 && cryptoKeyBytes.length != 24 && cryptoKeyBytes.length != 32) {
                                throw new RuntimeException("Invalid configuration for filter: The crypto encryption key must be a 128-, 192-, "
                                        + "or 256-bit AES key (16, 24, or 32 bytes); got " + cryptoKeyBytes.length + " bytes.");
                            }

                            // No IV is required: AES-GCM generates a fresh random nonce per value,
                            // so the policy's iv (if any) is not used.

                        } else {
                            throw new RuntimeException("Invalid configuration for filter: Missing crypto encryption property.");
                        }

                    }

                }

            }

        }

        private void validateHmac(final AbstractFilterStrategy strategy) {
            FilterConfiguration.validateHmac(strategy, this.hmac);
        }

        public FilterConfigurationBuilder withStrategies(List<? extends AbstractFilterStrategy> strategies) {
            this.strategies = strategies;
            return this;
        }

        public FilterConfigurationBuilder withRandom(SecureRandom random) {
            this.random = random;
            return this;
        }

        public FilterConfigurationBuilder withIgnored(Set<String> ignored) {
            this.ignored = ignored;
            return this;
        }

        public FilterConfigurationBuilder withIgnoredFiles(Set<String> ignoredFiles) {
            this.ignoredFiles = ignoredFiles;
            return this;
        }

        public FilterConfigurationBuilder withIgnoredPatterns(List<IgnoredPattern> ignoredPatterns) {
            this.ignoredPatterns = ignoredPatterns;
            return this;
        }

        public FilterConfigurationBuilder withCrypto(Crypto crypto) {
            this.crypto = crypto;
            return this;
        }

        public FilterConfigurationBuilder withFPE(FPE fpe) {
            this.fpe = fpe;
            return this;
        }

        public FilterConfigurationBuilder withHmac(Hmac hmac) {
            this.hmac = hmac;
            return this;
        }

        /** Whether a custom identifier's values are lowercased before {@code HMAC_SHA256_REPLACE} hashes them. */
        public FilterConfigurationBuilder withHmacCaseInsensitive(boolean hmacCaseInsensitive) {
            this.hmacCaseInsensitive = hmacCaseInsensitive;
            return this;
        }

        public FilterConfigurationBuilder withWindowSize(int windowSize) {
            this.windowSize = windowSize;
            return this;
        }

        public FilterConfigurationBuilder withPriority(int priority) {
            this.priority = priority;
            return this;
        }

        /** How the filter reads the files a policy names. Defaults to {@link PolicyFiles#unrestricted()}. */
        public FilterConfigurationBuilder withPolicyFiles(final PolicyFiles policyFiles) {
            this.policyFiles = policyFiles;
            return this;
        }

        public FilterConfigurationBuilder withRegexTimeoutMs(long regexTimeoutMs) {
            this.regexTimeoutMs = regexTimeoutMs;
            return this;
        }

        public FilterConfigurationBuilder withGenerators(Map<String, ReplacementGenerator> generators) {
            this.generators = generators != null ? generators : Collections.emptyMap();
            return this;
        }

        public FilterConfigurationBuilder withId(String id) {
            this.id = id;
            return this;
        }

    }

    public List<? extends AbstractFilterStrategy> getStrategies() {
        return strategies;
    }

    public SecureRandom getRandom() {
        return random;
    }

    public Set<String> getIgnored() {
        return ignored;
    }

    public Set<String> getIgnoredFiles() {
        return ignoredFiles;
    }

    public List<IgnoredPattern> getIgnoredPatterns() {
        return ignoredPatterns;
    }

    public Crypto getCrypto() {
        return crypto;
    }

    public FPE getFPE() {
        return fpe;
    }

    public Hmac getHmac() {
        return hmac;
    }

    public boolean isHmacCaseInsensitive() {
        return hmacCaseInsensitive;
    }

    public int getWindowSize() {
        return windowSize;
    }

    public int getPriority() {
        return priority;
    }

    public PolicyFiles getPolicyFiles() {
        return policyFiles;
    }

    public long getRegexTimeoutMs() {
        return regexTimeoutMs;
    }

    public Map<String, ReplacementGenerator> getGenerators() {
        return generators;
    }

    public String getId() {
        return id;
    }

}
