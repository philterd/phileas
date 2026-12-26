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

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.ClassDecision;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.model.filtering.TextFilterResult;
import ai.philterd.phileas.policy.InvalidPolicyClassifierException;
import ai.philterd.phileas.policy.InvalidPolicyEnvironmentException;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.policy.PolicyEnvironment;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** A street address filter's {@code classifications}, asking a stub decision model server whose address it is. */
public class AddressRoleModelTest {

    private static final String HOME = "a person's home";
    private static final String OFFICE = "a business or office";
    private static final String UNKNOWN = "cannot tell";

    private HttpServer server;
    private final List<JsonObject> requests = new CopyOnWriteArrayList<>();
    private final List<String> authorizations = new CopyOnWriteArrayList<>();
    private final CountDownLatch release = new CountDownLatch(1);

    // What the stub does with each request: a status and body, or "hang" to never answer.
    private volatile int status = 200;
    private volatile String body;

    @BeforeEach
    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/v1/systemone", exchange -> {
            requests.add(new Gson().fromJson(new String(exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8), JsonObject.class));
            authorizations.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
            if ("hang".equals(body)) {
                try {
                    release.await(30, TimeUnit.SECONDS);
                } catch (final InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }
            final byte[] bytes = String.valueOf(body).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        answer(OFFICE, 0.97);
    }

    @AfterEach
    public void stop() {
        release.countDown();
        server.stop(0);
        PolicyEnvironment.unrestricted();
    }

    private void answer(final String choice, final double confidence) {
        body = "{\"model\":\"stub-decider\",\"answers\":{\"role\":{\"type\":\"choice\",\"choice\":\"" + choice
                + "\",\"probabilities\":{},\"confidence\":" + confidence + "},\"usage\":{}}}";
    }

    private String endpoint() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static String strategies() {
        final StringBuilder json = new StringBuilder("[");
        for (final String name : List.of("residential", "organizational", "role-unknown")) {
            json.append("{\"condition\":\"token is \\\"").append(name).append("\\\"\",\"strategy\":\"STATIC_REPLACE\",")
                    .append("\"staticReplacement\":\"<").append(name).append(">\"},");
        }
        return json.append("{\"strategy\":\"STATIC_REPLACE\",\"staticReplacement\":\"<none>\"}]").toString();
    }

    private String classifier(final String extra) {
        return "\"classifiers\":{\"decider\":{\"type\":\"decision-model\",\"endpoint\":\"" + endpoint()
                + "\",\"model\":\"stub-decider\",\"timeoutMs\":500" + extra + "}}";
    }

    private static String classifications(final String extra) {
        return "\"classifications\":[{\"classifier\":\"decider\",\"question\":\"Whose address is in double brackets?\","
                + "\"answers\":{\"residential\":\"" + HOME + "\",\"organizational\":\"" + OFFICE
                + "\",\"role-unknown\":\"" + UNKNOWN + "\"}" + extra + "}],";
    }

    private String policy(final String classifierExtra, final String classificationsJson) {
        return "{" + classifier(classifierExtra) + ",\"identifiers\":{\"streetAddress\":{" + classificationsJson
                + "\"streetAddressFilterStrategies\":" + strategies() + "},\"zipCode\":{\"zipCodeFilterStrategies\":"
                + strategies() + "}}}";
    }

    private static TextFilterResult filter(final String policyJson, final String text) throws Exception {
        final Policy policy = new Gson().fromJson(policyJson, Policy.class);
        return new PlainTextFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(policy, "context", text);
    }

    private String filtered(final String text) throws Exception {
        return filter(policy("", classifications("")), text).getFilteredText();
    }

    private static Span streetSpan(final TextFilterResult result) {
        return result.getExplanation().identifiedSpans().stream()
                .filter(span -> span.getFilterType() == FilterType.STREET_ADDRESS).findFirst().orElseThrow();
    }

