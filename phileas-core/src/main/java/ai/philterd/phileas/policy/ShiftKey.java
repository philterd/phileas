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

import com.google.gson.annotations.Expose;
import com.google.gson.annotations.SerializedName;

import java.util.Objects;

/**
 * The {@code shiftKey} of a date filter's {@code SHIFT} strategy: every date in a unit of a document is shifted by one
 * offset, computed from an identifier found in the unit under a secret key. See
 * {@link ai.philterd.phileas.services.strategies.rules.KeyedDateShift}.
 */
public class ShiftKey {

    public static final String REDACT = "REDACT";
    public static final String FIRST = "FIRST";

    @SerializedName("filter")
    @Expose
    private String filter;

    @SerializedName("classification")
    @Expose
    private String classification;

    @SerializedName("key")
    @Expose
    private String key;

    @SerializedName("minDays")
    @Expose
    private Integer minDays;

    @SerializedName("maxDays")
    @Expose
    private Integer maxDays;

    @SerializedName("whenMissing")
    @Expose
    private String whenMissing = REDACT;

    @SerializedName("whenAmbiguous")
    @Expose
    private String whenAmbiguous = REDACT;

    // Set when the policy is loaded: whether every custom identifier with the classification is case-insensitive,
    // so its values are lowercased before they are hashed.
    private transient boolean caseInsensitive;

    public String getFilter() {
        return filter;
    }

    public void setFilter(final String filter) {
        this.filter = filter;
    }

    public String getClassification() {
        return classification;
    }

    public void setClassification(final String classification) {
        this.classification = classification;
    }

    public String getKey() {
        return key;
    }

    public void setKey(final String key) {
        this.key = key;
    }

    public Integer getMinDays() {
        return minDays;
    }

    public void setMinDays(final Integer minDays) {
        this.minDays = minDays;
    }

    public Integer getMaxDays() {
        return maxDays;
    }

    public void setMaxDays(final Integer maxDays) {
        this.maxDays = maxDays;
    }

    public String getWhenMissing() {
        return whenMissing;
    }

    public void setWhenMissing(final String whenMissing) {
        this.whenMissing = whenMissing;
    }

    public String getWhenAmbiguous() {
        return whenAmbiguous;
    }

    public void setWhenAmbiguous(final String whenAmbiguous) {
        this.whenAmbiguous = whenAmbiguous;
    }

    public boolean isCaseInsensitive() {
        return caseInsensitive;
    }

    public void setCaseInsensitive(final boolean caseInsensitive) {
        this.caseInsensitive = caseInsensitive;
    }

    // Equal settings make equal keys for the state a document step keeps, so a copy of the policy, such as the one a
    // CSV or Excel column rule filters with, reads what the original policy's step stored.
    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ShiftKey other)) {
            return false;
        }
        return Objects.equals(filter, other.filter) && Objects.equals(classification, other.classification)
                && Objects.equals(key, other.key) && Objects.equals(minDays, other.minDays)
                && Objects.equals(maxDays, other.maxDays) && Objects.equals(whenMissing, other.whenMissing)
                && Objects.equals(whenAmbiguous, other.whenAmbiguous);
    }

    @Override
    public int hashCode() {
        return Objects.hash(filter, classification, key, minDays, maxDays, whenMissing, whenAmbiguous);
    }

}
