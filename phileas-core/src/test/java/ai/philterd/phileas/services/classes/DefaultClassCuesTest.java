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

import ai.philterd.phileas.policy.PolicySchema;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Fails when the default cue words differ from PhiSQL's, which the {@code phisql} dependency carries. */
public class DefaultClassCuesTest {

    private Map<String, Object> catalog;
    private final Map<String, Map<String, Object>> classes = new HashMap<>();

    @BeforeEach
    @SuppressWarnings("unchecked")
    public void load() throws Exception {

        // PhiSQL 1.8.0 has neither the catalog nor classCues. A release with one must have the other.
        Assumptions.assumeTrue(PolicySchema.getSchema().contains("\"classCues\""), "this PhiSQL release has no classCues");

        try (final InputStream in = PolicySchema.class.getResourceAsStream("/spec/v1.0/catalog/classifier-cues.yaml")) {
            Assertions.assertNotNull(in, "the phisql dependency has no cue word catalog");
            catalog = new YAMLMapper().readValue(in, Map.class);
        }
        for (final Map<String, Object> entry : (List<Map<String, Object>>) catalog.get("classes")) {
            classes.put((String) entry.get("name"), entry);
        }

    }

    @Test
    public void everyClassIsKnown() {
        Assertions.assertEquals(Set.of("birthdate", "deathdate", "residential", "organizational", "role-unknown"), classes.keySet());
        Assertions.assertEquals(true, classes.get("role-unknown").get("default"));
    }

    @Test
    public void dateCuesMatchTheCatalog() {
        assertClass("birthdate", "substring", "window", DefaultClassCues.BIRTHDATE);
        assertClass("deathdate", "substring", "window", DefaultClassCues.DEATHDATE);
    }

    @Test
    public void addressCuesMatchTheCatalog() {
        assertClass("residential", "words", "window", DefaultClassCues.RESIDENTIAL);
        assertClass("organizational", "words", "before", DefaultClassCues.ORGANIZATIONAL);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void theNameRuleMatchesTheCatalog() {
        final Map<String, Object> rule = (Map<String, Object>) catalog.get("name_rule");
        Assertions.assertEquals(DefaultClassCues.NAME_MAX_WORDS, rule.get("max_words"));
        Assertions.assertEquals(DefaultClassCues.NAME_JOINERS, new HashSet<>((List<String>) rule.get("joiners")));
        Assertions.assertEquals(DefaultClassCues.NAME_EXCLUDED, new HashSet<>((List<String>) rule.get("excluded")));
    }

    private void assertClass(final String name, final String match, final String position, final List<?> cues) {
        final Map<String, Object> entry = classes.get(name);
        Assertions.assertEquals(match, entry.get("match"), name);
        Assertions.assertEquals(position, entry.get("position"), name);
        final List<?> declared = ((List<?>) entry.get("cues")).stream()
                .map(cue -> "substring".equals(match) ? cue : toCue(cue)).toList();
        Assertions.assertEquals(declared, cues, name);
    }

    private static ClassCue toCue(final Object cue) {
        if (cue instanceof Map<?, ?> map) {
            return ClassCue.of((String) map.get("phrase"), ClassCue.Then.valueOf(((String) map.get("then")).toUpperCase()));
        }
        return ClassCue.of((String) cue);
    }

}
