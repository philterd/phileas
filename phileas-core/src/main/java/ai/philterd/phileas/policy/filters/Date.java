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
package ai.philterd.phileas.policy.filters;

import ai.philterd.phileas.services.strategies.rules.DateFilterStrategy;
import com.google.gson.annotations.Expose;
import com.google.gson.annotations.SerializedName;

import java.util.List;
import java.util.Map;

public class Date extends AbstractFilter {

    @SerializedName("onlyValidDates")
    @Expose
    protected boolean onlyValidDates = false;

    @SerializedName("dateFilterStrategies")
    @Expose
    private List<DateFilterStrategy> dateFilterStrategies;

    /**
     * Cue words that decide whether a date is a birthdate or a deathdate, by class.
     */
    @SerializedName("classCues")
    @Expose
    private Map<String, ClassCueWords> classCues;

    public List<DateFilterStrategy> getDateFilterStrategies() {
        return dateFilterStrategies;
    }

    public void setDateFilterStrategies(List<DateFilterStrategy> dateFilterStrategies) {
        this.dateFilterStrategies = dateFilterStrategies;
    }

    public void setOnlyValidDates(boolean onlyValidDates) {
        this.onlyValidDates = onlyValidDates;
    }

    public boolean isOnlyValidDates() {
        return onlyValidDates;
    }

    public Map<String, ClassCueWords> getClassCues() {
        return classCues;
    }

    public void setClassCues(Map<String, ClassCueWords> classCues) {
        this.classCues = classCues;
    }

}
