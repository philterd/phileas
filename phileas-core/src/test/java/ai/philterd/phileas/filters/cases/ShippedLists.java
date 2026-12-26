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
package ai.philterd.phileas.filters.cases;

import ai.philterd.phileas.policy.Policy;
import com.google.gson.Gson;

import java.io.File;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;

/**
 * Filters text with the word lists that ship in {@code src/main/resources}.
 *
 * <p>{@code src/test/resources} has its own {@code surnames.txt} and {@code hospitals.txt}, which other tests rely
 * on, and test resources come first on the class path. The test surname list has 162,252 names, among them
 * {@code the} and {@code file}, and the one that ships has 100. So this loads Phileas again in a class loader with
 * the test classes last.
 */
final class ShippedLists {

    private static final ClassLoader LOADER = loader();

    private ShippedLists() {
    }

    /** The redacted parts of the text, in order, each as its filter type, start, and end. */
    @SuppressWarnings("unchecked")
    static List<String> redacted(final String policyJson, final String text) throws ReflectiveOperationException {
        return (List<String>) LOADER.loadClass(InLoader.class.getName())
                .getMethod("redacted", String.class, String.class)
                .invoke(null, policyJson, text);
    }

    /** A resource, as the filters find it. */
    static URL resource(final String name) {
        return LOADER.getResource(name);
    }

    static String describe(final Object type, final int start, final int end) {
        return type + " " + start + "-" + end;
    }

    private static ClassLoader loader() {

        final List<URL> first = new ArrayList<>();
        final List<URL> last = new ArrayList<>();
        try {
            final URL testClasses = ShippedLists.class.getProtectionDomain().getCodeSource().getLocation();
            for (final String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
                final URL url = new File(entry).toURI().toURL();
                (url.equals(testClasses) ? last : first).add(url);
            }
        } catch (final MalformedURLException e) {
            throw new IllegalStateException(e);
        }
        first.addAll(last);
        return new URLClassLoader(first.toArray(new URL[0]), ClassLoader.getPlatformClassLoader());

    }

    /** Runs inside the class loader, so it takes and returns only JDK types. */
    public static final class InLoader {

        private InLoader() {
        }

        public static List<String> redacted(final String policyJson, final String text) throws Exception {
            return FilterCaseTest.appliedSpans(new Gson().fromJson(policyJson, Policy.class), text).stream()
                    .sorted(java.util.Comparator.comparingInt(ai.philterd.phileas.model.filtering.Span::getCharacterStart))
                    .map(span -> describe(span.getFilterType(), span.getCharacterStart(), span.getCharacterEnd()))
                    .toList();
        }

    }

}
