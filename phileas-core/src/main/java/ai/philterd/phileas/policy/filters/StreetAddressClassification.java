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
package ai.philterd.phileas.policy.filters;

import com.google.gson.annotations.Expose;
import com.google.gson.annotations.SerializedName;

import java.util.Map;

/** One question a street address filter asks a decision model: whose address is this? */
public class StreetAddressClassification {

    /** Only addresses the cue words leave as {@code role-unknown} are sent to the model. The default. */
    public static final String MODE_CUES_THEN_MODEL = "cues-then-model";

    /** Every address is sent to the model. */
    public static final String MODE_MODEL = "model";

    @SerializedName("classifier")
    @Expose
    private String classifier;

    @SerializedName("mode")
    @Expose
    private String mode = MODE_CUES_THEN_MODEL;

    @SerializedName("question")
    @Expose
    private String question;

    /** The model's choices, by the class each one means. */
    @SerializedName("answers")
    @Expose
    private Map<String, String> answers;

    /** The confidence an answer needs, by class, below which the address is {@code role-unknown}. */
    @SerializedName("thresholds")
    @Expose
    private Map<String, Double> thresholds;

    public String getClassifier() {
        return classifier;
    }

    public void setClassifier(String classifier) {
        this.classifier = classifier;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public String getQuestion() {
        return question;
    }

    public void setQuestion(String question) {
        this.question = question;
    }

    public Map<String, String> getAnswers() {
        return answers;
    }

    public void setAnswers(Map<String, String> answers) {
        this.answers = answers;
    }

    public Map<String, Double> getThresholds() {
        return thresholds;
    }

    public void setThresholds(Map<String, Double> thresholds) {
        this.thresholds = thresholds;
    }

}
