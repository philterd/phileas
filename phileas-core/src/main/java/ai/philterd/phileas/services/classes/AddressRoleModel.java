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
import ai.philterd.phileas.policy.Classifier;
import ai.philterd.phileas.policy.filters.StreetAddressClassification;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import org.apache.commons.lang3.StringUtils;
import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.HttpClientResponseHandler;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Asks a decision model whose address a street address is, for a street address filter's {@code classifications}.
 * The model gets the text around the address, with the address in double brackets, and chooses one of the answers.
 * An answer below its class's threshold, a timeout, or an error gives {@code role-unknown}, never a confident class.
 */
public final class AddressRoleModel {

    private static final Logger LOGGER = LogManager.getLogger(AddressRoleModel.class);

    // The name of the one question in each request. The server echoes it as the answer's key.
    private static final String QUESTION = "role";

    // Used when the application gives no HTTP client. Shared, since a client holds a connection pool.
    private static final class DefaultClient {
        private static final HttpClient INSTANCE = HttpClients.createDefault();
    }

    // Writes nulls, since each answer is sent as a criterion with no description.
    private final Gson gson = new GsonBuilder().serializeNulls().create();
    private final String name;
    private final Classifier classifier;
    private final StreetAddressClassification classification;
    private final String bearerToken;
    private final HttpClient httpClient;

    /**
     * @param name The policy's name for the classifier.
     * @param classifier The classifier, already validated.
     * @param classification The street address filter's classification, already validated.
     * @param bearerToken The bearer token, already resolved, or null to send none.
     * @param httpClient The HTTP client, or null for a shared default.
     */
    public AddressRoleModel(final String name, final Classifier classifier,
                            final StreetAddressClassification classification, final String bearerToken,
                            final HttpClient httpClient) {
        this.name = name;
        this.classifier = classifier;
        this.classification = classification;
        this.bearerToken = bearerToken;
        this.httpClient = httpClient == null ? DefaultClient.INSTANCE : httpClient;
    }

    /**
     * Whether every address is sent to the model, rather than only those the cue words leave as {@code role-unknown}.
     * @return {@code true} in {@code model} mode.
     */
    public boolean asksEveryAddress() {
        return StreetAddressClassification.MODE_MODEL.equals(classification.getMode());
    }

    /**
     * Asks the model for the class of a street address. Does not throw: any failure gives {@code role-unknown}.
     * @param input The text the address is in.
     * @param start Where the address starts.
     * @param end Where the address ends.
     * @return The decision.
     */
    public ClassDecision decide(final String input, final int start, final int end) {

        final JsonObject answer;
        try {
            answer = ask(state(input, start, end));
        } catch (final Exception ex) {
            // The text is not logged: it holds the address.
            LOGGER.warn("Classifier '{}' gave no answer, so the address is {}: {}", name,
                    AbstractFilterStrategy.ROLE_UNKNOWN, ex.getClass().getSimpleName() + ": " + ex.getMessage());
            return new ClassDecision(AbstractFilterStrategy.ROLE_UNKNOWN, null, name, null);
        }

        final String className = answer.get("class").getAsString();
        final double confidence = answer.get("confidence").getAsDouble();
        final String model = answer.get("model").getAsString();

        final Double threshold = classification.getThresholds() == null ? null
                : classification.getThresholds().get(className);
        if (threshold != null && confidence < threshold) {
            return new ClassDecision(AbstractFilterStrategy.ROLE_UNKNOWN, confidence, name, model);
        }

        return new ClassDecision(className, confidence, name, model);

    }

    // The text around the address, windowCharacters on each side, with the address in double brackets.
    private String state(final String input, final int start, final int end) {
        final int window = classifier.getWindowCharacters() == null
                ? Classifier.DEFAULT_WINDOW_CHARACTERS : classifier.getWindowCharacters();
        int from = Math.max(0, start - window);
        int to = Math.min(input.length(), end + window);
        // Do not split a character made of two chars.
        if (from > 0 && Character.isLowSurrogate(input.charAt(from))) {
            from++;
        }
        if (to < input.length() && Character.isLowSurrogate(input.charAt(to))) {
            to--;
        }
        return input.substring(from, start) + "[[" + input.substring(start, end) + "]]" + input.substring(end, to);
    }

    // Sends one request. Returns the class, confidence, and model, or throws if the response is not a valid answer.
    private JsonObject ask(final String state) throws IOException {

        final JsonObject criteria = new JsonObject();
        for (final String text : classification.getAnswers().values()) {
            criteria.add(text, JsonNull.INSTANCE);
        }

        final JsonObject question = new JsonObject();
        question.addProperty("type", "choice");
        question.addProperty("instructions", classification.getQuestion());
        question.add("criteria", criteria);

        final JsonObject questions = new JsonObject();
        questions.add(QUESTION, question);

        final JsonObject request = new JsonObject();
        request.addProperty("state", state);
        request.add("questions", questions);
        request.addProperty("model", classifier.getModel());

        final int timeoutMs = classifier.getTimeoutMs();
        @SuppressWarnings("deprecation")
        final RequestConfig requestConfig = RequestConfig.custom()
                .setConnectionRequestTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .setConnectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .setResponseTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .build();

        final HttpPost post = new HttpPost(StringUtils.removeEnd(classifier.getEndpoint(), "/") + "/v1/systemone");
        post.setConfig(requestConfig);
        post.setEntity(new StringEntity(gson.toJson(request), ContentType.APPLICATION_JSON));
        post.setHeader("Accept", "application/json");
        if (bearerToken != null) {
            post.setHeader("Authorization", "Bearer " + bearerToken);
        }

        final HttpClientResponseHandler<String> handler = response -> {
            final String body = response.getEntity() == null ? null : EntityUtils.toString(response.getEntity());
            if (response.getCode() != 200) {
                throw new IOException("the server returned status " + response.getCode());
            }
            return body;
        };

        final String body = httpClient.execute(post, handler);
        return answerOf(body);

    }

    // The answer in a response: its class, confidence, and the model that gave it.
    private JsonObject answerOf(final String body) throws IOException {

        final JsonObject response;
        final JsonObject answer;
        try {
            response = gson.fromJson(body, JsonObject.class);
            answer = response.getAsJsonObject("answers").getAsJsonObject(QUESTION);
        } catch (final RuntimeException ex) {
            throw new IOException("the response has no answer");
        }
        if (answer == null) {
            throw new IOException("the response has no answer");
        }

        final JsonElement choice = answer.get("choice");
        final JsonElement confidence = answer.get("confidence");
        if (choice == null || !choice.isJsonPrimitive() || !choice.getAsJsonPrimitive().isString()
                || confidence == null || !confidence.isJsonPrimitive() || !confidence.getAsJsonPrimitive().isNumber()) {
            throw new IOException("the answer has no choice or confidence");
        }

        final double value = confidence.getAsDouble();
        if (!(value >= 0 && value <= 1)) {
            throw new IOException("the answer's confidence is not from 0 to 1");
        }

        String className = null;
        for (final Map.Entry<String, String> entry : classification.getAnswers().entrySet()) {
            if (entry.getValue().equals(choice.getAsString())) {
                className = entry.getKey();
            }
        }
        if (className == null) {
            throw new IOException("the answer is not one of the policy's answers");
        }

        final JsonElement model = response.get("model");
        final JsonObject result = new JsonObject();
        result.addProperty("class", className);
        result.addProperty("confidence", value);
        result.addProperty("model", model != null && model.isJsonPrimitive() ? model.getAsString() : classifier.getModel());
        return result;

    }

}
