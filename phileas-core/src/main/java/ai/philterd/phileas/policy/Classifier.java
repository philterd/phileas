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

/**
 * A named decision model, referenced by a filter's {@code classifications}. A decision model chooses one answer from a
 * fixed set and returns its confidence. It is called only for values whose class a strategy's condition tests.
 */
public class Classifier {

    /** The only type: a decision model server that takes Strands Decider's {@code /v1/systemone} requests. */
    public static final String TYPE_DECISION_MODEL = "decision-model";

    /** Characters sent on each side of a value when the policy does not set {@code windowCharacters}. */
    public static final int DEFAULT_WINDOW_CHARACTERS = 300;

    @SerializedName("type")
    @Expose
    private String type;

    @SerializedName("endpoint")
    @Expose
    private String endpoint;

    @SerializedName("model")
    @Expose
    private String model;

    @SerializedName("timeoutMs")
    @Expose
    private Integer timeoutMs;

    @SerializedName("windowCharacters")
    @Expose
    private Integer windowCharacters;

    /** {@code env:} and the name of the environment variable holding the token, never the token itself. */
    @SerializedName("bearerToken")
    @Expose
    private String bearerToken;

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public Integer getTimeoutMs() {
        return timeoutMs;
    }

    public void setTimeoutMs(Integer timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    public Integer getWindowCharacters() {
        return windowCharacters;
    }

    public void setWindowCharacters(Integer windowCharacters) {
        this.windowCharacters = windowCharacters;
    }

    public String getBearerToken() {
        return bearerToken;
    }

    public void setBearerToken(String bearerToken) {
        this.bearerToken = bearerToken;
    }

}
