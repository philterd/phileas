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
package ai.philterd.phileas;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * https://github.com/philterd/phileas/issues/650: a case conversion without a locale uses the JVM's default locale,
 * which in Turkish or Azerbaijani turns "I" into a dotless "ı" and breaks matching. Every module's main code passes
 * a locale (normally Locale.ROOT).
 */
class LocaleIndependentCaseConversionTest {

    private static final Pattern DEFAULT_LOCALE_CASE = Pattern.compile(
            "\\.to(Lower|Upper)Case\\(\\s*\\)|::(to)?(Lower|Upper|lower|upper)Case\\b"
                    + "|StringUtils\\.(lower|upper)Case\\((?!.*[Ll]ocale)");

    @Test
    void mainCodePassesALocaleToCaseConversions() throws IOException {

        // Tests run in the phileas-core directory; its parent holds every module.
        final Path root = Path.of("").toAbsolutePath().getParent();
        final List<String> found = new ArrayList<>();
        int files = 0;

        try (Stream<Path> modules = Files.list(root)) {
            for (final Path module : modules.filter(Files::isDirectory).toList()) {
                final Path main = module.resolve("src").resolve("main");
                if (!Files.isDirectory(main)) {
                    continue;
                }
                try (Stream<Path> sources = Files.walk(main)) {
                    for (final Path source : sources.filter(p -> p.toString().endsWith(".java")).toList()) {
                        files++;
                        final List<String> lines = Files.readAllLines(source);
                        for (int i = 0; i < lines.size(); i++) {
                            if (DEFAULT_LOCALE_CASE.matcher(lines.get(i)).find()) {
                                found.add(root.relativize(source) + ":" + (i + 1));
                            }
                        }
                    }
                }
            }
        }

        Assertions.assertTrue(files > 0, "No main sources found under " + root);
        Assertions.assertEquals(List.of(), found, "Pass Locale.ROOT (or another explicit locale) to these case conversions.");

    }

}
