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
package ai.philterd.phileas.services.context;

import java.util.function.Supplier;

/**
 * Marks a filter call as detection only: the filter finds spans without choosing a strategy or making a
 * replacement, and gives each span a {@link ai.philterd.phileas.model.filtering.Replacer} that does both later
 * with the context service this wraps. A filter unwraps it with {@link #unwrap(ContextService)} before using it;
 * its own methods refuse to be used, so a filter that does not unwrap it fails rather than storing anything.
 */
public final class DetectionContextService implements ContextService {

    private final ContextService delegate;

    private DetectionContextService(final ContextService delegate) {
        this.delegate = delegate;
    }

    /**
     * Wraps a context service to mark a filter call as detection only.
     * @param contextService The call's context service, which may be {@code null}.
     * @return The marker.
     */
    public static ContextService wrap(final ContextService contextService) {
        return contextService instanceof DetectionContextService ? contextService : new DetectionContextService(contextService);
    }

    /**
     * @param contextService A context service given to a filter.
     * @return Whether the filter call is detection only.
     */
    public static boolean isDetecting(final ContextService contextService) {
        return contextService instanceof DetectionContextService;
    }

    /**
     * @param contextService A context service given to a filter.
     * @return The context service a detection-only call wraps, or the given one if the call is not detection only.
     */
    public static ContextService unwrap(final ContextService contextService) {
        return contextService instanceof DetectionContextService detection ? detection.delegate : contextService;
    }

    private static UnsupportedOperationException notUnwrapped() {
        return new UnsupportedOperationException("A detection-only call's context service must be unwrapped before it is used.");
    }

    @Override
    public boolean containsToken(final String token) {
        throw notUnwrapped();
    }

    @Override
    public boolean containsReplacement(final String replacement) {
        throw notUnwrapped();
    }

    @Override
    public String getReplacement(final String token) {
        throw notUnwrapped();
    }

    @Override
    public void putReplacement(final String token, final String replacement, final String filterType) {
        throw notUnwrapped();
    }

    @Override
    public String computeReplacementIfAbsent(final String token, final String filterType, final Supplier<String> replacementSupplier) {
        throw notUnwrapped();
    }

    @Override
    public String computeValueIfAbsent(final String key, final String filterType, final Supplier<String> valueSupplier) {
        throw notUnwrapped();
    }

}
