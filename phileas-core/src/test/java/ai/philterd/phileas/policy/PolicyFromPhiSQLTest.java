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
package ai.philterd.phileas.policy;

import ai.philterd.phisql.Compiler;
import com.google.gson.Gson;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class PolicyFromPhiSQLTest {

    @Test
    public void compilesPhiSQLIntoPolicy() {

        final String phisql = """
                POLICY test_policy DESCRIPTION 'demo';
                REDACT EMAIL_ADDRESS WITH REDACT;
                """;

        final Policy policy = Policy.fromPhiSQL(phisql);

        // The compiled policy enables the EMAIL_ADDRESS identifier.
        Assertions.assertNotNull(policy.getIdentifiers().getEmailAddress());
        Assertions.assertTrue(policy.getIdentifiers().getEmailAddress().isEnabled());

    }

    @Test
    public void compiledPolicyEquivalentToJson() {

        // A PhiSQL policy and a hand-written JSON policy that target the same identifier
        // deserialize to equal Policy objects, demonstrating PhiSQL is purely an authoring format.
        final Policy fromPhiSQL = Policy.fromPhiSQL("REDACT ZIP_CODE WITH REDACT;");

        final String json = "{\"identifiers\": {\"zipCode\":"
                + " {\"zipCodeFilterStrategy\": [{\"strategy\": \"REDACT\"}]}}}";
        final Policy fromJson = new Gson().fromJson(json, Policy.class);

        Assertions.assertNotNull(fromPhiSQL.getIdentifiers().getZipCode());

        // Compare structurally: Policy#equals uses reflection over nested filter objects that do not
        // override equals, so serialize both back to JSON and compare the canonical forms instead. Each
        // strategy gets a random "id" on deserialization, so normalize that field out before comparing.
        final Gson gson = new Gson();
        final String normalizedFromJson = gson.toJson(fromJson).replaceAll("\"id\":\"[^\"]*\"", "\"id\":\"\"");
        final String normalizedFromPhiSQL = gson.toJson(fromPhiSQL).replaceAll("\"id\":\"[^\"]*\"", "\"id\":\"\"");
        Assertions.assertEquals(normalizedFromJson, normalizedFromPhiSQL);

    }

    @Test
    public void throwsOnSyntaxError() {

        // "REDACTT" is not a valid keyword, so parsing fails.
        final PolicyCompilationException ex = Assertions.assertThrows(PolicyCompilationException.class,
                () -> Policy.fromPhiSQL("REDACTT EMAIL_ADDRESS WITH REDACT;"));

        Assertions.assertNotNull(ex.getCause());

    }

    @Test
    public void throwsOnSemanticError() {

        // Syntactically valid, but NOT_A_REAL_ENTITY is not a known entity type, so compilation fails.
        final PolicyCompilationException ex = Assertions.assertThrows(PolicyCompilationException.class,
                () -> Policy.fromPhiSQL("REDACT NOT_A_REAL_ENTITY WITH REDACT;"));

        Assertions.assertNotNull(ex.getCause());

    }

    @Test
    public void returnsAndLogsWarnings() {

        final List<String> logged = logged(() -> {
            final PolicyWithWarnings compiled = Policy.fromPhiSQLWithWarnings("REDACT DATE WITH SHIFT;");
            Assertions.assertEquals(1, compiled.warnings().size(), compiled.warnings().toString());
            Assertions.assertTrue(compiled.warnings().get(0).startsWith("SHIFT has no offset"), compiled.warnings().get(0));
            Assertions.assertNotNull(compiled.policy().getIdentifiers().getDate());
        });
        Assertions.assertEquals(1, logged.size(), logged.toString());
        Assertions.assertTrue(logged.get(0).contains("SHIFT has no offset"), logged.get(0));

        // The original method loads the policy and logs the same.
        Assertions.assertEquals(logged, logged(() ->
                Assertions.assertNotNull(Policy.fromPhiSQL("REDACT DATE WITH SHIFT;").getIdentifiers().getDate())));

    }

    @Test
    public void aCleanPolicyHasNoWarnings() {
        Assertions.assertEquals(List.of(), logged(() -> Assertions.assertEquals(List.of(),
                Policy.fromPhiSQLWithWarnings("REDACT SSN WITH MASK;").warnings())));
    }

    @Test
    public void warningsDoNotQuoteAKey() {

        final List<String> logged = logged(() -> {
            final List<String> warnings = Policy.fromPhiSQLWithWarnings("""
                    REDACT SSN WITH REDACT;
                    REDACT DATE WITH SHIFT(key='invented-secret', filter='ssn', min_days=1, max_days=365);
                    """).warnings();
            Assertions.assertEquals(1, warnings.size(), warnings.toString());
            Assertions.assertTrue(warnings.get(0).startsWith("SHIFT key is written into the policy"), warnings.get(0));
            Assertions.assertFalse(warnings.get(0).contains("invented-secret"), warnings.get(0));
        });
        Assertions.assertEquals(1, logged.size(), logged.toString());
        Assertions.assertFalse(logged.get(0).contains("invented-secret"), logged.get(0));

    }

    @Test
    public void refusesAnUnknownStrategyArgument() {
        final PolicyCompilationException ex = refused("REDACT SSN WITH MASK(bogus='x');");
        Assertions.assertInstanceOf(Compiler.CompileException.class, ex.getCause());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "REDACT SSN WITH MASK OPTIONS (bogus = 1);|identifiers.ssn.bogus",
            "CONFIGURE ANALYSIS (identification = FALSE);|config.analysis.identification"})
    public void refusesAPolicyThatFailsTheSchema(final String phisql, final String location) {
        final PolicyCompilationException ex = refused(phisql);
        Assertions.assertTrue(ex.getMessage().contains("\n  " + location + " is not a setting the schema defines."),
                ex.getMessage());
        Assertions.assertEquals(location, Assertions.assertInstanceOf(InvalidPolicySchemaException.class, ex.getCause())
                .getErrors().get(0).location());
    }

    private static PolicyCompilationException refused(final String phisql) {
        return Assertions.assertThrows(PolicyCompilationException.class, () -> Policy.fromPhiSQL(phisql));
    }

    /** What Policy logs as a warning while the action runs. */
    private static List<String> logged(final Runnable action) {

        final List<String> messages = new CopyOnWriteArrayList<>();
        final AbstractAppender appender = new AbstractAppender("policy-capture", null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(final LogEvent event) {
                if (event.getLevel() == Level.WARN && Policy.class.getName().equals(event.getLoggerName())) {
                    messages.add(event.getMessage().getFormattedMessage());
                }
            }
        };

        final LoggerContext context = (LoggerContext) LogManager.getContext(false);
        appender.start();
        context.getConfiguration().getRootLogger().addAppender(appender, Level.WARN, null);
        context.updateLoggers();
        try {
            action.run();
            return messages;
        } finally {
            context.getConfiguration().getRootLogger().removeAppender(appender.getName());
            context.updateLoggers();
            appender.stop();
        }

    }

}
