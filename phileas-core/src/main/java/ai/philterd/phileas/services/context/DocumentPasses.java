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

import ai.philterd.phileas.filters.Filter;
import ai.philterd.phileas.services.filters.filtering.FilterOptions;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Runs a filter call once, or, when its policy has a {@link DocumentStep}, twice: a first pass that only detects,
 * the steps for each {@link DocumentUnit}, and a second pass that filters the document, reusing what the first
 * pass detected. A nested call, such as one for an email's attachment, runs once, in whichever pass its outer call
 * is in, so the steps run once for the whole outer call.
 */
public final class DocumentPasses {

    private static final Logger LOGGER = LogManager.getLogger(DocumentPasses.class);

    /**
     * The body of a filter call, run once per pass with the call's context service.
     * @param <T> The call's result.
     */
    @FunctionalInterface
    public interface Pass<T> {
        T run(ContextService contextService) throws Exception;
    }

    private DocumentPasses() {
    }

    /**
     * The document steps of a policy's filters' strategies, each once.
     * @param filters The filters.
     * @return The steps, in the order the filters and their strategies are listed.
     */
    public static List<DocumentStep> stepsOf(final Collection<? extends Filter> filters) {

        final List<DocumentStep> steps = new ArrayList<>();
        // A step shared by several strategies runs once.
        final Set<DocumentStep> seen = Collections.newSetFromMap(new IdentityHashMap<>());

        for (final Filter filter : filters) {
            final List<? extends AbstractFilterStrategy> strategies = filter.getStrategies();
            if (strategies != null) {
                for (final AbstractFilterStrategy strategy : strategies) {
                    final DocumentStep step = strategy.getDocumentStep();
                    if (step != null && seen.add(step)) {
                        steps.add(step);
                    }
                }
            }
        }

        return steps;

    }

    /**
     * Logs a warning, once per call, that a policy's document steps do not run in this call, as when spans are
     * applied rather than detected, so its strategies make their replacements without what the steps would store.
     * Does nothing if there are no steps.
     * @param contextService The call's context service.
     * @param steps The document steps of the call's policy.
     */
    public static void warnStepsNotRun(final ContextService contextService, final Collection<DocumentStep> steps) {
        if (steps.isEmpty()) {
            return;
        }
        if (contextService instanceof DocumentContextService document && !document.firstStepsNotRunWarning()) {
            return;
        }
        LOGGER.warn("The policy has a document step, which does not run when spans are applied rather than "
                + "detected, so its strategies replace values without it.");
    }

    /**
     * Runs a filter call.
     * @param callerContextService The context service the call was given.
     * @param steps The document steps of the call's policy.
     * @param pass The body of the call.
     * @param <T> The call's result.
     * @return The result of the last pass.
     * @throws Exception Thrown if a pass or a step fails.
     */
    public static <T> T run(final ContextService callerContextService, final Collection<DocumentStep> steps,
                            final Pass<T> pass) throws Exception {
        return run(callerContextService, steps, null, pass);
    }

    /**
     * Runs a filter call as {@link #run(ContextService, Collection, Pass)} does, with the call's options. A key
     * value for a keyed date shift in the options is kept for the whole call, nested calls included.
     * @param callerContextService The caller's context service.
     * @param steps The document steps of the call's policy.
     * @param options The call's options, or {@code null}.
     * @param pass The body of the call.
     * @param <T> The call's result.
     * @return The result of the last pass.
     * @throws Exception Thrown if a pass or a step fails.
     */
    public static <T> T run(final ContextService callerContextService, final Collection<DocumentStep> steps,
                            final FilterOptions options, final Pass<T> pass) throws Exception {

        // A nested call runs in its outer call's pass. One whose outer call is not running in passes, such as an
        // attachment of an email whose spans are being applied, cannot run its steps.
        if (callerContextService instanceof DocumentContextService document) {
            if (!document.inPasses()) {
                warnStepsNotRun(document, steps);
            }
            return pass.run(document);
        }

        final DocumentContextService document = (DocumentContextService) DocumentContextService.forDocument(callerContextService);
        if (options != null) {
            document.setShiftKeyValue(options.getShiftKeyValue());
        }

        if (steps.isEmpty()) {
            return pass.run(document);
        }

        document.startRecording();
        pass.run(document);

        for (final DocumentStep step : steps) {
            for (final DocumentUnit unit : document.units()) {
                step.run(unit);
            }
        }

        document.startReplaying();
        return pass.run(document);

    }

}