    @Test
    public void anAddressTheCuesLeaveUnknownIsSentToTheModel() throws Exception {
        Assertions.assertEquals("Pat Avery, <organizational>", filtered("Pat Avery, 12 Elm Street"));
        Assertions.assertEquals(1, requests.size());
    }

    @Test
    public void theRequestHasTheWindowTheQuestionAndTheAnswers() throws Exception {
        filtered("Pat Avery, 12 Elm Street, was served.");
        final JsonObject request = requests.get(0);
        Assertions.assertEquals("Pat Avery, [[12 Elm Street]], was served.", request.get("state").getAsString());
        Assertions.assertEquals("stub-decider", request.get("model").getAsString());
        final JsonObject question = request.getAsJsonObject("questions").getAsJsonObject("role");
        Assertions.assertEquals("choice", question.get("type").getAsString());
        Assertions.assertEquals("Whose address is in double brackets?", question.get("instructions").getAsString());
        Assertions.assertEquals(List.of(HOME, OFFICE, UNKNOWN), List.copyOf(question.getAsJsonObject("criteria").keySet()));
        Assertions.assertTrue(question.getAsJsonObject("criteria").get(HOME).isJsonNull());
        Assertions.assertEquals("null", authorizations.get(0));
    }

    @Test
    public void theWindowIsWindowCharactersOnEachSide() throws Exception {
        filter(policy(",\"windowCharacters\":4", classifications("")), "Pat Avery, 12 Elm Street, was served.");
        Assertions.assertEquals("ry, [[12 Elm Street]], wa", requests.get(0).get("state").getAsString());
    }

    @Test
    public void anAddressTheCuesSettleIsNotSentToTheModel() throws Exception {
        Assertions.assertEquals("Pat Avery resides at <residential>", filtered("Pat Avery resides at 12 Elm Street"));
        Assertions.assertTrue(requests.isEmpty());
    }

    @Test
    public void inModelModeEveryAddressIsSentToTheModel() throws Exception {
        final String result = filter(policy("", classifications(",\"mode\":\"model\"")),
                "Pat Avery resides at 12 Elm Street").getFilteredText();
        Assertions.assertEquals("Pat Avery resides at <organizational>", result);
        Assertions.assertEquals(1, requests.size());
    }

    @Test
    public void anAnswerBelowItsThresholdIsRoleUnknown() throws Exception {
        answer(OFFICE, 0.9);
        final TextFilterResult result = filter(policy("",
                classifications(",\"thresholds\":{\"organizational\":0.95}")), "Pat Avery, 12 Elm Street");
        Assertions.assertEquals("Pat Avery, <role-unknown>", result.getFilteredText());
        Assertions.assertEquals(new ClassDecision("role-unknown", 0.9, "decider", "stub-decider"),
                streetSpan(result).getClassDecision());
    }

    @Test
    public void anAnswerAtItsThresholdIsKept() throws Exception {
        answer(OFFICE, 0.95);
        Assertions.assertEquals("Pat Avery, <organizational>", filter(policy("",
                classifications(",\"thresholds\":{\"organizational\":0.95}")), "Pat Avery, 12 Elm Street").getFilteredText());
    }

