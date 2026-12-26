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

import java.util.HashSet;
import java.util.Set;

/**
 * The two-letter U.S. Postal Service codes of the states and territories, in capitals, shared so that each filter that
 * recognizes one accepts the same codes.
 */
public final class UsStateCodes {

    /** The 50 states and the District of Columbia. */
    public static final Set<String> STATES = Set.of("AL", "AK", "AZ", "AR", "CA", "CO", "CT", "DE", "DC", "FL", "GA",
            "HI", "ID", "IL", "IN", "IA", "KS", "KY", "LA", "ME", "MD", "MA", "MI", "MN", "MS", "MO", "MT", "NE", "NV",
            "NH", "NJ", "NM", "NY", "NC", "ND", "OH", "OK", "OR", "PA", "RI", "SC", "SD", "TN", "TX", "UT", "VT", "VA",
            "WA", "WV", "WI", "WY");

    /** The inhabited territories: American Samoa, Guam, the Northern Mariana Islands, Puerto Rico, and the Virgin Islands. */
    public static final Set<String> TERRITORIES = Set.of("AS", "GU", "MP", "PR", "VI");

    /** The states, the District of Columbia, and the territories. */
    public static final Set<String> STATES_AND_TERRITORIES = union(STATES, TERRITORIES);

    private UsStateCodes() {
    }

    private static Set<String> union(final Set<String> first, final Set<String> second) {
        final Set<String> union = new HashSet<>(first);
        union.addAll(second);
        return Set.copyOf(union);
    }

}
