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
package ai.philterd.phileas.services.strategies.rules;

import ai.philterd.phileas.model.conditions.ParsedCondition;
import ai.philterd.phileas.model.conditions.ParserListener;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Replacement;
import ai.philterd.phileas.policy.Crypto;
import ai.philterd.phileas.policy.FPE;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.anonymization.AnonymizationService;
import ai.philterd.phileas.services.context.ContextService;
import ai.philterd.phileas.services.strategies.StandardFilterStrategy;
import org.apache.commons.lang3.Strings;

/** How a financial account number the filter found is replaced. */
public class FinancialAccountFilterStrategy extends StandardFilterStrategy {

    @Override
    public FilterType getFilterType() {
        return FilterType.FINANCIAL_ACCOUNT;
    }

    @Override
    public boolean evaluateCondition(Policy policy, String context, String token, String[] window, String condition, double confidence) {

        boolean satisfied = false;

        // Every part of the condition must be satisfied.
        for(final ParsedCondition part : ParserListener.getTerminals(condition)) {

            if(Strings.CI.equals(TOKEN, part.getField())) {
                satisfied = evaluateTokenCondition(part, token, window);
            } else if(Strings.CI.equals(CONTEXT, part.getField())) {
                satisfied = compares(part, Strings.CI.equals("\"" + context + "\"", part.getValue()) ? 0 : 1);
            } else if(Strings.CI.equals(CONFIDENCE, part.getField())) {
                satisfied = compares(part, Double.compare(confidence, Double.parseDouble(part.getValue())));
            }

            if(!satisfied) {
                return false;
            }

        }

        return satisfied;

    }

    /** Whether a comparison's result, negative, zero, or positive, satisfies a condition's operator. */
    private static boolean compares(final ParsedCondition condition, final int comparison) {
        return switch (condition.getOperator()) {
            case EQUALS -> comparison == 0;
            case NOT_EQUALS -> comparison != 0;
            case GREATER_THAN -> comparison > 0;
            case GREATER_THAN_EQUALS -> comparison >= 0;
            case LESS_THAN -> comparison < 0;
            case LESS_THAN_EQUALS -> comparison <= 0;
            default -> false;
        };
    }

    @Override
    public Replacement getReplacement(ContextService contextService, String label, String context, String token, String[] window, Crypto crypto, FPE fpe, AnonymizationService anonymizationService, FilterPattern filterPattern) throws Exception {
        return getStandardReplacement(contextService, label, token, crypto, fpe, anonymizationService, getFilterType());
    }

}
