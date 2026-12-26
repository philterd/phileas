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
package ai.philterd.phileas.services;

import ai.philterd.phileas.policy.Classifier;
import ai.philterd.phileas.policy.InvalidPolicyClassifierException;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.policy.PolicyEnvironment;
import ai.philterd.phileas.policy.filters.StreetAddress;
import ai.philterd.phileas.policy.filters.StreetAddressClassification;
import ai.philterd.phileas.services.classes.AddressRoleModel;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import org.apache.commons.lang3.StringUtils;
import org.apache.hc.client5.http.classic.HttpClient;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Checks a policy's {@code classifiers} and the street address filter's {@code classifications} when the policy is
 * loaded, as the policy schema does, and builds the decision model they describe.
 */
final class ClassifierValidator {

    private static final Pattern BEARER_TOKEN = Pattern.compile("env:[A-Za-z_][A-Za-z0-9_]*");

    private static final Set<String> ADDRESS_CLASSES = Set.of(AbstractFilterStrategy.RESIDENTIAL,
            AbstractFilterStrategy.ORGANIZATIONAL, AbstractFilterStrategy.ROLE_UNKNOWN);

    private static final Set<String> MODES = Set.of(StreetAddressClassification.MODE_CUES_THEN_MODEL,
            StreetAddressClassification.MODE_MODEL);

    private ClassifierValidator() {
    }

    /**
     * Validates the policy's classifiers and classifications, and resolves each classifier's bearer token.
     * @param policy The policy.
     * @param httpClient The HTTP client for the decision model, or null for a default.
     * @return The street address filter's decision model, or {@code null} when it has no {@code classifications}.
     * @throws InvalidPolicyClassifierException if a classifier or classification is invalid.
     * @throws ai.philterd.phileas.policy.InvalidPolicyEnvironmentException if a bearer token names a variable the
     * deployment does not allow.
     */
    static AddressRoleModel streetAddressModel(final Policy policy, final HttpClient httpClient) {

        final Map<String, String> tokens = new HashMap<>();
        if (policy.getClassifiers() != null) {
            for (final Map.Entry<String, Classifier> entry : policy.getClassifiers().entrySet()) {
                tokens.put(entry.getKey(), validate(entry.getKey(), entry.getValue()));
            }
        }

        final StreetAddress streetAddress = policy.getIdentifiers() == null ? null
                : policy.getIdentifiers().getStreetAddress();
        if (streetAddress == null || streetAddress.getClassifications() == null) {
            return null;
        }

        final List<StreetAddressClassification> classifications = streetAddress.getClassifications();
        if (classifications.size() != 1 || classifications.get(0) == null) {
            throw new InvalidPolicyClassifierException("The classifications of streetAddress must be a list of one "
                    + "entry.");
        }

        final StreetAddressClassification classification = classifications.get(0);
        validate(policy, classification);

        final String name = classification.getClassifier();
        return new AddressRoleModel(name, policy.getClassifiers().get(name), classification, tokens.get(name),
                httpClient);

    }

    // Validates a classifier and returns its bearer token, or null when it has none.
    private static String validate(final String name, final Classifier classifier) {

        final String where = "Classifier '" + name + "' ";

        if (classifier == null) {
            throw new InvalidPolicyClassifierException(where + "has no settings.");
        }
        if (!Classifier.TYPE_DECISION_MODEL.equals(classifier.getType())) {
            throw new InvalidPolicyClassifierException(where + "has type '" + classifier.getType()
                    + "'; the only type is " + Classifier.TYPE_DECISION_MODEL + ".");
        }
        if (StringUtils.isBlank(classifier.getEndpoint())) {
            throw new InvalidPolicyClassifierException(where + "needs an endpoint.");
        }
        if (StringUtils.isBlank(classifier.getModel())) {
            throw new InvalidPolicyClassifierException(where + "needs a model.");
        }
        if (classifier.getTimeoutMs() == null || classifier.getTimeoutMs() < 1) {
            throw new InvalidPolicyClassifierException(where + "needs a timeoutMs of at least 1.");
        }
        if (classifier.getWindowCharacters() != null && classifier.getWindowCharacters() < 1) {
            throw new InvalidPolicyClassifierException(where + "needs a windowCharacters of at least 1.");
        }

        final String bearerToken = classifier.getBearerToken();
        if (bearerToken == null) {
            return null;
        }
        if (!BEARER_TOKEN.matcher(bearerToken).matches()) {
            // The value is not repeated: it may be a token written in by mistake.
            throw new InvalidPolicyClassifierException(where + "has a bearerToken that is not env: and the name of "
                    + "an environment variable. A token cannot be written in a policy.");
        }

        final String token = PolicyEnvironment.resolveListed("bearer token of classifier '" + name + "'", bearerToken);
        if (StringUtils.isEmpty(token)) {
            throw new InvalidPolicyClassifierException(where + "names the environment variable "
                    + bearerToken.substring(4) + " for its bearer token, which is not set.");
        }
        return token;

    }

    private static void validate(final Policy policy, final StreetAddressClassification classification) {

        final String classifier = classification.getClassifier();
        if (StringUtils.isBlank(classifier)) {
            throw invalid("needs a classifier");
        }
        if (policy.getClassifiers() == null || !policy.getClassifiers().containsKey(classifier)) {
            throw invalid("names the classifier '" + classifier + "', which the policy does not declare");
        }
        if (classification.getMode() != null && !MODES.contains(classification.getMode())) {
            throw invalid("has the mode '" + classification.getMode() + "'; the modes are "
                    + StreetAddressClassification.MODE_CUES_THEN_MODEL + " and " + StreetAddressClassification.MODE_MODEL);
        }
        if (StringUtils.isBlank(classification.getQuestion())) {
            throw invalid("needs a question");
        }

        final Map<String, String> answers = classification.getAnswers();
        if (answers == null) {
            throw invalid("needs answers");
        }
        final Set<String> texts = new HashSet<>();
        for (final Map.Entry<String, String> answer : answers.entrySet()) {
            if (!ADDRESS_CLASSES.contains(answer.getKey())) {
                throw invalid("has an answer for '" + answer.getKey() + "'; the classes are residential, "
                        + "organizational, and role-unknown");
            }
            if (StringUtils.isBlank(answer.getValue())) {
                throw invalid("has an empty answer for '" + answer.getKey() + "'");
            }
            if (!texts.add(answer.getValue())) {
                throw invalid("gives two classes the same answer, so the model's choice would not say which");
            }
        }
        if (!answers.containsKey(AbstractFilterStrategy.ROLE_UNKNOWN)) {
            throw invalid("needs an answer for 'role-unknown'");
        }
        if (answers.size() < 2) {
            throw invalid("needs an answer for a class other than 'role-unknown'");
        }

        if (classification.getThresholds() != null) {
            for (final Map.Entry<String, Double> threshold : classification.getThresholds().entrySet()) {
                if (AbstractFilterStrategy.ROLE_UNKNOWN.equals(threshold.getKey())) {
                    throw invalid("has a threshold for 'role-unknown', which takes none");
                }
                if (!answers.containsKey(threshold.getKey())) {
                    throw invalid("has a threshold for '" + threshold.getKey() + "', which has no answer");
                }
                final Double value = threshold.getValue();
                if (value == null || !(value >= 0 && value <= 1)) {
                    throw invalid("has a threshold for '" + threshold.getKey() + "' that is not from 0 to 1");
                }
            }
        }

    }

    private static InvalidPolicyClassifierException invalid(final String problem) {
        return new InvalidPolicyClassifierException("The streetAddress classification " + problem + ".");
    }

}