    @Test
    public void aServerThatNeverAnswersGivesRoleUnknown() throws Exception {
        body = "hang";
        final long started = System.nanoTime();
        Assertions.assertEquals("Pat Avery, <role-unknown>", filtered("Pat Avery, 12 Elm Street"));
        Assertions.assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) < 10_000);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "status",
            "{not json",
            "{\"model\":\"stub-decider\",\"answers\":{}}",
            "{\"model\":\"stub-decider\",\"answers\":{\"role\":{\"choice\":\"a castle\",\"confidence\":0.99}}}",
            "{\"model\":\"stub-decider\",\"answers\":{\"role\":{\"choice\":\"" + OFFICE + "\",\"confidence\":1.5}}}",
            "{\"model\":\"stub-decider\",\"answers\":{\"role\":{\"choice\":\"" + OFFICE + "\"}}}"})
    public void anErrorGivesRoleUnknown(final String response) throws Exception {
        if ("status".equals(response)) {
            status = 500;
            body = "{}";
        } else {
            body = response;
        }
        final TextFilterResult result = filter(policy("", classifications("")), "Pat Avery, 12 Elm Street");
        Assertions.assertEquals("Pat Avery, <role-unknown>", result.getFilteredText());
        Assertions.assertEquals(new ClassDecision("role-unknown", null, "decider", null),
                streetSpan(result).getClassDecision());
    }

    @Test
    public void anUnreachableServerGivesRoleUnknown() throws Exception {
        final int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        final String json = policy("", classifications("")).replace(endpoint(), "http://127.0.0.1:" + port);
        Assertions.assertEquals("Pat Avery, <role-unknown>", filter(json, "Pat Avery, 12 Elm Street").getFilteredText());
    }

    @Test
    public void aZipCodeTakesItsAddressesClassWithOneRequest() throws Exception {
        Assertions.assertEquals("Pat Avery, <organizational>, Springfield, IL <organizational>",
                filtered("Pat Avery, 12 Elm Street, Springfield, IL 62704"));
        Assertions.assertEquals(1, requests.size());
    }

    @Test
    public void explainOutputSaysHowTheClassWasDecided() throws Exception {
        final Span asked = streetSpan(filter(policy("", classifications("")), "Pat Avery, 12 Elm Street"));
        Assertions.assertEquals(new ClassDecision("organizational", 0.97, "decider", "stub-decider"),
                asked.getClassDecision());
        final String json = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create().toJson(asked);
        Assertions.assertTrue(json.contains("\"classDecision\":{\"class\":\"organizational\",\"confidence\":0.97,"
                + "\"classifier\":\"decider\",\"model\":\"stub-decider\"}"), json);

        final Span cued = streetSpan(filter(policy("", classifications("")), "Pat Avery resides at 12 Elm Street."));
        Assertions.assertEquals(new ClassDecision("residential", null, "cues", null), cued.getClassDecision());
    }

    @Test
    public void withoutClassificationsNothingChanges() throws Exception {
        final TextFilterResult result = filter(policy("", ""), "Pat Avery, 12 Elm Street");
        Assertions.assertEquals("Pat Avery, <role-unknown>", result.getFilteredText());
        Assertions.assertNull(streetSpan(result).getClassDecision());
        Assertions.assertFalse(new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create()
                .toJson(streetSpan(result)).contains("classDecision"));
        Assertions.assertTrue(requests.isEmpty());
    }

    @Test
    public void classificationNeverAddsOrRemovesASpan() throws Exception {
        final String text = "Pat Avery, 12 Elm Street, Springfield, IL 62704. Cole LLP, 200 Oak Avenue.";
        final List<Span> without = filter(policy("", ""), text).getExplanation().identifiedSpans();
        final List<Span> with = filter(policy("", classifications("")), text).getExplanation().identifiedSpans();
        Assertions.assertEquals(without.stream().map(s -> s.getCharacterStart() + "-" + s.getCharacterEnd()).toList(),
                with.stream().map(s -> s.getCharacterStart() + "-" + s.getCharacterEnd()).toList());
    }

    @Test
    public void theModelIsNotAskedWhenNoConditionTestsAClass() throws Exception {
        final String json = policy("", classifications("")).replace(strategies(),
                "[{\"strategy\":\"STATIC_REPLACE\",\"staticReplacement\":\"<address>\"}]");
        Assertions.assertEquals("Pat Avery, <address>", filter(json, "Pat Avery, 12 Elm Street").getFilteredText());
        Assertions.assertTrue(requests.isEmpty());
    }

    @Test
    public void aBearerTokenIsSentWhenItsVariableIsAllowed() throws Exception {
        PolicyEnvironment.restrictTo(List.of("HOME"));
        filter(policy(",\"bearerToken\":\"env:HOME\"", classifications("")), "Pat Avery, 12 Elm Street");
        Assertions.assertEquals("Bearer " + System.getenv("HOME"), authorizations.get(0));
    }

    @Test
    public void aBearerTokenWithNoAllowlistFailsToLoad() {
        PolicyEnvironment.unrestricted();
        final Exception ex = Assertions.assertThrows(InvalidPolicyEnvironmentException.class,
                () -> filter(policy(",\"bearerToken\":\"env:HOME\"", classifications("")), "Pat Avery, 12 Elm Street"));
        Assertions.assertTrue(ex.getMessage().contains("policy.env.allowed"), ex.getMessage());
        Assertions.assertTrue(requests.isEmpty());
    }

    @Test
    public void aBearerTokenNotOnTheAllowlistFailsToLoad() {
        PolicyEnvironment.restrictTo(List.of("PATH"));
        Assertions.assertThrows(InvalidPolicyEnvironmentException.class,
                () -> filter(policy(",\"bearerToken\":\"env:HOME\"", classifications("")), "Pat Avery, 12 Elm Street"));
    }

    @Test
    public void aBearerTokenWhoseVariableIsNotSetFailsToLoad() {
        PolicyEnvironment.restrictTo(List.of("PHILEAS_TEST_UNSET_TOKEN"));
        Assertions.assertThrows(InvalidPolicyClassifierException.class, () -> filter(
                policy(",\"bearerToken\":\"env:PHILEAS_TEST_UNSET_TOKEN\"", classifications("")), "12 Elm Street"));
    }

    @Test
    public void aLiteralBearerTokenFailsToLoadWithoutRepeatingIt() {
        final Exception ex = Assertions.assertThrows(InvalidPolicyClassifierException.class,
                () -> filter(policy(",\"bearerToken\":\"s3cr3t-t0ken\"", classifications("")), "12 Elm Street"));
        Assertions.assertFalse(ex.getMessage().contains("s3cr3t-t0ken"), ex.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "\"type\":\"decision-model\"|\"type\":\"ollama\"",
            ",\"model\":\"stub-decider\"|",
            ",\"timeoutMs\":500|",
            "\"timeoutMs\":500|\"timeoutMs\":0",
            "\"timeoutMs\":500|\"timeoutMs\":500,\"windowCharacters\":0",
            "\"classifier\":\"decider\"|\"classifier\":\"other\"",
            "\"question\":\"Whose address is in double brackets?\",|",
            "\"classifications\":[{|\"classifications\":[],\"x\":[{",
            ",\"role-unknown\":\"" + UNKNOWN + "\"|",
            "\"residential\":\"" + HOME + "\",\"organizational\":\"" + OFFICE + "\",|",
            "\"residential\":\"" + HOME + "\"|\"minor\":\"" + HOME + "\"",
            "\"residential\":\"" + HOME + "\"|\"residential\":\"" + OFFICE + "\"",
            "\"residential\":\"" + HOME + "\"|\"residential\":\" \"",
            "}}],|},\"mode\":\"guess\"}],",
            "}}],|},\"thresholds\":{\"organizational\":1.5}}],",
            "}}],|},\"thresholds\":{\"role-unknown\":0.5}}],"})
    public void anInvalidClassifierOrClassificationFailsToLoad(final String change) {
        final String[] parts = change.split("\\|", -1);
        final String json = policy("", classifications(""));
        Assertions.assertTrue(json.contains(parts[0]), parts[0]);
        Assertions.assertThrows(InvalidPolicyClassifierException.class,
                () -> filter(json.replace(parts[0], parts[1]), "Pat Avery, 12 Elm Street"));
        Assertions.assertTrue(requests.isEmpty());
    }

}
