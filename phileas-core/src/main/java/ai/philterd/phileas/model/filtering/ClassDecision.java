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
package ai.philterd.phileas.model.filtering;

import com.google.gson.annotations.Expose;
import com.google.gson.annotations.SerializedName;

/**
 * How a value's class was decided, for explain output, when its filter asks a decision model.
 * @param className The class.
 * @param confidence The model's confidence in its answer, or null when the cue words decided the class or the model
 *                   gave no answer.
 * @param classifier The policy's name for the decision model, or {@code cues} when the cue words decided.
 * @param model The model that answered, or null when it did not answer.
 */
public record ClassDecision(@Expose @SerializedName("class") String className,
                            @Expose @SerializedName("confidence") Double confidence,
                            @Expose @SerializedName("classifier") String classifier,
                            @Expose @SerializedName("model") String model) {

    /** The {@code classifier} of a class the cue words decided. */
    public static final String CUES = "cues";

}
