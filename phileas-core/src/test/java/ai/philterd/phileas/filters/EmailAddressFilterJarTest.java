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

import ai.philterd.phileas.policy.Identifiers;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.policy.filters.EmailAddress;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.filters.regex.EmailAddressFilter;
import ai.philterd.phileas.services.strategies.rules.EmailAddressFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public class EmailAddressFilterJarTest {

    private static final String TEST_CLASS = "ai.philterd.phileas.filters.EmailAddressFilterJarTest";
    private static final String FILTER_CLASS = "ai.philterd.phileas.services.filters.regex.EmailAddressFilter";

    @Test
    public void filterLoadsTldsFromJar(@TempDir final Path tempDir) throws Exception {

        final URL classesLocation = EmailAddressFilter.class.getProtectionDomain().getCodeSource().getLocation();

        final URL jarUrl;
        final File mainClassesDir;
        if (classesLocation.getPath().endsWith(".jar")) {
            jarUrl = classesLocation;
            mainClassesDir = null;
        } else {
            mainClassesDir = new File(classesLocation.toURI());
            jarUrl = packJar(mainClassesDir.toPath(), tempDir.resolve("phileas-core-classes.jar"));
        }

        final List<URL> urls = new ArrayList<>();
        urls.add(jarUrl);
        for (final String entry : System.getProperty("java.class.path").split(Pattern.quote(File.pathSeparator))) {
            if (entry.isEmpty()) {
                continue;
            }
            final File entryFile = new File(entry);
            if (mainClassesDir != null && entryFile.getCanonicalFile().equals(mainClassesDir.getCanonicalFile())) {
                continue;
            }
            urls.add(entryFile.toURI().toURL());
        }

        try (final URLClassLoader loader = new URLClassLoader(urls.toArray(new URL[0]),
                ClassLoader.getPlatformClassLoader())) {

            final Class<?> isolatedFilter = Class.forName(FILTER_CLASS, true, loader);
            final URL codeSource = isolatedFilter.getProtectionDomain().getCodeSource().getLocation();
            Assertions.assertTrue(codeSource.toString().endsWith(".jar"),
                    "Expected EmailAddressFilter to load from a jar but its code source is " + codeSource);

            final Class<?> isolatedTest = Class.forName(TEST_CLASS, true, loader);
            final Method countSpans = isolatedTest.getMethod("countSpans", String.class);

            Assertions.assertEquals(1, (int) countSpans.invoke(null, "mail pat@example.com ok"));
            Assertions.assertEquals(0, (int) countSpans.invoke(null, "mail pat@example.zzzq ok"));

        }

    }

    private static URL packJar(final Path classesDir, final Path jarPath) throws IOException {

        try (final JarOutputStream jarOutputStream = new JarOutputStream(Files.newOutputStream(jarPath));
             final Stream<Path> walk = Files.walk(classesDir)) {

            for (final Path file : walk.filter(Files::isRegularFile).sorted().toList()) {
                final String name = classesDir.relativize(file).toString().replace(File.separatorChar, '/');
                jarOutputStream.putNextEntry(new JarEntry(name));
                Files.copy(file, jarOutputStream);
                jarOutputStream.closeEntry();
            }

        }

        return jarPath.toUri().toURL();

    }

    /**
     * Runs inside the isolated class loader: builds the email address filter with onlyValidTLDs
     * and returns how many spans it finds in the input.
     */
    public static int countSpans(final String input) throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new EmailAddressFilterStrategy()))
                .withWindowSize(3)
                .build();

        final EmailAddressFilter filter = new EmailAddressFilter(filterConfiguration, true, true);

        final EmailAddress emailAddress = new EmailAddress();
        emailAddress.setEmailAddressFilterStrategies(List.of(new EmailAddressFilterStrategy()));

        final Identifiers identifiers = new Identifiers();
        identifiers.setEmailAddress(emailAddress);

        final Policy policy = new Policy();
        policy.setIdentifiers(identifiers);

        return filter.filter(new DefaultContextService(), policy, "context", 0, input).getSpans().size();

    }

}
