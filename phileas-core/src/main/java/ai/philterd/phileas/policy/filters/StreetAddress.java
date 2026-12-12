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

import ai.philterd.phileas.services.strategies.rules.StreetAddressFilterStrategy;
import com.google.gson.annotations.Expose;
import com.google.gson.annotations.SerializedName;

import java.util.List;
import java.util.Map;

public class StreetAddress extends AbstractFilter {

    @SerializedName("streetAddressFilterStrategies")
    @Expose
    private List<StreetAddressFilterStrategy> streetAddressFilterStrategies;

    /**
     * Cue words that decide whether an address is residential or organizational, by class.
     */
    @SerializedName("classCues")
    @Expose
    private Map<String, ClassCueWords> classCues;

    /**
     * Questions for a decision model about the addresses the cue words leave unsettled. At most one.
     */
    @SerializedName("classifications")
    @Expose
    private List<StreetAddressClassification> classifications;

    public List<StreetAddressFilterStrategy> getStreetAddressFilterStrategies() {
        return streetAddressFilterStrategies;
    }

    public void setStreetAddressFilterStrategies(List<StreetAddressFilterStrategy> streetAddressFilterStrategies) {
        this.streetAddressFilterStrategies = streetAddressFilterStrategies;
    }

    public Map<String, ClassCueWords> getClassCues() {
        return classCues;
    }

    public void setClassCues(Map<String, ClassCueWords> classCues) {
        this.classCues = classCues;
    }

    public List<StreetAddressClassification> getClassifications() {
        return classifications;
    }

    public void setClassifications(List<StreetAddressClassification> classifications) {
        this.classifications = classifications;
    }

}
